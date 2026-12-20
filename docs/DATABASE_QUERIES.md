# Lexi · DAO и проекции · Stage 2.3

[Схема](DATABASE_SCHEMA.md) · [Архитектура](DATABASE_ARCHITECTURE.md) · [Контракты](DOMAIN_CONTRACTS.md)

Восемь абстрактных классов @Dao объединяют Room-запросы и проверяемые Kotlin-входы. Ниже приведены все 53 @Query и 7 @Insert, а также обёртки. Flow подписывается на изменения, suspend выполняет разовую операцию. Пустые коллекции допустимы. Nullable single возвращает null при отсутствии доступной записи. Int для UPDATE — число затронутых строк. Ноль требует проверки владельца, наличия строки, актуальности и условий операции. Не считать его безусловным успехом.

## Границы доступа

Каждый SQL привязан к :userId. Для users это id. JOIN сопоставляет и владельца, и UUID слова. Вставка выполняется через insert(userId, row) с проверкой совпадения владельца, активности и PENDING. Защищённый insertRow использует стандартный ABORT. Возврат Unit означает успешную вставку. Не подавлять ошибки FK, PK и уникальности, не применять REPLACE. Авторизация и отмена старых подписок после logout остаются в repository. Контракты не предоставляют глобального чтения пользователей.

Локальные UPDATE принимают строго более поздний at и переводят строку в PENDING, не перезаписывают CONFLICT. При одинаковом или ушедшем назад времени повторно прочитать запись и согласовать новую монотонную метку, сохраняя бизнес-время события. При ошибке не обходить проверку SQL. Преобразование в StorageError, NoResult, FORBIDDEN и SyncError выполняет repository. При отмене корутины не возвращать фиктивный результат.

## Синхронизация

SyncRepository использует pending и acknowledge каждого хранилища. pending включает tombstones, не выдаёт CONFLICT и SYNCED. Для users, user_profiles и user_settings максимум одна строка по PK. Для остальных лимит 1…100, вне диапазона возвращается пустой список. Порядок по updated_at и id или word_id. Запрашивать следующую порцию после обработки предыдущей.

Передавать в acknowledge исходный updated_at отправленного снимка. Совпасть должны владелец, ключ записи, PENDING и метка. conflict = true фиксирует CONFLICT, иначе SYNCED. Для прогресса recordId соответствует word_id. ACK не меняет содержимое и не очищает tombstone. Защита от позднего ACK действует при строгом росте локальных меток и отсутствии повторного использования идентификаторов. Метки не исключают ABA после восстановления старой копии, импорта с округлением или чужих часов. До серверной синхронизации ввести согласованную локальную ревизию или UUID операции в outbox и сверять её атомарно с серверной версией. Глобальной очереди и разрешения конфликтов в этом этапе нет.

## Календарь и проекции

ReviewWindow.period(from, through, zone) получает включительные даты и явный ZoneId из настроек или контракта отчёта. Границы — начало первого дня и начало дня после through в этой зоне. Пропущенная календарная дата допускает пустой диапазон. При смене зоны построить окно заново и переподписаться. Instant связывается через StorageConverters как сортируемый 26-значный TEXT. В SQL применяется [startInclusive, endExclusive), без функций даты SQLite.

ReviewTotals содержит reviewCount и earnedXp типа Long. При передаче счётчика в DailyStats проверять диапазон Int. ReviewActivity содержит reviewedAt и earnedXp отдельного события. В repository сгруппировать activity по reviewedAt.atZone(zone).toLocalDate(), заполнить пропущенные дни нулями. Для серии получить observeStreakInput до конца интересующего дня, свернуть повторяющиеся локальные даты, считать непрерывные дни с ответами назад начиная с выбранной даты. Без ответа в этот день серия нулевая. Для начала периода учитывать дни до from. Пересчитать при смене зоны. Поток меток читает всю предшествующую историю, при росте объёма проверить необходимость пагинации. Итоговый XP не зависит от видимости слова.

## Операции по DAO

### [UserDao](../data/database/src/main/kotlin/kz/lexi/data/database/dao/UserDao.kt)

AuthRepository и ObserveCurrentUserUseCase. Локальная строка подтверждённого аккаунта не доказывает наличие сессии. getUser и observeUser скрывают tombstones. updateMeta ограничивает дату удаления временем создания и изменения. Поиск по PK.

