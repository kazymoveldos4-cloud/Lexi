# Lexi · Domain 1.3

Пакет kz.lexi.domain, контракты в kz.lexi.domain.repository. Чистый Kotlin/JVM. Временные значения, UUID и владельцы описаны в [контрактах данных](DATA_CONTRACTS.md). Ниже приведены сигнатуры на момент 1.3.

## Репозитории и типы

~~~kotlin
interface AuthRepository {
    fun observeCurrentUser(): Flow<User?>
    suspend fun signUp(email: String, password: String): AppResult<Unit>
    suspend fun signIn(email: String, password: String): AppResult<User>
    suspend fun signOut(userId: UUID): AppResult<Unit>
    suspend fun resetPassword(email: String): AppResult<Unit>
    suspend fun restoreSession(): AppResult<User?>
}

interface UserRepository {
    suspend fun profile(userId: UUID): AppResult<UserProfile>
    suspend fun updateProfile(userId: UUID, displayName: String): AppResult<UserProfile>
}

enum class SaveOutcome { INSERTED, UPDATED, DUPLICATE }

interface WordRepository {
    fun observeWords(userId: UUID, language: Language?, query: String): Flow<List<Word>>
    suspend fun word(userId: UUID, wordId: UUID): AppResult<Word>
    suspend fun save(userId: UUID, word: Word): AppResult<SaveOutcome>
    suspend fun softDelete(userId: UUID, wordId: UUID, at: Instant): AppResult<Unit>
}

data class DictionaryEntry(
    val text: String,
    val language: Language,
    val target: Language,
    val translation: String?,
    val definition: String?,
    val transcription: String?,
    val audioUrl: URI?,
)

interface DictionaryRepository {
    suspend fun lookup(query: String, language: Language, target: Language): AppResult<List<DictionaryEntry>>
}

data class ReviewWrite(
    val history: ReviewHistory,
    val expected: WordProgress?,
    val updated: WordProgress,
)

interface LearningRepository {
    suspend fun due(userId: UUID, language: Language, at: Instant): AppResult<List<Word>>
    suspend fun progress(userId: UUID, wordId: UUID): AppResult<WordProgress?>
    suspend fun start(session: LearningSession): AppResult<LearningSession>
    suspend fun session(userId: UUID, sessionId: UUID): AppResult<LearningSession>
    suspend fun finish(userId: UUID, sessionId: UUID, at: Instant): AppResult<LearningSession>
    suspend fun history(userId: UUID, sessionId: UUID): AppResult<List<ReviewHistory>>
    suspend fun event(userId: UUID, eventId: UUID): AppResult<ReviewHistory?>

    /** Deduplicate first, recheck ownership and active session, then compare expected
     * and insert history + replace progress in one transaction. Return persisted event. */
    suspend fun commitReview(write: ReviewWrite): AppResult<ReviewHistory>
}

interface StatisticsRepository {
    fun daily(userId: UUID, day: LocalDate, zone: ZoneId): Flow<DailyStats>
    fun totalXp(userId: UUID): Flow<Long>
    fun streak(userId: UUID, day: LocalDate, zone: ZoneId): Flow<Int>
    suspend fun period(userId: UUID, from: LocalDate, through: LocalDate, zone: ZoneId): AppResult<List<DailyStats>>
}

interface SettingsRepository {
    fun observe(userId: UUID): Flow<UserSettings>
    suspend fun updateGoal(userId: UUID, reviews: Int): AppResult<Unit>
    suspend fun updateReminder(userId: UUID, time: LocalTime?): AppResult<Unit>
    suspend fun updateTranslationLanguage(userId: UUID, language: Language): AppResult<Unit>
}

enum class SyncState { IDLE, RUNNING, CONFLICT, FAILED }
enum class Resolution { KEEP_LOCAL, ACCEPT_REMOTE }

interface SyncRepository {
    fun observe(userId: UUID): Flow<SyncState>
    suspend fun sync(userId: UUID): AppResult<Unit>
    suspend fun pendingCount(userId: UUID): AppResult<Int>
    suspend fun conflicts(userId: UUID): AppResult<List<UUID>>
    suspend fun resolve(userId: UUID, conflictId: UUID, resolution: Resolution): AppResult<Unit>
}
~~~

- AuthRepository публикует null при отсутствии пользователя. signUp допускает отложенное подтверждение почты. Пароль существует только на границе вызова, секреты и токены запрещено логировать, помещать в User или передавать в UI-состояние сессии.
- UserRepository ограничивает изменение профиля отображаемым именем текущего владельца. Пустое имя отклонять.
- WordRepository читает локально. null языка снимает фильтр, пустой запрос показывает все активные карточки. Искать по тексту и переводу. save различает создание и редактирование по id. Повтор активной пары текст/перевод в одной языковой паре одного пользователя после trim и нормализации регистра даёт DUPLICATE без записи. Другой перевод допустим. Запрещено перезаписывать чужой id и воскрешать удалённые строки. softDelete записывает deletedAt и ставит PENDING.
- DictionaryRepository объединяет доступные источники. Поля ответа могут отсутствовать. При отсутствии полезных данных вернуть NoResult. UI должен запросить недостающий перевод до создания Word. Возможности провайдеров, языковые пары, лицензии и доступность аудио пока не подтверждены.
- LearningRepository возвращает активные слова без расписания и со сроком ≤ at. Отсутствующий прогресс и неизвестное событие дают Success(null). Удалённые события сохраняют ключ. finish атомарно проверяет владельца и время, фиксирует конец активной сессии, при повторе возвращает исходное завершение.
- StatisticsRepository читает проекции активных событий, границы периода включены, from ≤ through. День и зона передаются явно. При смене дня UI переподписывается. XP суммировать в Long.
- SettingsRepository обновляет только указанное поле. null времени выключает уведомления. Изменение языка действует на новые слова.
- SyncRepository разделяет состояние процесса и статус отдельной записи. Идентификатор конфликта ссылается на сохранённую пару ревизий. При изменении ревизии повторно запросить конфликт. KEEP_LOCAL ставит локальную версию в очередь, ACCEPT_REMOTE принимает серверную.

