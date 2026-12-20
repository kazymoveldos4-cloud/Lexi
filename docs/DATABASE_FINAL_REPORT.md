# Lexi · Финальный аудит Database Layer

## Состав и границы интеграции

Ветка feature/database, исходный HEAD 7502218. После fetch origin/develop указывает на d98e5cb и является предком HEAD. До локальных правок разница составляла 14 коммитов и 163 файла. В сравнение попадает весь Stage 1 (до 86d8b2a). Перед интеграцией согласовать этот объём и повторно проверить базовую ветку. Слияние не выполнялось.

| Этап | Результат |
| --- | --- |
| 2.1 · 708b168 | Room и KSP |
| 2.2 · 0f82754 | Сущности, ключи, преобразователи |
| 2.3 · fea2e08 | DAO и проекции |
| 2.4 · 1cc568e | LexiDatabase, экспорт v1, Android-тесты |
| 2.5 · efff388 | Атомарные операции, XP и повторы |
| 2.6 · 7502218 | Hilt, мапперы, локальные источники |
| 2.7 · 13175ab | Проверка времени ответа, предельных дат и адаптеров, аудит и передача |

Проверены зависимости 18 модулей без циклов. :app собирает граф. :data:repository использует :domain, :core:model, :data:database и :data:network. :data:database зависит от :core:common и :core:model. :worker зависит от :domain. У feature нет прямого доступа к DAO. Публичные интерфейсы репозиториев сохранены. В JVM-моделях отсутствуют импорты Android и Room.

DatabaseModule предоставляет через SingletonComponent одну LexiDatabase на процесс, DatabaseTransactions, LocalStorage и LocalWrites. LexiDatabaseFactory использует applicationContext. Все DAO получаются от базы. При logout базу не закрывают. DebugGraph проверяет доступность привязок. LocalGraphTest получает реальные singleton через точку входа, а для записей вызывает провайдеры с отдельной Room в памяти. Это не сквозной тест production-файла с пользовательскими данными.

## Схема и запросы

Room v1, identity hash `d8a9eb22a101c82cb29641008886df2f`. Сопоставлены JSON и аннотации сущностей, включая первичные ключи, типы, nullable, уникальность, 67 колонок, 13 явных индексов и 7 FK с RESTRICT на удаление и изменение. Составные ссылки включают владельца. Новая миграция не нужна.

```mermaid
erDiagram
    users ||--o| user_profiles : profile
    users ||--o| user_settings : preferences
    users ||--o{ words : owns
    users ||--o{ learning_sessions : starts
    words ||--o| word_progress : tracks
    words ||--o{ review_history : reviews
    learning_sessions ||--o{ review_history : contains
```

| Таблица или проекция | DAO | @Query | @Insert |
| --- | --- | ---: | ---: |
| users | UserDao | 6 | 1 |
| user_profiles | UserProfileDao | 6 | 1 |
| user_settings | UserSettingsDao | 9 | 1 |
| words | WordDao | 9 | 1 |
| word_progress | WordProgressDao | 11 | 1 |
| learning_sessions | LearningSessionDao | 7 | 1 |
| review_history | ReviewHistoryDao | 8 | 1 |
| Агрегаты review_history | StatisticsDao | 7 | 0 |
| Всего | 8 | 63 | 7 |

55 различных текстов SQL после удаления внешних пробелов. Одинаковые запросы используются в suspend и Flow. Все 63 содержат :userId. Поиск через instr обрабатывает %, _ и обратную косую черту буквально. Нормализация слова и перевода использует trim и lowercase. Каноническая эквивалентность NFC/NFD не гарантируется. Новое правило потребует пересчёта ключей и разрешения коллизий. Для активных слов действует уникальность по владельцу, языкам и нормализованной паре. При удалении active_key получает UUID.

В SQLite 3.45.3 на ПК восстановлена схема из JSON, проверены EXPLAIN всех запросов, изоляция, дубли, очередь, поиск, XP, tombstone, закрытие сессии, ACK, конфликты, лимиты и foreign_key_check. EXPLAIN QUERY PLAN для поиска, дубля, due, истории сессии, периода и pending показал индексный доступ. Для пяти планов требуется временная сортировка части или всего результата. Поиск подстроки сканирует подходящие записи владельца. Словарь, due и история могут возвращать большие списки. Перед добавлением пагинации или индексов измерить объём и задержки на устройстве. В due используется JOIN без запроса на каждую строку.