- `suspend fun insert(userId: UUID, row: UserEntity)`

`abstract suspend fun getUser(userId: UUID): UserEntity?`

```sql
SELECT * FROM users WHERE id = :userId AND deleted_at IS NULL
```

`abstract fun observeUser(userId: UUID): Flow<UserEntity?>`

```sql
SELECT * FROM users WHERE id = :userId AND deleted_at IS NULL
```

`protected abstract suspend fun insertRow(row: UserEntity)`

Вставка @Insert с ABORT.

`abstract suspend fun updateMeta(userId: UUID, at: Instant, deletedAt: Instant?): Int`

```sql
UPDATE users SET updated_at = :at, sync_status = 'PENDING', deleted_at = :deletedAt
WHERE id = :userId AND deleted_at IS NULL AND updated_at < :at AND sync_status != 'CONFLICT'
  AND (:deletedAt IS NULL OR :deletedAt BETWEEN created_at AND :at)
```

`abstract suspend fun pending(userId: UUID): UserEntity?`

```sql
SELECT * FROM users WHERE id = :userId AND sync_status = 'PENDING'
```

`abstract suspend fun acknowledge(userId: UUID, expectedAt: Instant, conflict: Boolean): Int`

```sql
UPDATE users SET sync_status = CASE WHEN :conflict THEN 'CONFLICT' ELSE 'SYNCED' END
WHERE id = :userId AND sync_status = 'PENDING' AND updated_at = :expectedAt
```

### [UserProfileDao](../data/database/src/main/kotlin/kz/lexi/data/database/dao/UserProfileDao.kt)

UserRepository.profile и updateProfile. Отдельного сценария профиля пока нет. updateProfile отклоняет blank перед rename. Обычное чтение и правки только активного профиля по PK. Без копий XP.

- `suspend fun insert(userId: UUID, row: UserProfileEntity)`
- `suspend fun updateProfile(userId: UUID, displayName: String, at: Instant): Int`

`abstract suspend fun getProfile(userId: UUID): UserProfileEntity?`

```sql
SELECT * FROM user_profiles WHERE user_id = :userId AND deleted_at IS NULL
```

`abstract fun observeProfile(userId: UUID): Flow<UserProfileEntity?>`

```sql
SELECT * FROM user_profiles WHERE user_id = :userId AND deleted_at IS NULL
```

`protected abstract suspend fun insertRow(row: UserProfileEntity)`

Вставка @Insert с ABORT.

`protected abstract suspend fun rename(userId: UUID, displayName: String, at: Instant): Int`

```sql
UPDATE user_profiles SET display_name = :displayName, updated_at = :at, sync_status = 'PENDING'
WHERE user_id = :userId AND deleted_at IS NULL AND updated_at < :at AND sync_status != 'CONFLICT'
```

`abstract suspend fun pending(userId: UUID): UserProfileEntity?`

```sql
SELECT * FROM user_profiles WHERE user_id = :userId AND sync_status = 'PENDING'
```

`abstract suspend fun acknowledge(userId: UUID, expectedAt: Instant, conflict: Boolean): Int`

```sql
UPDATE user_profiles SET sync_status = CASE WHEN :conflict THEN 'CONFLICT' ELSE 'SYNCED' END
WHERE user_id = :userId AND sync_status = 'PENDING' AND updated_at = :expectedAt
```

### [UserSettingsDao](../data/database/src/main/kotlin/kz/lexi/data/database/dao/UserSettingsDao.kt)

SettingsRepository и сценарии ObserveSettings, UpdateDailyGoal, UpdateReminder. PK владельца. При отсутствии активной строки repository должен обработать null до публикации настроек. goal > 0, null напоминания отключает его. Общая запись включает зону, отдельного сценария смены зоны нет. Для точечной правки выбирать специализированный метод.

- `suspend fun insert(userId: UUID, row: UserSettingsEntity)`

`abstract suspend fun getSettings(userId: UUID): UserSettingsEntity?`

```sql
SELECT * FROM user_settings WHERE user_id = :userId AND deleted_at IS NULL
```

`abstract fun observeSettings(userId: UUID): Flow<UserSettingsEntity?>`

```sql
SELECT * FROM user_settings WHERE user_id = :userId AND deleted_at IS NULL
```

