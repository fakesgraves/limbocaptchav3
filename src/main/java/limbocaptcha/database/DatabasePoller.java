package limbocaptcha.database;

import limbocaptcha.LimboCaptchaPlugin;
import limbocaptcha.recaptcha.RecaptchaVerifier;
import limbocaptcha.session.CaptchaSession;
import limbocaptcha.session.CaptchaSessionManager;

import java.util.List;
import java.util.logging.Logger;

/**
 * Работает только когда integration.mode: database.
 * <p>
 * Периодически ищет в БД записи, в которые сайт (его серверный backend, см.
 * external-example/submit.php) уже записал recaptcha_response, но статус
 * которых ещё PENDING - то есть плагин ещё не проверял этот ответ. Проверяет
 * его через Google siteverify и:
 *  - при успехе помечает запись SUCCESS и, если игрок всё ещё онлайн и ждёт
 *    в captcha-лимбо, передаёт его дальше на авторизацию LimboAuth;
 *  - при провале помечает запись FAILED и кикает игрока (если он ещё в сети).
 * <p>
 * Если игрок уже отключился/прокси перезапускали - живой сессии в памяти
 * не будет, тогда просто обновляется статус в БД для истории/аудита.
 */
public final class DatabasePoller {

    private final LimboCaptchaPlugin plugin;
    private final CaptchaRecordDao dao;
    private final RecaptchaVerifier verifier;
    private final CaptchaSessionManager sessionManager;
    private final Logger logger;

    public DatabasePoller(LimboCaptchaPlugin plugin, CaptchaRecordDao dao, RecaptchaVerifier verifier,
                           CaptchaSessionManager sessionManager, Logger logger) {
        this.plugin = plugin;
        this.dao = dao;
        this.verifier = verifier;
        this.sessionManager = sessionManager;
        this.logger = logger;
    }

    /** Вызывается по расписанию из главного класса плагина. */
    public void tick() {
        List<CaptchaRecord> awaiting = this.dao.findAwaitingVerification();
        for (CaptchaRecord record : awaiting) {
            // Помечаем как "проверяем" сразу, чтобы следующий тик поллера не подхватил
            // ту же запись повторно, пока идёт асинхронный запрос к Google.
            if (!this.dao.markVerifying(record.getToken())) {
                continue; // кто-то другой уже забрал эту запись в обработку
            }

            this.verifier.verify(record.getRecaptchaResponse(), record.getIpAddress())
                    .thenAccept(success -> handleResult(record.getToken(), success));
        }
    }

    private void handleResult(String token, boolean success) {
        CaptchaSession session = this.sessionManager.getByToken(token);

        if (success) {
            this.dao.markSuccess(token);
            if (session != null && !session.isCompleted()) {
                session.succeed();
            } else {
                this.logger.info("Captcha для токена " + token + " пройдена, но игрок уже не в сети "
                        + "(запись обновлена в БД, действий над игроком не выполнено).");
            }
        } else {
            this.dao.markFailed(token);
            if (session != null && !session.isCompleted()) {
                session.fail("kick-failed");
            }
        }

        if (session != null) {
            this.sessionManager.removeByToken(token);
        }
    }
}
