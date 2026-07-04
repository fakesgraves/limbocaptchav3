<?php
/**
 * status.php - браузер игрока опрашивает этот скрипт каждую секунду-две после
 * submit.php, пока плагин (в фоне, на стороне прокси) не проверит ответ
 * капчи через Google siteverify и не обновит статус записи.
 *
 * Требуемые права у пользователя MySQL: только SELECT.
 */

require_once __DIR__ . "/db.php";

header("Content-Type: application/json; charset=utf-8");

$token = trim($_GET["token"] ?? "");

if ($token === "" || !preg_match('/^[a-zA-Z0-9]{8,64}$/', $token)) {
    http_response_code(400);
    echo json_encode(["ok" => false, "error" => "invalid_token_format"]);
    exit;
}

$mysqli = lc_db_connect();

$stmt = $mysqli->prepare("SELECT status FROM " . TABLE_NAME . " WHERE token = ?");
$stmt->bind_param("s", $token);
$stmt->execute();
$result = $stmt->get_result();
$row = $result->fetch_assoc();
$stmt->close();
$mysqli->close();

if ($row === null) {
    http_response_code(404);
    echo json_encode(["ok" => false, "error" => "unknown_session", "status" => "UNKNOWN"]);
    exit;
}

echo json_encode(["ok" => true, "status" => $row["status"]]);
