# LimboCaptcha

Velocity-плагин (Velocity API 3.4.0), который перед авторизацией через **LimboAuth**
отправляет игрока в отдельный **captcha-лимбо** (через **LimboAPI**), показывает в чате
ссылку на вашу веб-страницу с **Google reCAPTCHA v2**, и только после успешного
прохождения передаёт игрока дальше на авторизацию. При провале/таймауте — кикает
с настраиваемым сообщением.

## ⚠️ Важное предупреждение

Этот код написан без доступа к интернету/Maven-репозиториям в среде, где он собирался,
поэтому **я не смог реально скомпилировать проект против настоящих jar-файлов
LimboAPI/LimboAuth** и гарантировать 0 ошибок компиляции. Код построен на основе
официального публичного API LimboAPI (README, GitHub, история коммитов):

- `net.elytrium.limboapi.api.event.LoginLimboRegisterEvent` — событие входа в
  login-лимбо, у которого есть `getPlayer()` и `addOnJoinCallback(Runnable)`.
- `net.elytrium.limboapi.api.LimboFactory` — фабрика, у которой есть
  `createVirtualWorld(...)`, `createLimbo(VirtualWorld)` и
  `passLoginLimbo(Player)` (метод специально добавлен разработчиками LimboAPI
  для передачи игрока в СЛЕДУЮЩИЙ зарегистрированный login-лимбо — именно это
  нам и нужно для передачи эстафеты LimboAuth).
- `net.elytrium.limboapi.api.LimboSessionHandler` / `Limbo` / `LimboPlayer`.

Слой БД (HikariCP + SQLite/MySQL JDBC-драйверы, пакет `limbocaptcha.database`)
написан на чистом JDBC без ORM и завязан только на широко стабильный публичный
API этих библиотек (`DataSource`, `Connection`, `PreparedStatement`) - здесь
риск несовпадения версий минимальный, в отличие от LimboAPI.

**Что нужно сделать вам после распаковки архива:**

1. Открыть проект в IntelliJ IDEA / VS Code с установленным Maven.
2. Выполнить `mvn clean package`. Maven подтянет реальные версии `velocity-api`
   и `limboapi:api` из репозиториев, указанных в `pom.xml`.
3. Если компилятор укажет на несовпадение имени метода (например,
   `passLoginLimbo` называется иначе в самой свежей версии, или у
   `LimboSessionHandler` другой набор abstract-методов) — это единственное,
   что может потребовать правки, и IDE подскажет корректное имя по автодополнению
   (Ctrl+Space) прямо в реальном jar-файле LimboAPI. Такие правки обычно
   занимают 1-2 минуты.
4. Проверьте актуальный номер версии `velocity-api` (3.4.0) в
   https://repo.papermc.io/repository/maven-public/com/velocitypowered/velocity-api/ —
   если релиз называется иначе (например, без `-SNAPSHOT`), поправьте
   `<velocity.version>` в `pom.xml`.

Я специально писал код maximally consistent с документированным API и
комментировал места, где есть допущения — чтобы правки, если понадобятся,
были минимальными и точечными.

## Как это работает

1. Игрок подключается к прокси.
2. LimboAPI создаёт внутренний "login-лимбо" процесс и вызывает
   `LoginLimboRegisterEvent`. Наш листенер подписан с `@Subscribe(order = PostOrder.FIRST)`,
   поэтому наш `addOnJoinCallback` добавляется РАНЬШЕ, чем это делает LimboAuth.
3. Игрока спавнит в captcha-лимбо (виртуальный пустой мир), в чат приходит
   сообщение с прямой ссылкой на вашу капча-страницу:
   `https://ваш-домен/captcha?token=XXXXXXXX`.
4. Игрок открывает ссылку в браузере на телефоне/ПК, проходит виджет
   Google reCAPTCHA v2 на **вашем сайте** (см. `external-example/captcha.html`).
5. Ваш сайт после успешного прохождения делает POST-запрос на встроенный HTTP API
   плагина (`http.port` из `config.yml`) с `token` и `g-recaptcha-response`.
6. Плагин сам проверяет `g-recaptcha-response` через Google
   `siteverify` (сервер-сервер, с вашим `secret-key`).
7. Если проверка успешна — плагин вызывает `LimboFactory#passLoginLimbo(player)`,
   что передаёт игрока следующему зарегистрированному login-лимбо — то есть
   лимбо авторизации LimboAuth. Игрок автоматически попадает на авторизацию,
   ничего руками делать не нужно.
8. Если капча провалена или истёк таймаут (`token-ttl-seconds`) — игрока кикает
   с сообщением `kick-failed` / `kick-timeout`.

## Структура проекта

