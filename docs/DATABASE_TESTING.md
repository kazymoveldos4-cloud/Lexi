# LexiDatabase · проверка схемы и DAO

## Открытие и время жизни

LexiDatabase в :data:database наследует RoomDatabase и регистрирует семь [Entity](DATABASE_SCHEMA.md), восемь [DAO](DATABASE_QUERIES.md) и StorageConverters. DailyStats остаётся вычисляемой моделью. LexiDatabaseFactory.create(context) передаёт applicationContext в Room.databaseBuilder с именем lexi.db. Фабрика строит экземпляр, фактическое открытие файла происходит при обращении к базе. В приложении фабрика пока не вызывается. На Stage 2.6 вызвать один раз из @Singleton provider в SingletonComponent. Не открывать базу на экран или на запрос, не закрывать общий экземпляр из DAO. При контролируемом завершении владельца сначала отменить подписки и дождаться операций, затем вызвать close().

Запросы на главном потоке не разрешены. В фабрике нет удаления файла, повторного создания после исключения или destructive fallback. Ошибки открытия и миграции передать владельцу, не писать данные строк в лог. За recovery при физической порче файла отдельно отвечает выбранный SQLite-драйвер, такой сбой не моделировался.

## Схема и процессор

Room 2.8.5 через KSP создал LexiDatabase_Impl, UserDao_Impl, UserProfileDao_Impl, UserSettingsDao_Impl, WordDao_Impl, WordProgressDao_Impl, LearningSessionDao_Impl, ReviewHistoryDao_Impl и StatisticsDao_Impl. Сгенерированный Kotlin находится под data/database/build/generated/ksp/debug и не включается в Git. В исходниках генератора проверены protected suspend вставки, создание ReviewActivity и ReviewTotals и performInTransactionSuspending для finish.

[Экспорт v1](../data/database/schemas/kz.lexi.data.database.LexiDatabase/1.json) получен из @Database. Identity hash — d8a9eb22a101c82cb29641008886df2f. Сверены 7 таблиц, 67 колонок с типами и допустимостью NULL, PK, 7 FK RESTRICT, 13 явных индексов, включая 3 UNIQUE. Каждая таблица содержит поля RecordMetaColumns. Сохранять JSON в Git, не редактировать вручную.

## Протокол проверки

- Локальная генерация и сборка DAO через KSP прошли. Изменение видимости методов не потребовалось.
- На независимой SQLite 3.45.3 применены createSql таблиц и индексов из экспорта, подготовлены 53 текста @Query. Проверены выборки, владелец, связи, дубликаты, даты, статистика, ACK, soft deletion и сохранение истории. Это не исполняет Android-код сгенерированных DAO.
- В database-debug-androidTest.apk проверены четыре исходных класса тестов Stage 2.4, AndroidJUnitRunner и побайтовое совпадение assets/kz.lexi.data.database.LexiDatabase/1.json с экспортом. При подготовке устройства в adb отсутствовали. Из 36 инструментальных тестов выполнено 0. Runtime-результаты не подтверждены.

## Android-тесты

Исходники в data/database/src/androidTest/kotlin/kz/lexi/data/database. AndroidJUnit4 и ApplicationProvider используют контекст тестируемого приложения. Fixtures создают два синтетических аккаунта без авторизации. Для каждого из 35 тестов MemoryFixture создаёт отдельный Room.inMemoryDatabaseBuilder и закрывает базу в @After. Корутины выполняются на Dispatchers.IO с реальным тайм-аутом 30 секунд. Подписки читаются через first или Channel с отменой и join в finally. Допустимы повторные выдачи при инвалидации всей таблицы.

|Класс|Число|Проверяемое поведение|
|---|---:|---|
|SchemaTest|3|Семь таблиц без служебных, DAO, user_version, FK, foreign_key_check, уникальные индексы, asset, профиль и nullable-настройки|
|WordStorageTest|9|Два владельца, три отказа SQLiteConstraintException на составных FK, Unicode и литералы, дубли, правки, tombstone и XP, Flow, очереди и ACK|
|LearningStorageTest|7|Due и наносекунды, сравнение снимка, повтор finish, UUID, Long XP, удалённые события, DST и Flow|
|AtomicWritesTest|16|[Транзакции](DATABASE_TRANSACTIONS.md), повтор, конкуренция, откат и защита XP|
|PersistenceTest|1|Слово, URI, метаданные, прогресс и Duration после закрытия и повторного открытия временного файла|

PersistenceTest создаёт имя lexi-test-<UUID>.db и удаляет только его через context.deleteDatabase в finally. Внутренние вставки и тестовые изменения deleted_at подготавливают состояние без публичной операции начисления XP. Они не заменяют атомарный ReviewWrite. Проверка owner ID не подтверждает Auth. Для sync всё ещё требуется монотонный updated_at, перенос между устройствами потребует согласованных ревизий.

## Миграции

Для v1 список Migration пуст. Room Gradle Plugin добавляет schemas к androidTest assets, повторный sourceSets не нужен. См. [руководство AndroidX](https://developer.android.com/training/data-storage/room/migrating-db-versions). При реальном изменении структуры повысить VERSION, добавить явный переход в список фабрики и сохранить обе схемы. Для каждой начальной версии через MigrationTestHelper.createDatabase создать временный файл, заполнить SQL-данными соответствующей версии для двух аккаунтов и закрыть. Вызвать runMigrationsAndValidate с проверкой удалённых таблиц и теми же миграциями. Снова открыть через Room и сверить UUID, прогресс с точностью времени, XP, статусы, tombstones, владельцев и PRAGMA foreign_key_check. Проверить также пропуск промежуточных версий и отсутствие пути миграции. До появления v2 такой переход не проверялся.

## Запуск из корня проекта в PowerShell

~~~powershell
.\gradlew.bat :data:database:assembleDebug :data:database:testDebugUnitTest --max-workers=2
.\gradlew.bat :data:database:assembleDebugAndroidTest --max-workers=2
adb devices -l
.\gradlew.bat :data:database:connectedDebugAndroidTest --max-workers=2
.\gradlew.bat :app:connectedDebugAndroidTest --max-workers=2
~~~

Последние две команды требуют авторизованного устройства. Повторить на API 26 и 37. Проверить отчёты модулей в build/reports/androidTests/connected, сохранить API, SHA, результаты и причины пропусков. Сборка APK не подтверждает прохождение тестов.

## Stage 2.6

К 36 тестам базы добавляются 10 тестов приложения, включая 5 в LocalGraphTest. Для проверки необходимы обе задачи connectedDebugAndroidTest. См. [граф Hilt, изоляцию данных и правила версий](LOCAL_DATA_SOURCES.md).
