package limbocaptcha.config;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Простая POJO-структура, в которую SnakeYAML маппит config.yml.
 * Названия полей соответствуют ключам в YAML (snake-case преобразуется вручную в ConfigManager).
 */
public class PluginConfig {

    public CaptchaSection captcha = new CaptchaSection();
    public RecaptchaSection recaptcha = new RecaptchaSection();
    public HttpSection http = new HttpSection();
    public DatabaseSection database = new DatabaseSection();
    public IntegrationSection integration = new IntegrationSection();
    public LimboSection limbo = new LimboSection();
    public long tokenTtlSeconds = 300;
    public long reminderIntervalSeconds = 20;
    public Map<String, String> messages = new LinkedHashMap<>();

    public static class CaptchaSection {
        public String domain = "example.com";
        public String path = "/captcha";
        public boolean useHttps = true;
    }

    public static class RecaptchaSection {
        public String siteKey = "";
        public String secretKey = "";
        public String verifyUrl = "https://www.google.com/recaptcha/api/siteverify";
    }

    public static class HttpSection {
        public boolean enabled = true;
        public String bindAddress = "0.0.0.0";
        public int port = 8765;
        public String verifyPath = "/api/verify";
        public String apiKey = "CHANGE_ME";
        public String corsOrigin = "*";
    }

    public static class DatabaseSection {
        public String type = "sqlite"; // sqlite | mysql
        public SqliteSection sqlite = new SqliteSection();
        public MysqlSection mysql = new MysqlSection();
        public PoolSection pool = new PoolSection();
    }

    public static class SqliteSection {
        public String file = "captcha.db";
    }

    public static class MysqlSection {
        public String host = "127.0.0.1";
        public int port = 3306;
        public String database = "limbocaptcha";
        public String username = "limbocaptcha";
        public String password = "";
        public boolean useSsl = false;
        public String tablePrefix = "lc_";
    }

    public static class PoolSection {
        public int maximumPoolSize = 6;
        public long connectionTimeoutMs = 5000;
    }

    public static class IntegrationSection {
        public String mode = "http"; // http | database
        public long databasePollIntervalMs = 1500;

        public boolean isDatabaseMode() {
            return "database".equalsIgnoreCase(this.mode);
        }
    }

    public static class LimboSection {
        public WorldSection world = new WorldSection();
    }

    public static class WorldSection {
        public String dimension = "OVERWORLD";
        public double x = 0.0;
        public double y = 1000.0;
        public double z = 0.0;
        public float yaw = 0.0f;
        public float pitch = 0.0f;
    }

    public String buildCaptchaLink(String token) {
        String scheme = captcha.useHttps ? "https://" : "http://";
        String path = captcha.path.startsWith("/") ? captcha.path : "/" + captcha.path;
        return scheme + captcha.domain + path + "?token=" + token;
    }

    public String message(String key) {
        return messages.getOrDefault(key, "");
    }
}
