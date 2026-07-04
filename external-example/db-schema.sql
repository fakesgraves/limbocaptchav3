-- Схема таблицы captcha_sessions.
-- Плагин LimboCaptcha создаёт её автоматически сам при первом запуске
-- (DatabaseManager#createSchema), этот файл - просто для справки/ручного
-- создания, если вы настраиваете БД заранее или проверяете структуру.
--
-- Если используете table-prefix в config.yml (database.mysql.table-prefix),
-- замените captcha_sessions на <префикс>captcha_sessions.

CREATE TABLE IF NOT EXISTS captcha_sessions (
    token               VARCHAR(64)  PRIMARY KEY,
    player_uuid         VARCHAR(36)  NOT NULL,
    player_name         VARCHAR(32),
    ip_address          VARCHAR(64),
    -- PENDING -> VERIFYING -> SUCCESS | FAILED, либо PENDING -> EXPIRED
    status              VARCHAR(16)  NOT NULL,
    recaptcha_response  TEXT,
    created_at          BIGINT       NOT NULL,
    updated_at          BIGINT       NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_captcha_sessions_status ON captcha_sessions (status);
CREATE INDEX IF NOT EXISTS idx_captcha_sessions_player ON captcha_sessions (player_uuid);

-- Пример учётной записи MySQL с минимально необходимыми правами для сайта
-- (сайту нужно только читать статус и обновлять поле recaptcha_response -
-- ему не нужны права на удаление/создание таблиц и уж тем более на другие базы):
--
-- CREATE USER 'limbocaptcha_site'@'%' IDENTIFIED BY 'СЮДА-СЛОЖНЫЙ-ПАРОЛЬ';
-- GRANT SELECT, UPDATE (recaptcha_response, updated_at) ON limbocaptcha.captcha_sessions
--     TO 'limbocaptcha_site'@'%';
-- FLUSH PRIVILEGES;