## Сценарии

Все вызовы через operator invoke. Однократные операции suspend возвращают AppResult указанного типа, наблюдения возвращают Flow непосредственно.

| Сценарий | Вход | Выход |
| --- | --- | --- |
| SignInUseCase | email, password String | User |
| SignUpUseCase | email, password String | Unit |
| SignOutUseCase | userId | Unit |
| ObserveCurrentUserUseCase | без параметров | Flow<User?> |
| SearchDictionaryUseCase | query String, language, target = kk | List<DictionaryEntry> |
| SaveWordUseCase | userId, Word | SaveOutcome |
| ObserveWordsUseCase | userId, language? = null, query = "" | Flow<List<Word>> |
| DeleteWordUseCase | userId, wordId | Unit |
| GetDueWordsUseCase | userId, language | List<Word> |
| StartLearningSessionUseCase | userId, language | LearningSession |
| SubmitReviewUseCase | userId, sessionId, wordId, ReviewRating, eventId | ReviewHistory |
| FinishLearningSessionUseCase | userId, sessionId | LearningSession |
| ObserveDailyStatsUseCase | userId, day LocalDate, zone ZoneId | Flow<DailyStats> |
| ObserveTotalXpUseCase | userId | Flow<Long> |
| ObserveStreakUseCase | userId, day LocalDate, zone ZoneId | Flow<Int> |
| ObserveSettingsUseCase | userId | Flow<UserSettings> |
| UpdateDailyGoalUseCase | userId, reviews Int > 0 | Unit |
| UpdateReminderUseCase | userId, time LocalTime? | Unit |
| SyncDataUseCase | userId | Unit |

В UI передавать UUID текущего аккаунта и отменять подписки при выходе. Проверка email базовая, пароль не обрезается. Политику регистрации задаёт провайдер. Ошибки полей передаются через ValidationError, чужой владелец через FORBIDDEN, отсутствие через NoResult, устаревшая запись через SyncError.CONFLICT. Локализация в UI. Исключения Flow обрабатывать на границе подписки. CancellationException всегда пробрасывать.

## Расписание

SpacedRepetition.calculate(current, rating, at) → ReviewDecision(progress, xp). at берётся из ClockProvider один раз для нового ответа. День интервала равен 24 часам. Календарные дни статистики рассчитываются отдельно.

| Оценка | База | XP | Изменение освоения в процентных пунктах |
| --- | --- | --- | --- |
| AGAIN | 10 минут | 0 | −20 |
| HARD | 1 день | 5 | +5 |
| GOOD | 3 дня | 10 | +10 |
| EASY | 7 дней | 15 | +15 |

При отсутствии сохранённого интервала использовать базу. После успеха брать максимум базы и удвоенного предыдущего интервала с потолком 365 дней. AGAIN всегда сбрасывает интервал до 10 минут. Пример GOOD → HARD → AGAIN → EASY даёт 3 дня → 6 дней → 10 минут → 7 дней. nextReviewAt = at + interval. Освоение ограничивается 0–100. Увеличивается только один счётчик, неправильный для AGAIN и правильный для остальных. Изменения помечаются PENDING.

## Сохранение ответа

1. UI вызывает newEventId() один раз на логический ответ и сохраняет UUID вместе с входными параметрами до получения подтверждения, включая перезапуск процесса. Повторный клик или сетевой retry использует тот же ключ.
2. До расчёта проверить существующий event. Совпадающие владелец, сессия, слово и оценка возвращают прежнюю квитанцию даже после закрытия сессии. Изменение содержимого под тем же ключом или удалённое событие означает конфликт.
3. Для нового ответа проверить владельца, активность слова, открытую сессию того же языка и прогресс. Рассчитать изменение и вызвать commitReview ровно один раз. expected = null означает отсутствие строки.
4. Database выполняет единую транзакцию Room. Сначала повторить проверку уникального ключа события, затем проверить владельца и актуальность слова и сессии, сравнить текущий снимок прогресса с expected по всем полям в одной точности времени. При несовпадении откатить всё и вернуть CONFLICT. Иначе вставить историю, заменить прогресс и записать очередь синхронизации. Не начислять XP отдельной операцией. При сбое откатить все изменения. При гонке по ключу перечитать квитанцию и сравнить вход. После конфликта прогресса перечитать снимок и пересчитать с тем же eventId.
5. Network сохраняет исходный ключ при отправке. Требуются серверная уникальность события, проверка связей и согласование конкурирующих изменений с нескольких устройств. Для Supabase включить RLS на пользовательских таблицах и проверять auth.uid() для чтения и записи, включая владельцев связанных строк. Привилегированные ключи в клиент не включать. Политики и транзакции ещё не реализованы. Проверить интеграционными тестами изоляцию аккаунтов, гонки и откат. JVM fake проверяет только контракт.