`protected abstract suspend fun insertRow(row: UserSettingsEntity)`

Вставка @Insert с ABORT.

`abstract suspend fun updateSettings(userId: UUID, goal: Int, reminder: LocalTime?, language: Language, zone: ZoneId, at: Instant): Int`

```sql
UPDATE user_settings SET daily_review_goal = :goal, reminder_time = :reminder,
    translation_language = :language, zone_id = :zone, updated_at = :at, sync_status = 'PENDING'
WHERE user_id = :userId AND deleted_at IS NULL AND updated_at < :at AND sync_status != 'CONFLICT' AND :goal > 0
```

`abstract suspend fun updateGoal(userId: UUID, goal: Int, at: Instant): Int`

```sql
UPDATE user_settings SET daily_review_goal = :goal, updated_at = :at, sync_status = 'PENDING'
WHERE user_id = :userId AND deleted_at IS NULL AND updated_at < :at AND sync_status != 'CONFLICT' AND :goal > 0
```

`abstract suspend fun updateReminder(userId: UUID, reminder: LocalTime?, at: Instant): Int`

```sql
UPDATE user_settings SET reminder_time = :reminder, updated_at = :at, sync_status = 'PENDING'
WHERE user_id = :userId AND deleted_at IS NULL AND updated_at < :at AND sync_status != 'CONFLICT'
```

`abstract suspend fun updateTranslationLanguage(userId: UUID, language: Language, at: Instant): Int`

```sql
UPDATE user_settings SET translation_language = :language, updated_at = :at, sync_status = 'PENDING'
WHERE user_id = :userId AND deleted_at IS NULL AND updated_at < :at AND sync_status != 'CONFLICT'
```

`abstract suspend fun pending(userId: UUID): UserSettingsEntity?`

```sql
SELECT * FROM user_settings WHERE user_id = :userId AND sync_status = 'PENDING'
```

`abstract suspend fun acknowledge(userId: UUID, expectedAt: Instant, conflict: Boolean): Int`

```sql
UPDATE user_settings SET sync_status = CASE WHEN :conflict THEN 'CONFLICT' ELSE 'SYNCED' END
WHERE user_id = :userId AND sync_status = 'PENDING' AND updated_at = :expectedAt
```

### [WordDao](../data/database/src/main/kotlin/kz/lexi/data/database/dao/WordDao.kt)

WordRepository и ObserveWords, SaveWord, DeleteWord. observeWords нормализует запрос через trim().lowercase() как при записи. Пустой запрос не ограничивает выдачу, null языка отключает фильтр. instr работает буквально, включая %, _ и обратную косую черту. Нормализация не выполняет Unicode NFC или полное case folding. Для findDuplicate вернуть DUPLICATE, если найден другой UUID. При гонке после ABORT перепроверить уникальный ключ, не трактовать произвольную ошибку как дубль. edit передаёт все проверенные поля WordEntity. Удаление меняет четыре поля одной командой. Без восстановления предыдущего UUID. Индексы владельца и active_key, уникальный индекс пары, PK, pending по владельцу и статусу. Tombstones могут потребовать сортировки.

- `suspend fun insert(userId: UUID, row: WordEntity)`
- `fun observeWords(userId: UUID, language: Language? = null, query: String = ""): Flow<List<WordEntity>>`
- `suspend fun findDuplicate(userId: UUID, row: WordEntity): UUID?`
- `suspend fun edit(userId: UUID, row: WordEntity): Int`

`protected abstract suspend fun insertRow(row: WordEntity)`

Вставка @Insert с ABORT.

`protected abstract fun observeMatching(userId: UUID, language: Language?, needle: String): Flow<List<WordEntity>>`

```sql
SELECT * FROM words WHERE user_id = :userId AND deleted_at IS NULL AND active_key = 'active'
  AND (:language IS NULL OR language = :language)
  AND (:needle = '' OR instr(normalized_text, :needle) > 0
       OR instr(normalized_translation, :needle) > 0)
ORDER BY normalized_text, id
```

`abstract suspend fun getWord(userId: UUID, wordId: UUID): WordEntity?`

```sql
SELECT * FROM words WHERE user_id = :userId AND deleted_at IS NULL AND active_key = 'active' AND id = :wordId
```

