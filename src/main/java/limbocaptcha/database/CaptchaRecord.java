package limbocaptcha.database;

/**
 * Одна строка таблицы captcha_sessions - полная история попытки прохождения
 * капчи конкретным игроком (используется и для аудита, и для интеграции с сайтом
 * в режиме integration.mode: database).
 */
public final class CaptchaRecord {

    public enum Status {
        PENDING,     // токен выдан игроку, ответ капчи ещё не получен
        VERIFYING,   // ответ получен (от сайта), идёт проверка через Google
        SUCCESS,     // капча пройдена, игрок передан дальше
        FAILED,      // капча провалена (Google отклонил ответ)
        EXPIRED      // истёк token-ttl-seconds, игрок не успел пройти капчу
    }

    private final String token;
    private final String playerUuid;
    private final String playerName;
    private final String ipAddress;
    private final Status status;
    private final String recaptchaResponse;
    private final long createdAt;
    private final long updatedAt;

    public CaptchaRecord(String token, String playerUuid, String playerName, String ipAddress,
                          Status status, String recaptchaResponse, long createdAt, long updatedAt) {
        this.token = token;
        this.playerUuid = playerUuid;
        this.playerName = playerName;
        this.ipAddress = ipAddress;
        this.status = status;
        this.recaptchaResponse = recaptchaResponse;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public String getToken() {
        return this.token;
    }

    public String getPlayerUuid() {
        return this.playerUuid;
    }

    public String getPlayerName() {
        return this.playerName;
    }

    public String getIpAddress() {
        return this.ipAddress;
    }

    public Status getStatus() {
        return this.status;
    }

    public String getRecaptchaResponse() {
        return this.recaptchaResponse;
    }

    public long getCreatedAt() {
        return this.createdAt;
    }

    public long getUpdatedAt() {
        return this.updatedAt;
    }
}
