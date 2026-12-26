# Lexi · локальная база Room

Текущая [схема v2](../data/database/schemas/kz.lexi.data.database.LexiDatabase/2.json) содержит десять таблиц. MIGRATION_1_2 сохраняет содержимое семи исходных таблиц и добавляет уникальный индекс review_history(user_id, id) для составной ссылки на событие. exercise_sessions хранит владельца, epoch и связь с занятием. exercise_questions хранит снимок задания, порядок, варианты и черновик. exercise_attempts хранит локальные ответы, порядковые номера попыток и ссылки на начисления. Попытки и время их создания локальны. Серверные ревизии и очередь синхронизации остаются отдельными. [Контракт упражнений](LEARNING_EXERCISES.md).

## Историческая схема v1 · Stage 2.4

Сверено с [экспортом Room v1](../data/database/schemas/kz.lexi.data.database.LexiDatabase/1.json). Identity hash d8a9eb22a101c82cb29641008886df2f. Версия 1 содержит 7 таблиц, 67 колонок, 7 FK и 13 явных индексов. [Контракты](DATA_CONTRACTS.md) и [правила операций](DOMAIN_CONTRACTS.md) остаются источником бизнес-правил.

```mermaid
erDiagram
    users ||--o| user_profiles : profile
    users ||--o| user_settings : settings
    users ||--o{ words : owns
    users ||--o{ learning_sessions : starts
    words ||--o| word_progress : tracks
    words ||--o{ review_history : reviewed
    learning_sessions ||--o{ review_history : contains
```

## Как читать схему

Все таблицы включают четыре поля meta через @Embedded без префикса. Названия в колонке «Поле» относятся к Core Models, кроме явно помеченных производных ключей. Значения по умолчанию задаются Kotlin при конструировании. SQL DEFAULT нигде не задан. Room отвечает за NOT NULL, PK, FK и индексы. Условия диапазонов, времени и содержимого проверяются в Kotlin при создании и чтении Entity, они не являются SQLite CHECK. При прямом UPDATE будущий DAO обязан сохранять эти условия.

## RecordMeta → RecordMetaColumns

|Поле|Колонка|SQLite|NULL|Kotlin default|Условие|
|---|---|---|---|---|---|
|createdAt|created_at|TEXT|нет|—|Момент создания|
|updatedAt|updated_at|TEXT|нет|—|≥ created_at|
|deletedAt|deleted_at|TEXT|да|null|В пределах created_at…updated_at|
|syncStatus|sync_status|TEXT|нет|SyncStatus.PENDING|PENDING, SYNCED, CONFLICT|

## User → users

PK (id).

|Поле|Колонка|SQLite|NULL|Kotlin default|Условие|
|---|---|---|---|---|---|
|id|id|TEXT|нет|—|UUID|

## UserProfile → user_profiles

PK (user_id). FK (user_id) → users(id).

|Поле|Колонка|SQLite|NULL|Kotlin default|Условие|
|---|---|---|---|---|---|
|userId|user_id|TEXT|нет|—|UUID владельца|
|displayName|display_name|TEXT|нет|—|Непустое имя|

## UserSettings → user_settings

PK (user_id). FK (user_id) → users(id).

|Поле|Колонка|SQLite|NULL|Kotlin default|Условие|
|---|---|---|---|---|---|
|userId|user_id|TEXT|нет|—|UUID владельца|
|zoneId|zone_id|TEXT|нет|—|ID часового пояса|
|dailyReviewGoal|daily_review_goal|INTEGER|нет|—|> 0|
|reminderTime|reminder_time|INTEGER|да|—|Локальное время, NULL отключает|
|translationLanguage|translation_language|TEXT|нет|Language.KAZAKH|Код Language, для слова отличается от language|

## Word → words

PK (id). FK (user_id) → users(id).

- UNIQUE (user_id,id)
- UNIQUE (user_id,active_key,language,translation_language,normalized_text,normalized_translation)
- INDEX (user_id,active_key,normalized_text)
- INDEX (user_id,active_key,normalized_translation)
- INDEX (user_id,sync_status,updated_at)