`protected abstract suspend fun duplicateId(userId: UUID, language: Language, target: Language, normalizedText: String, normalizedTranslation: String): UUID?`

```sql
SELECT id FROM words WHERE user_id = :userId AND deleted_at IS NULL AND active_key = 'active'
  AND language = :language AND translation_language = :target
  AND normalized_text = :normalizedText AND normalized_translation = :normalizedTranslation
```

`protected abstract suspend fun editRow(userId: UUID, wordId: UUID, language: Language, target: Language, text: String, translation: String, normalizedText: String, normalizedTranslation: String, definition: String?, transcription: String?, audio: URI?, at: Instant): Int`

```sql
UPDATE words SET language = :language, translation_language = :target,
    text = :text, translation = :translation, normalized_text = :normalizedText,
    normalized_translation = :normalizedTranslation, definition = :definition,
    transcription = :transcription, audio_url = :audio, updated_at = :at, sync_status = 'PENDING'
WHERE user_id = :userId AND deleted_at IS NULL AND active_key = 'active' AND id = :wordId AND updated_at < :at AND sync_status != 'CONFLICT'
```

`abstract suspend fun softDelete(userId: UUID, wordId: UUID, at: Instant): Int`

```sql
UPDATE words SET deleted_at = :at, active_key = id, updated_at = :at, sync_status = 'PENDING'
WHERE user_id = :userId AND deleted_at IS NULL AND active_key = 'active' AND id = :wordId AND updated_at < :at AND sync_status != 'CONFLICT'
```

`abstract suspend fun tombstones(userId: UUID, limit: Int): List<WordEntity>`

```sql
SELECT * FROM words WHERE user_id = :userId AND deleted_at IS NOT NULL
ORDER BY updated_at, id LIMIT CASE WHEN :limit BETWEEN 1 AND 100 THEN :limit ELSE 0 END
```

`abstract suspend fun pending(userId: UUID, limit: Int): List<WordEntity>`

```sql
SELECT * FROM words WHERE user_id = :userId AND sync_status = 'PENDING'
ORDER BY updated_at, id LIMIT CASE WHEN :limit BETWEEN 1 AND 100 THEN :limit ELSE 0 END
```

`abstract suspend fun acknowledge(userId: UUID, recordId: UUID, expectedAt: Instant, conflict: Boolean): Int`

```sql
UPDATE words SET sync_status = CASE WHEN :conflict THEN 'CONFLICT' ELSE 'SYNCED' END
WHERE user_id = :userId AND id = :recordId AND sync_status = 'PENDING' AND updated_at = :expectedAt
```

### [WordProgressDao](../data/database/src/main/kotlin/kz/lexi/data/database/dao/WordProgressDao.kt)

LearningRepository.progress, due, GetDueWords и подготовка SubmitReview. PK прогресса и UNIQUE владельца и слова. LEFT JOIN оставляет слова без прогресса, исключает soft-deleted прогресс через WHERE, включает NULL расписания и срок ≤ at. Подсчёт использует тот же предикат. Сортировка по сроку и UUID. При активном слове и удалённом прогрессе вставка с тем же PK запрещена. Внутренний stored читает snapshot вместе с tombstone. Внутренний updateIfCurrent сверяет весь снимок и условно пишет по версии. Проверку и запись обязательно выполнять в общей транзакции с историей.

- `internal suspend fun insert(userId: UUID, row: WordProgressEntity)`
- `internal suspend fun updateIfCurrent(userId: UUID, expected: WordProgressEntity, row: WordProgressEntity): Int`

`protected abstract suspend fun insertRow(row: WordProgressEntity)`

Вставка @Insert с ABORT.

`abstract suspend fun getProgress(userId: UUID, wordId: UUID): WordProgressEntity?`

```sql
SELECT p.* FROM word_progress p JOIN words w ON w.user_id = p.user_id AND w.id = p.word_id
WHERE p.user_id = :userId AND p.deleted_at IS NULL AND w.deleted_at IS NULL
  AND w.active_key = 'active' AND p.word_id = :wordId
```

`abstract fun observeProgress(userId: UUID, wordId: UUID): Flow<WordProgressEntity?>`

```sql
SELECT p.* FROM word_progress p JOIN words w ON w.user_id = p.user_id AND w.id = p.word_id
WHERE p.user_id = :userId AND p.deleted_at IS NULL AND w.deleted_at IS NULL
  AND w.active_key = 'active' AND p.word_id = :wordId
```