## Типы, транзакции и время

StorageConverters сохраняет UUID, Instant (26 цифр, 9 на наносекунды), Duration, LocalDate, LocalTime, ZoneId, Language, ReviewRating, SyncStatus и URI. Null сохраняется. EntityMapping преобразует User, UserProfile, UserSettings, Word и LearningSession. ReviewMapping преобразует WordProgress, ReviewHistory и RecordMeta. Служебные ключи не попадают в Domain. Ошибки формата и дат классифицируются как CORRUPTED. READ, WRITE, FULL, CONFLICT и REJECTED различаются. Отмена распространяется, ошибка Flow не подменяется пустой коллекцией.

Инициализация аккаунта добавляет недостающие строки в транзакции с сохранением настроек. Для одинаковых слов уникальный индекс разрешает гонку, классификация дубля выполняется после отката. Для ReviewWrite проверяются квитанция, владелец, слово, сессия, рейтинг, awardXp, счётчики и полный предыдущий снимок. История и прогресс записываются в withTransaction. Нулевая затронутая строка вызывает откат. Повтор события с той же идентичностью возвращает исходную квитанцию даже после закрытия сессии. Чужой UUID не выдаёт чужую запись. Tombstone резервирует идентификатор. XP суммируется как Long по активной истории независимо от удаления слова. На устройстве прошли тесты конкурентных записей и отката Room.

Устранена блокировка третьего ответа за один тик. Для известного интервала сравнение Duration.between(at, nextReviewAt) <= interval эквивалентно проверке времени предыдущего ответа без вычитания за пределы Instant. Дополнительно проверяется createdAt. Без расписания используется updatedAt. Проверка общая для SubmitReviewUseCase, SpacedRepetition и ReviewChange. Реальный откат до предыдущего ответа отклоняется. Техническая версия записи растёт минимум на 1 нс, при исчерпании диапазона возникает конфликт. Непредставимое расписание даёт ValidationError до записи. reviewedAt, nextReviewAt и endedAt не сдвигаются для ACK. Для редактирования слова более старая версия по-прежнему отклоняется.

## Передача Repository и Network

| Domain Repository method | Локальная операция | Будущая удалённая зависимость | Что осталось |
| --- | --- | --- | --- |
| Auth.observeCurrentUser, restoreSession | Нет, initialize после подтверждения | Auth session | Восстановление и проверка сессии |
| Auth.signUp, signIn, signOut, resetPassword | Нет | Auth API | Защищённая сессия, отзыв и очистка подписок |
| User.profile, updateProfile | profile, rename | Профиль | Вернуть обновлённую модель, согласовать конфликты |
| Word.observeWords, word | observeWords, word | Дельты словаря | Связать сессии, определить обработку Failure для Flow |
| Word.save, softDelete | LocalWrites.saveWord, softDelete | Upsert и tombstone | Согласовать параметр at и локальные часы, ACK |
| Dictionary.lookup | Нет | Внешний словарь | DTO, языки, timeout и ошибки |
| Learning.due, progress, start, session, finish | Одноимённые методы LocalStorage | Сессии и прогресс | Проверить владельца и версии |
| Learning.history, event, commitReview | history, event, LocalWrites.commitReview | Atomic RPC | Повторы, серверная квитанция и сверка XP |
| Statistics.daily, totalXp, period | daily, totalXp, period | Дельты истории | Сформировать DailyStats по ZoneId и полуоткрытым границам DST |
| Statistics.streak | streakInput | Полнота истории | Согласовать правило серии |
| Settings.observe, updateGoal, updateReminder, updateTranslationLanguage | observeSettings и три обновления | Настройки | Обработка отсутствия и конфликтов |
| Sync.observe, sync, pendingCount | batch и acknowledge частично | Протокол обмена | Состояние, точный счётчик, повторы и курсор |
| Sync.conflicts, resolve | batch(CONFLICT) | Разрешение конфликтов | Полный обход, идентичность и применение решения |

LocalSync принимает пакеты 1–100. Для единичных таблиц результат ограничен первичным ключом. Списки упорядочены по версии и ключу. PENDING включает удаления. ACK требует владельца, ключ, статус PENDING и совпадающую версию. Повторный или устаревший ACK не меняет строку. Пакет не даёт гарантии доставки.

