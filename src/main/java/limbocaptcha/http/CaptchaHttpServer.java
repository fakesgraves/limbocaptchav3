package limbocaptcha.http;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import limbocaptcha.config.PluginConfig;
import limbocaptcha.database.CaptchaRecordDao;
import limbocaptcha.recaptcha.RecaptchaVerifier;
import limbocaptcha.session.CaptchaSession;
import limbocaptcha.session.CaptchaSessionManager;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Маленький встроенный HTTP-сервер (на базе штатного com.sun.net.httpserver,
 * идущего в комплекте с JDK - никаких дополнительных веб-фреймворков не требуется).
 * <p>
 * Ваш сайт с виджетом reCAPTCHA v2, после успешного клика игрока по чекбоксу,
 * должен отправить сюда POST-запрос вида:
 * <pre>
 *   POST /api/verify
 *   Content-Type: application/x-www-form-urlencoded
 *   X-LimboCaptcha-Key: &lt;api-key из config.yml&gt;
 *
 *   token=&lt;токен из ссылки&gt;&amp;g-recaptcha-response=&lt;ответ виджета Google&gt;
 * </pre>
 * Пример готовой HTML-страницы лежит в external-example/captcha.html.
 */
public final class CaptchaHttpServer {

    private static final Pattern TOKEN_PATTERN = Pattern.compile("token=([^&]+)");
    private static final Pattern RESPONSE_PATTERN = Pattern.compile("g-recaptcha-response=([^&]+)");

    private final PluginConfig config;
    private final CaptchaSessionManager sessionManager;
    private final RecaptchaVerifier verifier;
    private final CaptchaRecordDao dao;
    private final Logger logger;

    private HttpServer server;

    public CaptchaHttpServer(PluginConfig config, CaptchaSessionManager sessionManager,
                              RecaptchaVerifier verifier, CaptchaRecordDao dao, Logger logger) {
        this.config = config;
        this.sessionManager = sessionManager;
        this.verifier = verifier;
        this.dao = dao;
        this.logger = logger;
    }

    public void start() throws IOException {
        if (!this.config.http.enabled) {
            this.logger.info("Встроенный HTTP-сервер отключён в конфиге (http.enabled: false).");
            return;
        }

        this.server = HttpServer.create(
                new InetSocketAddress(this.config.http.bindAddress, this.config.http.port), 0);
        this.server.setExecutor(Executors.newCachedThreadPool());

        String path = this.config.http.verifyPath.startsWith("/")
                ? this.config.http.verifyPath : "/" + this.config.http.verifyPath;

        this.server.createContext(path, this::handleVerify);
        this.server.start();

        this.logger.info("LimboCaptcha HTTP API запущен на "
                + this.config.http.bindAddress + ":" + this.config.http.port + path);
    }

    public void stop() {
        if (this.server != null) {
            this.server.stop(0);
        }
    }

    private void handleVerify(HttpExchange exchange) {
        try {
            applyCors(exchange);

            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, 204, "{}");
                return;
            }

            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, 405, "{\"ok\":false,\"error\":\"method_not_allowed\"}");
                return;
            }

            String providedKey = firstHeader(exchange.getRequestHeaders(), "X-LimboCaptcha-Key");
            if (providedKey == null || !providedKey.equals(this.config.http.apiKey)) {
                sendJson(exchange, 401, "{\"ok\":false,\"error\":\"unauthorized\"}");
                return;
            }

            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String token = extract(TOKEN_PATTERN, body);
            String recaptchaResponse = extract(RESPONSE_PATTERN, body);

            if (token == null || token.isBlank()) {
                sendJson(exchange, 400, "{\"ok\":false,\"error\":\"missing_token\"}");
                return;
            }

            CaptchaSession session = this.sessionManager.getByToken(token);
            if (session == null || session.isCompleted()) {
                sendJson(exchange, 404, "{\"ok\":false,\"error\":\"unknown_or_completed_session\"}");
                return;
            }

            String remoteIp = exchange.getRemoteAddress() != null
                    ? exchange.getRemoteAddress().getAddress().getHostAddress() : null;

            this.verifier.verify(decode(recaptchaResponse), remoteIp).thenAccept(success -> {
                try {
                    if (success) {
                        if (this.dao != null) {
                            this.dao.markSuccess(token);
                        }
                        session.succeed();
                        sendJson(exchange, 200, "{\"ok\":true}");
                    } else {
                        if (this.dao != null) {
                            this.dao.markFailed(token);
                        }
                        session.fail("kick-failed");
                        this.sessionManager.removeByToken(token);
                        sendJson(exchange, 200, "{\"ok\":false,\"error\":\"captcha_failed\"}");
                    }
                } catch (IOException e) {
                    this.logger.warning("Ошибка отправки HTTP-ответа: " + e.getMessage());
                } finally {
                    exchange.close();
                }
            });
        } catch (Exception e) {
            this.logger.warning("Ошибка обработки запроса капчи: " + e.getMessage());
            try {
                sendJson(exchange, 500, "{\"ok\":false,\"error\":\"internal_error\"}");
            } catch (IOException ignored) {
                // соединение уже могло быть разорвано
            } finally {
                exchange.close();
            }
        }
    }

    private void applyCors(HttpExchange exchange) {
        exchange.getResponseHeaders().add("Access-Control-Allow-Origin", this.config.http.corsOrigin);
        exchange.getResponseHeaders().add("Access-Control-Allow-Methods", "POST, OPTIONS");
        exchange.getResponseHeaders().add("Access-Control-Allow-Headers", "Content-Type, X-LimboCaptcha-Key");
    }

    private void sendJson(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private String firstHeader(com.sun.net.httpserver.Headers headers, String name) {
        java.util.List<String> values = headers.get(name);
        return (values == null || values.isEmpty()) ? null : values.get(0);
    }

    private String extract(Pattern pattern, String body) {
        Matcher matcher = pattern.matcher(body);
        return matcher.find() ? matcher.group(1) : null;
    }

    private String decode(String value) {
        return value == null ? null
                : java.net.URLDecoder.decode(value, StandardCharsets.UTF_8);
    }
}