`abstract fun observeActive(userId: UUID): Flow<List<WordProgressEntity>>`

```sql
SELECT p.* FROM word_progress p JOIN words w ON w.user_id = p.user_id AND w.id = p.word_id
WHERE p.user_id = :userId AND p.deleted_at IS NULL AND w.deleted_at IS NULL
  AND w.active_key = 'active' ORDER BY p.word_id
```

`abstract suspend fun due(userId: UUID, language: Language, at: Instant): List<WordEntity>`

```sql
SELECT w.* FROM words w LEFT JOIN word_progress p
  ON w.user_id = p.user_id AND w.id = p.word_id
WHERE w.user_id = :userId AND w.active_key = 'active' AND w.deleted_at IS NULL
  AND w.language = :language AND p.deleted_at IS NULL
  AND (p.next_review_at IS NULL OR p.next_review_at <= :at)
ORDER BY p.next_review_at, w.id
```

`abstract suspend fun dueCount(userId: UUID, language: Language, at: Instant): Long`

```sql
SELECT COUNT(*) FROM words w LEFT JOIN word_progress p
  ON w.user_id = p.user_id AND w.id = p.word_id
WHERE w.user_id = :userId AND w.active_key = 'active' AND w.deleted_at IS NULL
  AND w.language = :language AND p.deleted_at IS NULL
  AND (p.next_review_at IS NULL OR p.next_review_at <= :at)
```

`protected abstract suspend fun snapshot(userId: UUID, wordId: UUID): WordProgressEntity?`

```sql
SELECT * FROM word_progress WHERE user_id = :userId AND word_id = :wordId
```

`protected abstract suspend fun writeProgress(userId: UUID, wordId: UUID, correct: Int, incorrect: Int, mastery: Int, next: Instant?, interval: Duration?, expectedAt: Instant, at: Instant): Int`

```sql
UPDATE word_progress SET correct_count = :correct, incorrect_count = :incorrect,
    mastery_percent = :mastery, next_review_at = :next, interval = :interval, updated_at = :at, sync_status = 'PENDING'
WHERE user_id = :userId AND deleted_at IS NULL AND word_id = :wordId AND updated_at = :expectedAt AND updated_at < :at AND sync_status != 'CONFLICT'
```

`abstract suspend fun pending(userId: UUID, limit: Int): List<WordProgressEntity>`

```sql
SELECT * FROM word_progress WHERE user_id = :userId AND sync_status = 'PENDING'
ORDER BY updated_at, word_id LIMIT CASE WHEN :limit BETWEEN 1 AND 100 THEN :limit ELSE 0 END
```

`abstract suspend fun acknowledge(userId: UUID, recordId: UUID, expectedAt: Instant, conflict: Boolean): Int`

```sql
UPDATE word_progress SET sync_status = CASE WHEN :conflict THEN 'CONFLICT' ELSE 'SYNCED' END
WHERE user_id = :userId AND word_id = :recordId AND sync_status = 'PENDING' AND updated_at = :expectedAt
```

### [LearningSessionDao](../data/database/src/main/kotlin/kz/lexi/data/database/dao/LearningSessionDao.kt)

LearningRepository.start, session и finish, StartLearningSession и FinishLearningSession. insert разрешает только открытую сессию. Списки открытых и завершённых можно ограничить языком. PK и индекс (user_id,id). finish выполняет closeOnce и чтение в одной @Transaction. Повтор возвращает сохранённый конец. При отсутствии доступной завершённой записи результат null. Для первого закрытия at должен быть не раньше старта и строго позже updated_at.

- `suspend fun insert(userId: UUID, row: LearningSessionEntity)`
- `open suspend fun finish(userId: UUID, sessionId: UUID, at: Instant): LearningSessionEntity?`

`protected abstract suspend fun insertRow(row: LearningSessionEntity)`

Вставка @Insert с ABORT.

`abstract suspend fun getSession(userId: UUID, sessionId: UUID): LearningSessionEntity?`

```sql
SELECT * FROM learning_sessions WHERE user_id = :userId AND deleted_at IS NULL AND id = :sessionId
```

`abstract suspend fun activeSessions(userId: UUID, language: Language?): List<LearningSessionEntity>`