PostgreSQL должен проверять владельца через подтверждённую сессию, применять RLS для чтения и записи с USING и WITH CHECK, сохранять составные FK и уникальность события. Не передавать service role в приложение. Серверный RPC должен атомарно сверять ожидаемую ревизию, дедуплицировать eventId, проверять награду и возвращать квитанцию. Нужны серверные версии, курсор, согласование точности времени, удалений и конфликтов. Запрещено переносить токены Auth во внешний словарь.

## Безопасность и память

lexi.db размещается Room в приватном каталоге databases приложения. Шифрование базы отдельно не реализовано. allowBackup выключен, database и device_database исключены из backup и переноса, cleartext запрещён конфигурацией сети. Полей паролей и токенов нет. В production Kotlin не найдены Log.*, тестовые триггеры, GlobalScope, runBlocking или принудительное открытие на Main. Поиск распространённых форматов ключей в истории HEAD и проверка имён файлов не обнаружили совпадений. Это ограниченная статическая проверка.

Owner поступает от вызывающего кода. Проверять авторизацию нужно отдельно. При смене аккаунта Repository обязан отменять старые подписки, очищать кэш и проверять актуальность сессии перед публикацией результата, включая повторный вход того же пользователя. В Presentation есть тесты смены владельца и поздних результатов. Сквозная интеграция с Auth отсутствует. Room управляет suspend и Flow. Дублирующиеся подписки на уровне будущего Repository ещё нельзя исключить. Memory Profiler, LeakCanary на устройстве и benchmarks не запускались.

## Проверки и ограничения

Локально прошли projects, assembleDebug и testDebugUnitTest обоих модулей данных (database и repository), общие testDebugUnitTest test, lintDebug, assembleDebug, assembleDebugAndroidTest и :app:assembleRelease. Все вызовы Gradle используют --max-workers=2. По XML прошли 110 JVM-тестов, ошибок, падений и пропусков 0. Сохранены 105 исходных, добавлены два теста Domain, один ReviewChange и два LocalWrites. LocalGraphTest усилен до трёх ответов за один тик с повтором каждого события. Проверки времени используют фиксированные моменты. Унаследованный ExampleUnitTest проверяет только арифметику и не даёт покрытия поведения приложения. В отдельных тестах используются случайные UUID. Проверки реальной сети не обнаружены.

Lint показал 23 предупреждения (9 NewerVersionAvailable, 7 UnusedResources, 5 GradleDependency, 2 AndroidGradlePluginVersion), ошибок нет. В releaseRuntimeClasspath нет LeakCanary. Проверены объединённый release-манифест и DEX в APK. В app-release-unsigned.apk есть LexiDatabase_Impl, отсутствуют DebugGraph, LeakCanary, LocalGraphTest, AtomicWritesTest и CREATE TRIGGER. Подпись не настраивалась. В android-ci.yml проверены команды JVM, lint, сборки и архивирование отчётов. CI собирает тестовые APK, архивирует тестовый APK приложения и не запускает connected tests. Результат удалённого запуска не проверен.

### Android Runtime Validation выполнена

20.12.2026 на физическом Samsung Galaxy A56 (SM-A566E), Android 17, выполнены обе задачи connectedDebugAndroidTest. База прошла 36/36 за 47 с, приложение 10/10 за 31 с. Время указано по журналу Gradle. Обе задачи завершились BUILD SUCCESSFUL. Вместе с 110/110 JVM-тестами пройдено 156/156, failures, errors и skipped равны нулю.

В XML из build/outputs/androidTest-results/connected/debug обоих модулей сверены имена классов и методов с @Test. Пропусков и дублей нет. При передаче результата GraphInstrumentedTest.applicationExposesExpectedBindings слушатель AndroidTestResultListener.executionFinished (строка 294) выбросил ArrayIndexOutOfBoundsException. Журнал фиксирует сбой обработки уведомления о завершении, а XML содержит успешный результат этого теста. При повторении проверить полноту XML и сохранить журнал. Причина внутри инструмента не установлена.

Android Runtime Validation выполнена на указанном устройстве. Memory Profiler и LeakCanary на устройстве отдельно не проверялись.

Команды для повторной проверки

```powershell
.\gradlew.bat :data:database:connectedDebugAndroidTest --max-workers=2
.\gradlew.bat :app:connectedDebugAndroidTest --max-workers=2
```

Результат удалённого CI перед интеграцией проверяется отдельно.