|Поле|Колонка|SQLite|NULL|Kotlin default|Условие|
|---|---|---|---|---|---|
|id|id|TEXT|нет|—|UUID|
|userId|user_id|TEXT|нет|—|UUID владельца|
|language|language|TEXT|нет|—|en, es, de, fr, tr, ko|
|text|text|TEXT|нет|—|Не blank|
|translation|translation|TEXT|нет|—|Не blank|
|translationLanguage|translation_language|TEXT|нет|Language.KAZAKH|Код Language, для слова отличается от language|
|definition|definition|TEXT|да|null|При наличии не blank|
|transcription|transcription|TEXT|да|null|При наличии не blank|
|audioUrl|audio_url|TEXT|да|null|HTTPS с host без userInfo|
|Производное|normalized_text|TEXT|нет|вычисляется|trim и lowercase текста|
|Производное|normalized_translation|TEXT|нет|вычисляется|trim и lowercase перевода|
|Производное|active_key|TEXT|нет|вычисляется|active либо собственный UUID|

## WordProgress → word_progress

PK (user_id,word_id). FK (user_id,word_id) → words(user_id,id).

- INDEX (user_id,deleted_at,next_review_at)
- INDEX (user_id,sync_status,updated_at)

|Поле|Колонка|SQLite|NULL|Kotlin default|Условие|
|---|---|---|---|---|---|
|userId|user_id|TEXT|нет|—|UUID владельца|
|wordId|word_id|TEXT|нет|—|UUID слова владельца|
|correctCount|correct_count|INTEGER|нет|—|≥ 0|
|incorrectCount|incorrect_count|INTEGER|нет|—|≥ 0|
|masteryPercent|mastery_percent|INTEGER|нет|—|0…100, при нуле верных только 0|
|nextReviewAt|next_review_at|TEXT|да|—|≥ created_at либо нет расписания|
|interval|interval|TEXT|да|null|При наличии > 0 и есть next_review_at|

## LearningSession → learning_sessions

PK (id). FK (user_id) → users(id).

- UNIQUE (user_id,id)
- INDEX (user_id,sync_status,updated_at)

|Поле|Колонка|SQLite|NULL|Kotlin default|Условие|
|---|---|---|---|---|---|
|id|id|TEXT|нет|—|UUID|
|userId|user_id|TEXT|нет|—|UUID владельца|
|language|language|TEXT|нет|—|en, es, de, fr, tr, ko|
|startedAt|started_at|TEXT|нет|—|Начало|
|endedAt|ended_at|TEXT|да|—|≥ started_at либо сессия открыта|

## ReviewHistory → review_history

PK (id). FK (user_id,word_id) → words(user_id,id). FK (user_id,session_id) → learning_sessions(user_id,id).

- INDEX (user_id,word_id)
- INDEX (user_id,session_id,reviewed_at)
- INDEX (user_id,deleted_at,reviewed_at)
- INDEX (user_id,sync_status,updated_at)

|Поле|Колонка|SQLite|NULL|Kotlin default|Условие|
|---|---|---|---|---|---|
|id|id|TEXT|нет|—|UUID|
|userId|user_id|TEXT|нет|—|UUID владельца|
|sessionId|session_id|TEXT|нет|—|UUID сессии владельца|
|wordId|word_id|TEXT|нет|—|UUID слова владельца|
|rating|rating|TEXT|нет|—|AGAIN, HARD, GOOD, EASY|
|earnedXp|earned_xp|INTEGER|нет|—|≥ 0|
|reviewedAt|reviewed_at|TEXT|нет|—|Момент ответа|

## Принадлежность и индексы

users.id поступит из подтверждённого Auth. Пароли и токены отсутствуют. PK профиля и настроек обеспечивает максимум одну строку на пользователя. Для этих таблиц и users выборка ожидающей записи по конкретному владельцу уже ограничена PK. В остальных таблицах (user_id,sync_status,updated_at) поддерживает очередь одного владельца в порядке обновления.

Все семь FK используют RESTRICT при удалении и изменении ключа. Пользователь с зависимостями сохраняется, удаление слова не уничтожает прогресс и ответы, удаление сессии не стирает события. Для words и learning_sessions дополнительный UNIQUE(user_id,id) нужен как точная родительская пара. Прогресс и история ссылаются на неё, история использует одного user_id для обоих FK. Дочерние ключи покрыты левыми префиксами PK или индексов. FK не проверяют текущий аккаунт, открытость сессии, язык и tombstones. DAO должен проверять их отдельно и всегда ограничивать запрос владельцем.