```sql
SELECT * FROM learning_sessions WHERE user_id = :userId AND deleted_at IS NULL
  AND (:language IS NULL OR language = :language) AND ended_at IS NULL
ORDER BY started_at DESC, id
```

`abstract suspend fun history(userId: UUID, language: Language?): List<LearningSessionEntity>`

```sql
SELECT * FROM learning_sessions WHERE user_id = :userId AND deleted_at IS NULL
  AND (:language IS NULL OR language = :language) AND ended_at IS NOT NULL
ORDER BY started_at DESC, id
```

`protected abstract suspend fun closeOnce(userId: UUID, sessionId: UUID, at: Instant, revision: Instant): Int`

```sql
UPDATE learning_sessions SET ended_at = :at, updated_at = :revision, sync_status = 'PENDING'
WHERE user_id = :userId AND deleted_at IS NULL AND id = :sessionId AND ended_at IS NULL
  AND started_at <= :at AND updated_at < :revision AND sync_status != 'CONFLICT'
```

`abstract suspend fun pending(userId: UUID, limit: Int): List<LearningSessionEntity>`

```sql
SELECT * FROM learning_sessions WHERE user_id = :userId AND sync_status = 'PENDING'
ORDER BY updated_at, id LIMIT CASE WHEN :limit BETWEEN 1 AND 100 THEN :limit ELSE 0 END
```

`abstract suspend fun acknowledge(userId: UUID, recordId: UUID, expectedAt: Instant, conflict: Boolean): Int`

```sql
UPDATE learning_sessions SET sync_status = CASE WHEN :conflict THEN 'CONFLICT' ELSE 'SYNCED' END
WHERE user_id = :userId AND id = :recordId AND sync_status = 'PENDING' AND updated_at = :expectedAt
```

### [ReviewHistoryDao](../data/database/src/main/kotlin/kz/lexi/data/database/dao/ReviewHistoryDao.kt)

LearningRepository.event, history, SubmitReview и [commitReview](DATABASE_TRANSACTIONS.md). event видит и tombstone для защиты UUID. Остальная история только активная. Индексы владельца со словом, сессией или временем. Внутренний insert доступен только модулю. До вставки необходимо проверить идентичность входа при совпадении UUID, владельца, слово, язык и открытую сессию, затем атомарно записать событие и прогресс. Другое содержимое при том же UUID означает конфликт.

- `internal suspend fun insert(userId: UUID, row: ReviewHistoryEntity)`

`protected abstract suspend fun insertRow(row: ReviewHistoryEntity)`

Вставка @Insert с ABORT.

`abstract suspend fun event(userId: UUID, eventId: UUID): ReviewHistoryEntity?`

```sql
SELECT * FROM review_history WHERE user_id = :userId AND id = :eventId
```

`abstract suspend fun forWord(userId: UUID, wordId: UUID): List<ReviewHistoryEntity>`

```sql
SELECT * FROM review_history WHERE user_id = :userId AND deleted_at IS NULL
  AND word_id = :wordId ORDER BY reviewed_at, id
```

`abstract suspend fun forSession(userId: UUID, sessionId: UUID): List<ReviewHistoryEntity>`

```sql
SELECT * FROM review_history WHERE user_id = :userId AND deleted_at IS NULL
  AND session_id = :sessionId ORDER BY reviewed_at, id
```

`abstract suspend fun period(userId: UUID, startInclusive: Instant, endExclusive: Instant): List<ReviewHistoryEntity>`

```sql
SELECT * FROM review_history WHERE user_id = :userId AND deleted_at IS NULL
  AND reviewed_at >= :startInclusive AND reviewed_at < :endExclusive ORDER BY reviewed_at, id
```

`abstract fun observePeriod(userId: UUID, startInclusive: Instant, endExclusive: Instant): Flow<List<ReviewHistoryEntity>>`

```sql
SELECT * FROM review_history WHERE user_id = :userId AND deleted_at IS NULL
  AND reviewed_at >= :startInclusive AND reviewed_at < :endExclusive ORDER BY reviewed_at, id
```

`abstract suspend fun pending(userId: UUID, limit: Int): List<ReviewHistoryEntity>`

```sql
SELECT * FROM review_history WHERE user_id = :userId AND sync_status = 'PENDING'
ORDER BY updated_at, id LIMIT CASE WHEN :limit BETWEEN 1 AND 100 THEN :limit ELSE 0 END
```