```
limbocaptcha/
├── pom.xml
├── .github/workflows/build.yml
├── src/main/java/limbocaptcha/
│   ├── LimboCaptchaPlugin.java         — точка входа плагина
│   ├── config/
│   │   ├── PluginConfig.java           — модель конфига
│   │   └── ConfigManager.java          — загрузка config.yml
│   ├── listener/
│   │   └── LimboRegisterListener.java  — хук на LoginLimboRegisterEvent
│   ├── limbo/
│   │   └── CaptchaLimboHandler.java    — обработчик игрока в captcha-лимбо
│   ├── session/
│   │   ├── CaptchaSession.java
│   │   └── CaptchaSessionManager.java  — хранилище активных токенов (в памяти)
│   ├── database/
│   │   ├── DatabaseManager.java        — подключение к БД (HikariCP), создание схемы
│   │   ├── CaptchaRecordDao.java       — CRUD для истории проверок captcha_sessions
│   │   ├── CaptchaRecord.java          — модель одной записи
│   │   └── DatabasePoller.java         — опрос БД в режиме integration.mode: database
│   ├── http/
│   │   └── CaptchaHttpServer.java      — встроенный HTTP API (JDK HttpServer)
│   ├── recaptcha/
│   │   └── RecaptchaVerifier.java      — проверка через Google siteverify
│   └── util/
│       └── MessageUtil.java            — рендер сообщений (MiniMessage)
├── src/main/resources/config.yml       — дефолтный конфиг
└── external-example/
    ├── captcha.html                    — страница с виджетом капчи (режимы http/database)
    ├── db-schema.sql                   — справочная SQL-схема + пример GRANT для сайта
    ├── db.php                          — общее подключение к БД для PHP-скриптов
    ├── submit.php                      — пишет ответ капчи в БД (режим database)
    └── status.php                      — отдаёт статус проверки (режим database)
```

## Сборка через GitHub Actions

В репозитории уже есть `.github/workflows/build.yml`. Он:

- запускается при push/PR в `main`/`master`, при создании тега `v*`, и вручную
  (`workflow_dispatch`);
- ставит JDK 17 (Temurin) и кеширует Maven-зависимости;
- выполняет `mvn -B clean package`;
- находит собранный jar в `target/` (игнорируя `original-*.jar` от shade-плагина)
  и загружает его как build-артефакт вкладки **Actions → Artifacts**;
- если пуш был тегом вида `v1.0.0` — дополнительно создаёт GitHub Release
  и прикладывает jar к релизу (использует `softprops/action-gh-release`).

Чтобы получить готовый jar: запушьте код в GitHub (или нажмите "Run workflow"
вручную во вкладке Actions), дождитесь зелёной галочки и скачайте jar из
раздела Artifacts соответствующего запуска. Для автоматического релиза
создайте и запушьте тег: `git tag v1.0.0 && git push origin v1.0.0`.

## Настройка config.yml

Файл создастся автоматически в `plugins/limbocaptcha/config.yml` при первом
запуске. Ключевые параметры:

- `captcha.domain` / `captcha.path` — на какой URL отправлять игрока.
- `recaptcha.site-key` / `recaptcha.secret-key` — ключи из
  https://www.google.com/recaptcha/admin (тип - **reCAPTCHA v2 "Checkbox"**).
- `http.port`, `http.api-key`, `http.cors-origin` — настройки встроенного API,
  который принимает подтверждение с вашего сайта.
- `limbo.world` — координаты и измерение виртуального мира captcha-лимбо.
- `token-ttl-seconds` — сколько секунд у игрока есть на прохождение капчи.
- `messages.*` — все сообщения, поддерживают MiniMessage-теги
  (`<green>`, `<click:open_url:'...'>`, `<newline>` и т.п.).

## База данных

Плагин хранит **все проверки капчи** в таблице `captcha_sessions` (кто, когда,
IP, статус, ответ виджета) - это и аудит/история, и (опционально) точка
интеграции с сайтом. Схема создаётся автоматически при первом запуске,
справочный SQL - в `external-example/db-schema.sql`.

Статусы записи: `PENDING → VERIFYING → SUCCESS | FAILED`, либо `PENDING → EXPIRED`
(если игрок не успел пройти капчу за `token-ttl-seconds`).

### Тип БД (`database.type` в config.yml)

- **`sqlite`** (по умолчанию) - локальный файл `plugins/limbocaptcha/captcha.db`,
  настройка не требуется, но сайт на другом хостинге не сможет напрямую в неё писать.
  Подходит, если используете `integration.mode: http` и БД нужна только для истории.
- **`mysql`** - обязателен, если хотите `integration.mode: database` (сайт на
  отдельном хостинге пишет в ту же базу). Настройки - в `database.mysql.*`.

### Два способа интеграции с сайтом (`integration.mode`)

**`http`** - браузер игрока сам стучится в HTTP API плагина. Просто, но
`http.api-key` виден в исходном коде страницы, и порт плагина должен быть
доступен снаружи (см. секцию `http` в конфиге).

**`database`** (рекомендуется) - сайт **не обращается к плагину напрямую
вообще**. Вместо этого:

1. Плагин при создании captcha-сессии сразу пишет строку `PENDING` в БД.
2. Браузер игрока после прохождения виджета reCAPTCHA отправляет ответ на
   **свой же** серверный скрипт (`external-example/submit.php`), который
   кладёт `g-recaptcha-response` в ту же БД (той же строке по `token`).
3. Плагин на прокси каждые `integration.database-poll-interval-ms` миллисекунд
   (класс `DatabasePoller`) ищет записи с новым ответом, сам проверяет его через
   Google `siteverify` (секретный ключ никогда не покидает прокси) и обновляет
   статус на `SUCCESS`/`FAILED`.
