package limbocaptcha.database;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * Простой JDBC DAO (без ORM) для таблицы captcha_sessions.
 * Используется и для истории/аудита всех проверок, и как точка интеграции
 * с сайтом в режиме integration.mode: database (см. {@code findAwaitingVerification}).
 */
public final class CaptchaRecordDao {

    private final DataSource dataSource;
    private final String table;
    private final Logger logger;

    public CaptchaRecordDao(DataSource dataSource, String table, Logger logger) {
        this.dataSource = dataSource;
        this.table = table;
        this.logger = logger;
    }

    /** Создаёт новую запись со статусом PENDING - вызывается, когда игрок попал в captcha-лимбо. */
    public void insertPending(String token, String playerUuid, String playerName, String ipAddress) {
        String sql = "INSERT INTO " + this.table
                + " (token, player_uuid, player_name, ip_address, status, recaptcha_response, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, 'PENDING', NULL, ?, ?)";

        long now = System.currentTimeMillis();
        try (Connection connection = this.dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, token);
            statement.setString(2, playerUuid);
            statement.setString(3, playerName);
            statement.setString(4, ipAddress);
            statement.setLong(5, now);
            statement.setLong(6, now);
            statement.executeUpdate();
        } catch (SQLException e) {
            this.logger.warning("Не удалось сохранить captcha-сессию в БД: " + e.getMessage());
        }
    }

    /**
     * Записывает ответ виджета reCAPTCHA, полученный от сайта, не меняя статус.
     * Используется серверным backend'ом сайта в режиме integration.mode: database
     * (см. external-example/submit.php) - плагин затем сам подхватит эту запись
     * через {@link #findAwaitingVerification()} и проверит через Google.
     *
     * @return true, если запись была найдена и обновлена (т.е. токен существует и ещё PENDING)
     */
    public boolean submitResponse(String token, String recaptchaResponse) {
        String sql = "UPDATE " + this.table
                + " SET recaptcha_response = ?, updated_at = ? "
                + "WHERE token = ? AND status = 'PENDING'";

        try (Connection connection = this.dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, recaptchaResponse);
            statement.setLong(2, System.currentTimeMillis());
            statement.setString(3, token);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            this.logger.warning("Не удалось записать ответ капчи в БД: " + e.getMessage());
            return false;
        }
    }

    /** Помечает запись как проверяемую сейчас (чтобы поллер не подхватил её дважды). */
    public boolean markVerifying(String token) {
        return updateStatus(token, "VERIFYING", "PENDING");
    }

    public boolean markSuccess(String token) {
        return updateStatus(token, "SUCCESS", null);
    }

    public boolean markFailed(String token) {
        return updateStatus(token, "FAILED", null);
    }

    public boolean markExpired(String token) {
        return updateStatus(token, "EXPIRED", "PENDING");
    }

    private boolean updateStatus(String token, String newStatus, String requiredCurrentStatus) {
        String sql = "UPDATE " + this.table + " SET status = ?, updated_at = ? WHERE token = ?"
                + (requiredCurrentStatus != null ? " AND status = ?" : "");

        try (Connection connection = this.dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, newStatus);
            statement.setLong(2, System.currentTimeMillis());
            statement.setString(3, token);
            if (requiredCurrentStatus != null) {
                statement.setString(4, requiredCurrentStatus);
            }
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            this.logger.warning("Не удалось обновить статус captcha-сессии в БД: " + e.getMessage());
            return false;
        }
    }

    public Optional<CaptchaRecord> findByToken(String token) {
        String sql = "SELECT * FROM " + this.table + " WHERE token = ?";
        try (Connection connection = this.dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, token);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(map(rs));
                }
            }
        } catch (SQLException e) {
            this.logger.warning("Не удалось прочитать captcha-сессию из БД: " + e.getMessage());
        }
        return Optional.empty();
    }

    /**
     * Записи, у которых есть ответ капчи (записан сайтом), но плагин ещё не успел
     * его проверить через Google. Используется поллером в режиме integration.mode: database.
     */
    public List<CaptchaRecord> findAwaitingVerification() {
        String sql = "SELECT * FROM " + this.table
                + " WHERE status = 'PENDING' AND recaptcha_response IS NOT NULL";

        List<CaptchaRecord> result = new ArrayList<>();
        try (Connection connection = this.dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                result.add(map(rs));
            }
        } catch (SQLException e) {
            this.logger.warning("Не удалось получить список captcha-сессий на проверку: " + e.getMessage());
        }
        return result;
    }

    /** Возвращает токены, просроченные более ttlSeconds назад и всё ещё PENDING. */
    public List<String> findExpiredTokens(long ttlSeconds) {
        String sql = "SELECT token FROM " + this.table
                + " WHERE status = 'PENDING' AND created_at < ?";

        long threshold = System.currentTimeMillis() - (ttlSeconds * 1000L);
        List<String> tokens = new ArrayList<>();
        try (Connection connection = this.dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, threshold);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    tokens.add(rs.getString("token"));
                }
            }
        } catch (SQLException e) {
            this.logger.warning("Не удалось получить список просроченных captcha-сессий: " + e.getMessage());
        }
        return tokens;
    }

    /** Удаляет старые завершённые записи (для очистки истории по расписанию, необязательно). */
    public void purgeOlderThan(long days) {
        String sql = "DELETE FROM " + this.table
                + " WHERE status IN ('SUCCESS', 'FAILED', 'EXPIRED') AND updated_at < ?";

        long threshold = System.currentTimeMillis() - (days * 24L * 60 * 60 * 1000);
        try (Connection connection = this.dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, threshold);
            int deleted = statement.executeUpdate();
            if (deleted > 0) {
                this.logger.info("Очищено " + deleted + " старых записей captcha из БД.");
            }
        } catch (SQLException e) {
            this.logger.warning("Не удалось очистить старые записи captcha из БД: " + e.getMessage());
        }
    }

    private CaptchaRecord map(ResultSet rs) throws SQLException {
        return new CaptchaRecord(
                rs.getString("token"),
                rs.getString("player_uuid"),
                rs.getString("player_name"),
                rs.getString("ip_address"),
                CaptchaRecord.Status.valueOf(rs.getString("status")),
                rs.getString("recaptcha_response"),
                rs.getLong("created_at"),
                rs.getLong("updated_at")
        );
    }
}
