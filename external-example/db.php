<?php
/**
 * Общее подключение к базе LimboCaptcha для submit.php и status.php.
 *
 * Впишите сюда те же данные, что указаны в config.yml плагина в секции
 * database.mysql. Пользователю сайта в реальности достаточно прав только
 * на SELECT и UPDATE (recaptcha_response, updated_at) для этой таблицы -
 * см. пример GRANT в db-schema.sql, не используйте для сайта того же
 * пользователя, что и у самого плагина, если можно этого избежать.
 */

const DB_HOST = "127.0.0.1";
const DB_PORT = 3306;
const DB_NAME = "limbocaptcha";
const DB_USER = "limbocaptcha_site";
const DB_PASS = "CHANGE_ME";

// Должно совпадать с database.mysql.table-prefix из config.yml плагина (может быть пустым)
const TABLE_PREFIX = "lc_";
const TABLE_NAME = TABLE_PREFIX . "captcha_sessions";

function lc_db_connect(): mysqli
{
    $mysqli = mysqli_init();
    if (!$mysqli->real_connect(DB_HOST, DB_USER, DB_PASS, DB_NAME, DB_PORT)) {
        http_response_code(500);
        header("Content-Type: application/json; charset=utf-8");
        echo json_encode(["ok" => false, "error" => "db_connection_failed"]);
        exit;
    }
    $mysqli->set_charset("utf8mb4");
    return $mysqli;
}
