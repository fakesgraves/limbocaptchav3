<?php
/**
 * submit.php - вызывается браузером игрока (captcha.html) после того, как он
 * прошёл виджет Google reCAPTCHA v2.
 *
 * В отличие от HTTP-режима плагина, здесь НЕ нужен ни google secret-key,
 * ни http.api-key плагина - этот скрипт просто кладёт "сырой" ответ виджета
 * в общую базу данных (recaptcha_response), а сам плагин LimboCaptcha на
 * стороне прокси по расписанию (integration.database-poll-interval-ms)
 * забирает такие записи и проверяет их через Google siteverify сам.
 *
 * Требуемые права у пользователя MySQL, под которым работает этот скрипт:
 * только UPDATE на таблицу captcha_sessions (столбцы recaptcha_response,
 * updated_at) и SELECT. См. db-schema.sql.
 */

require_once __DIR__ . "/db.php";

header("Content-Type: application/json; charset=utf-8");

// При необходимости настройте CORS, если captcha.html хостится на другом домене,
// чем этот PHP-скрипт (обычно они на одном домене, тогда CORS не нужен вовсе).
// header("Access-Control-Allow-Origin: https://captcha.reallyworld.me");
// header("Access-Control-Allow-Methods: POST, OPTIONS");
// header("Access-Control-Allow-Headers: Content-Type");

if ($_SERVER["REQUEST_METHOD"] === "OPTIONS") {
    http_response_code(204);
    exit;
}

if ($_SERVER["REQUEST_METHOD"] !== "POST") {
    http_response_code(405);
    echo json_encode(["ok" => false, "error" => "method_not_allowed"]);
    exit;
}

$token = trim($_POST["token"] ?? "");
$recaptchaResponse = trim($_POST["g-recaptcha-response"] ?? "");

if ($token === "" || $recaptchaResponse === "") {
    http_response_code(400);
    echo json_encode(["ok" => false, "error" => "missing_fields"]);
    exit;
}

// Базовая валидация формата токена (32 случайных символа, см. CaptchaSessionManager#generateToken)
if (!preg_match('/^[a-zA-Z0-9]{8,64}$/', $token)) {
    http_response_code(400);
    echo json_encode(["ok" => false, "error" => "invalid_token_format"]);
    exit;
}

$mysqli = lc_db_connect();

// Записываем ответ ТОЛЬКО если сессия существует и ещё не завершена (PENDING) -
// это не даёт переиспользовать/подменить уже обработанный токен.
$stmt = $mysqli->prepare(
    "UPDATE " . TABLE_NAME . "
     SET recaptcha_response = ?, updated_at = ?
     WHERE token = ? AND status = 'PENDING'"
);
$updatedAt = (int) round(microtime(true) * 1000);
$stmt->bind_param("sis", $recaptchaResponse, $updatedAt, $token);
$stmt->execute();

if ($stmt->affected_rows === 0) {
    // Либо токена не существует, либо он уже был обработан/просрочен
    http_response_code(404);
    echo json_encode(["ok" => false, "error" => "unknown_or_completed_session"]);
    $stmt->close();
    $mysqli->close();
    exit;
}

$stmt->close();
$mysqli->close();

// Ответ ещё не значит, что капча прошла успешно - решение вынесет плагин
// после проверки через Google. Браузер должен дальше опрашивать status.php.
echo json_encode(["ok" => true, "status" => "queued"]);