`abstract suspend fun acknowledge(userId: UUID, recordId: UUID, expectedAt: Instant, conflict: Boolean): Int`

```sql
UPDATE review_history SET sync_status = CASE WHEN :conflict THEN 'CONFLICT' ELSE 'SYNCED' END
WHERE user_id = :userId AND id = :recordId AND sync_status = 'PENDING' AND updated_at = :expectedAt
```

### [StatisticsDao](../data/database/src/main/kotlin/kz/lexi/data/database/dao/StatisticsDao.kt)

StatisticsRepository.daily, totalXp, streak, period и сценарии ObserveDailyStats, ObserveTotalXp, ObserveStreak. Только активные review_history без JOIN слов. Суммы Long, пустая сумма 0. Используются индексы (user_id,deleted_at,reviewed_at) и (user_id,session_id,reviewed_at). Сценарии календаря описаны выше.

`abstract fun totalXp(userId: UUID): Flow<Long>`

```sql
SELECT COALESCE(SUM(earned_xp), 0) FROM review_history WHERE user_id = :userId AND deleted_at IS NULL
```

`abstract suspend fun sessionXp(userId: UUID, sessionId: UUID): Long`

```sql
SELECT COALESCE(SUM(earned_xp), 0) FROM review_history WHERE user_id = :userId AND deleted_at IS NULL AND session_id = :sessionId
```

`abstract fun observeTotals(userId: UUID, startInclusive: Instant, endExclusive: Instant): Flow<ReviewTotals>`

```sql
SELECT COUNT(*) AS reviewCount, COALESCE(SUM(earned_xp), 0) AS earnedXp FROM review_history WHERE user_id = :userId AND deleted_at IS NULL
  AND reviewed_at >= :startInclusive AND reviewed_at < :endExclusive
```

`abstract suspend fun activity(userId: UUID, startInclusive: Instant, endExclusive: Instant): List<ReviewActivity>`

```sql
SELECT reviewed_at AS reviewedAt, earned_xp AS earnedXp FROM review_history WHERE user_id = :userId AND deleted_at IS NULL
  AND reviewed_at >= :startInclusive AND reviewed_at < :endExclusive
ORDER BY reviewed_at, id
```

`abstract fun observeStreakInput(userId: UUID, endExclusive: Instant): Flow<List<Instant>>`

```sql
SELECT reviewed_at FROM review_history WHERE user_id = :userId AND deleted_at IS NULL
  AND reviewed_at < :endExclusive ORDER BY reviewed_at DESC, id
```

## Проверка на временной SQLite 3.45.3

DDL восстановлен из аннотаций Entity для независимого эксперимента. Подготовлены все 53 текста запросов. Вставки @Insert не генерировались Room. Проверены два владельца, точные символы, регистр и языки, дубли, soft deletion, сроки, XP, диапазоны, сессии, очередь и поздний ACK. Это не проверяет процессор Room, Android, регистрацию конвертеров и инвалидацию Flow.

|EXPLAIN QUERY PLAN|Наблюдение|
|---|---|
|observeMatching|Индекс (user_id,active_key,normalized_text), фильтрация instr внутри выборки|
|duplicateId|Все шесть полей UNIQUE|
|due|Первые три поля UNIQUE слов, LEFT JOIN по PK прогресса, временная сортировка|
|forSession|Индекс владельца и сессии с reviewed_at|
|period|Индекс владельца, deleted_at и диапазона reviewed_at|
|WordDao.pending|Индекс владельца, статуса и updated_at|

Для порядка по дополнительному UUID план может строить временное дерево. Сохраняем стабильность порядка. Перед добавлением индексов измерить реальные объёмы на устройстве. На Stage 2.4 все DAO и конвертеры зарегистрированы, проверен DDL из экспорта. Проверки Flow, привязки параметров и повторного закрытия на Android описаны в [протоколе](DATABASE_TESTING.md).

## Stage 2.6

Для каждой из семи таблиц conflicts выбирает строки владельца со статусом CONFLICT с тем же порядком и лимитом, что pending. observeDueCount, observeSessionXp и observeActivity повторно используют SQL разовых запросов. См. [граф Hilt, изоляцию данных и правила версий](LOCAL_DATA_SOURCES.md).