Для due ограничить user_id и deleted_at IS NULL, затем диапазон next_review_at и JOIN активных слов владельца по языку. Для статистики аналогично ограничить reviewed_at полуоткрытым периодом. Для истории сессии равенство по владельцу и session_id предшествует времени. Индекс истории по слову обслуживает FK и поиск ссылок.

## Карточки и soft deletion

SaveWordUseCase обрезает края. Для обоих поисковых ключей применяется Kotlin trim().lowercase() без локали устройства. Сохранены внутренние пробелы, диакритика и различия переводов. Запрос нормализовать тем же способом. Индексы начинаются с владельца и active_key для выборки активных строк. Уникальный индекс затем фильтрует по языку. Отдельные индексы по двум нормализованным строкам поддерживают равенство и диапазон префикса без языка. Для произвольной подстроки возможен скан активной выборки. План проверить через EXPLAIN QUERY PLAN с реальными DAO.

SQLite допускает несколько NULL в UNIQUE. Вместо deleted_at в уникальном индексе участвует обязательный active_key. У активных всегда 'active', у удалённых канонический id самой карточки. Все шесть частей ключа обязательны. Одинаковая пара текста и перевода в одной языковой паре и аккаунте даёт DUPLICATE без замены. Другие переводы допустимы. Удаление одной операцией меняет deleted_at, updated_at, sync_status и active_key = id. Новая карточка получает новый UUID. Старые tombstones сохраняются. Не применять REPLACE. При редактировании заново строить Entity или передавать все производные поля в copy. Сырые SQL-записи могут нарушить соответствие производных полей, их следует проверять тестами DAO.

## StorageConverters и точность

LexiDatabase регистрирует StorageConverters через @TypeConverters. Все пары сохраняют NULL. Некорректное представление отклоняется без случайных значений. Ошибки чтения на границе repository сопоставлять с ошибкой хранения без логирования данных.

- UUID — канонический TEXT с дефисами в нижнем регистре. URI — TEXT с сохранением экранирования. Ограничение HTTPS проверяет WordEntity.
- Instant — TEXT из 17 цифр смещённых секунд (epochSecond минус Instant.MIN.epochSecond) и 9 цифр наносекунд, слева нули. Диапазон от MIN до MAX укладывается в 17 цифр секунд. При BINARY порядок совпадает с хронологическим, включая время до 1970. Не применять функции дат SQLite. Границы вычислять в Kotlin и кодировать тем же способом.
- Duration — ISO-8601 TEXT с наносекундами без переполнения общего количества наносекунд. Сортировка интервалов как строк не предусмотрена. Сравнивать expected по всем декодированным полям, включая null и наносекунды. Точность транспорта согласовать отдельно, исключить округление при проверке версии.
- LocalTime — INTEGER наносекунд с полуночи. ZoneId — TEXT идентификатора. LocalDate — INTEGER дней от 1970-01-01 для вычисляемых проекций, отдельной колонки сейчас нет.
- Language — TEXT кода, включая kk для перевода. ReviewRating и SyncStatus — TEXT имени. Переименование требует миграции, ordinal не используется.

## DailyStats и синхронизация

DailyStats не хранится. userId, day и zoneId задают область расчёта. reviewCount — количество активных событий, earnedXp — сумма в Long, streakDays — число последовательных календарных дней с ответами до day включительно. Без ответов за день все три показателя равны нулю. Границы дня считать в переданной зоне от начала дня до начала следующего с учётом DST. Total XP суммируется по всем активным событиям пользователя. Удалённое слово не отменяет XP.

PK review_history.id исключает две строки с одним eventId. [Транзакция](DATABASE_TRANSACTIONS.md) сверяет владельца и повтор, проверяет expected и атомарно сохраняет историю и прогресс с PENDING. Отдельной очереди нет. Не начислять XP отдельной операцией. Конфликт содержимого под тем же UUID отклонять.

Локальные изменения остаются PENDING до ACK конкретной версии. Более новая правка остаётся в очереди. CONFLICT требует обеих версий, SYNCED относится к подтверждённой ревизии. Хранить tombstone до гарантии доставки. Если будет согласована outbox, нужны владелец, тип и ключ записи, UUID операции, локальная и базовая серверная ревизии, вид изменения, неизменяемый снимок и состояние повторов. Метка времени сама по себе не доказывает версию. Контракт сервера и outbox пока отсутствуют.