4. Браузер игрока в это время просто опрашивает `external-example/status.php`
   раз в 1.5 сек, пока статус не станет финальным, и показывает результат.
5. При `SUCCESS` плагин сам, из живой сессии в памяти, передаёт игрока дальше
   на авторизацию LimboAuth - никаких доп. действий в браузере не требуется.

Преимущество: `http.api-key` и `recaptcha.secret-key` вообще не появляются в
браузере/исходном коде страницы - сайту нужен только ограниченный доступ на
запись в одну таблицу БД.

### Пошаговая настройка режима `database`

1. В `config.yml` плагина:
   ```yaml
   database:
     type: "mysql"
     mysql:
       host: "127.0.0.1"      # адрес MySQL, видимый И проксе, И сайту
       port: 3306
       database: "limbocaptcha"
       username: "limbocaptcha"
       password: "пароль-для-плагина"
       table-prefix: "lc_"
   integration:
     mode: "database"
     database-poll-interval-ms: 1500
   ```
2. Создайте базу и пользователя для самого плагина (полные права на его таблицу):
   ```sql
   CREATE DATABASE limbocaptcha CHARACTER SET utf8mb4;
   CREATE USER 'limbocaptcha'@'%' IDENTIFIED BY 'пароль-для-плагина';
   GRANT ALL PRIVILEGES ON limbocaptcha.* TO 'limbocaptcha'@'%';
   ```
   Таблицу плагин создаст сам при первом запуске.
3. Создайте отдельного, более ограниченного пользователя для сайта (см. готовый
   пример `GRANT` в `external-example/db-schema.sql`) - сайту нужно только
   `SELECT` и `UPDATE (recaptcha_response, updated_at)`.
4. Убедитесь, что MySQL слушает не только `127.0.0.1`, если сайт находится на
   другом сервере (`bind-address` в `my.cnf`), и что порт 3306 доступен именно
   с IP вашего сайта (файрвол/security group) - **не открывайте 3306 всему
   интернету**, ограничьте по IP.
5. Скопируйте на хостинг сайта `external-example/db.php`, `submit.php`,
   `status.php`, `captcha.html`. В `db.php` впишите те же хост/порт/базу и
   данные ограниченного пользователя сайта (не пользователя плагина).
6. В `captcha.html` в блоке `CONFIG` убедитесь, что `MODE: "database"`, и что
   `SUBMIT_ENDPOINT`/`STATUS_ENDPOINT` указывают на реальные пути к
   `submit.php`/`status.php` (по умолчанию — относительные, если файлы лежат
   рядом на одном домене).
7. Перезапустите прокси, зайдите тестовым аккаунтом, пройдите капчу - в логах
   должно появиться сообщение о работе `DatabasePoller`, а в таблице
   `captcha_sessions` — соответствующая запись со статусом `SUCCESS`.

## Настройка внешнего сайта (режим `http`)

Если используете `integration.mode: http` (без БД-интеграции):

1. Скопируйте `external-example/captcha.html` на ваш сервер/хостинг по пути,
   указанному в `captcha.path` (по умолчанию `/captcha`).
2. В начале `<script>` найдите блок `CONFIG` и впишите:
   - `MODE: "http"`;
   - `SITE_KEY` — `recaptcha.site-key` из `config.yml` плагина;
   - `VERIFY_ENDPOINT` — полный адрес встроенного HTTP API плагина
     (`http.bind-address`/домен + `http.port` + `http.verify-path`), лучше
     через https-реверс-прокси (см. пункт ниже);
   - `API_KEY` — `http.api-key` из `config.yml` плагина (это НЕ google
     secret key, а отдельный секрет для защиты вашего API).
3. Страница сама читает `token` из URL, отправляет его вместе с ответом
   виджета reCAPTCHA на `VERIFY_ENDPOINT` и показывает результат, который
   вернул плагин (сама ничего не решает — итог всегда определяет сервер).
4. **Рекомендуется** поставить nginx с валидным SSL-сертификатом перед
   встроенным HTTP-сервером плагина (проксировать `/api/verify` на
   `http://127.0.0.1:8765/api/verify`), чтобы не открывать порт плагина
   напрямую в интернет и обеспечить https для fetch-запроса из браузера.

## Безопасность

- `http.api-key` защищает ваш `/api/verify` от посторонних запросов — держите
  его в секрете, это не тот же самый ключ, что `recaptcha.secret-key`.
- Проверка `g-recaptcha-response` всегда идёт сервер-сервер (плагин → Google),
  а не доверяет клиенту "я прошёл капчу".
- Токены одноразовые и живут ограниченное время (`token-ttl-seconds`).

## Зависимости на проксе

- **LimboAPI** — обязательна, без неё плагин не запустится.
- **LimboAuth** — не обязательна как maven-зависимость (плагин её не импортирует
  напрямую), но по смыслу должна стоять на проксе и тоже использовать
  `LoginLimboRegisterEvent`, чтобы эстафета `passLoginLimbo` передавалась ей.
