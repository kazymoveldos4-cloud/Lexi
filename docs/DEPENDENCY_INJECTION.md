# Lexi · Внедрение зависимостей 1.4

## Активный граф

Точка сборки приложения — :app. Android создаёт LexiApplication (@HiltAndroidApp, зарегистрирована в манифесте). MainActivity с @AndroidEntryPoint получает доступ к родительскому графу через компоненты ActivityRetainedComponent и ActivityComponent. Экран не запрашивает зависимостей. DebugGraph из src/debug принудительно запрашивает все пять ключей для проверки компилятором. В release этой точки входа нет. Не использовать её как локатор сервисов.

| Модуль в SingletonComponent | Ключ | Значение |
| --- | --- | --- |
| CoreModule | ClockProvider | ClockProvider.SYSTEM |
| CoreModule | IdGenerator | IdGenerator.RANDOM |
| DispatcherModule | @IoDispatcher CoroutineDispatcher | Dispatchers.IO для блокирующего ввода-вывода |
| DispatcherModule | @DefaultDispatcher CoroutineDispatcher | Dispatchers.Default для вычислений |
| DispatcherModule | @MainDispatcher CoroutineDispatcher | Dispatchers.Main для UI |

Все пять методов @Provides без scope. Компонент определяет видимость, а существующие источники и пулы уже возвращают общие экземпляры. Не создавать отдельный Executor и не закрывать общие пулы. Указывать одинаковый qualifier в методе и точке внедрения. Не добавлять неквалифицированный CoroutineDispatcher. SpacedRepetition — чистый Kotlin object, вызывается напрямую.

Плагины применены только к app. Hilt Android, compiler и plugin используют одну версию 2.59.2. Для генерации используется KSP2 2.3.6. KAPT и kotlin-android не требуются. См. [поддержку AGP 9](https://github.com/google/dagger/releases/tag/dagger-2.59), [исправления Hilt](https://github.com/google/dagger/releases/tag/dagger-2.59.2), [KSP2](https://github.com/google/ksp/releases/tag/2.3.6) и [настройку Hilt](https://dagger.dev/hilt/gradle-setup).

## Как подключать слой данных

Следующие файлы — план работ. Реализаций и привязок пока нет. Согласовать изменения графа Gradle с архитектором. Сохранять направление зависимостей из [архитектуры](ARCHITECTURE.md). В core и domain не импортировать Hilt. Сначала добавить реальные реализации и тесты, затем включать соответствующие модули и потребителей в одном PR.

**Database Developer** создаёт в data/database файлы LexiDatabase.kt, UserDao.kt, WordDao.kt, LearningDao.kt, StatisticsDao.kt, SettingsDao.kt, SyncDao.kt, Entity и миграции. Для каждой таблицы проверить изоляцию по владельцу. В worker подготовить SyncWorker.kt и ReviewReminderWorker.kt. Согласовать с Network транзакцию commitReview из [domain](DOMAIN_CONTRACTS.md).

**Network Developer** создаёт в data/network файлы DictionaryApi.kt, AuthRemoteSource.kt, SyncRemoteSource.kt, DTO и адаптеры. В data/repository создаёт восемь реализаций из таблицы ниже и мапперы. Не возвращать DTO и Entity через domain. До включения в граф проверить поддерживаемые языковые пары, права и реальные ответы.

**Architect** добавляет в app/di модули по мере готовности. Для типов из database и network, используемых напрямую в app, сначала объявить прямые implementation на соответствующие модули. Другой вариант — разместить фабрики рядом с реализациями и экспортировать узкие интерфейсы. Не создавать обратную зависимость на app.

- DatabaseModule.kt предоставляет @Singleton LexiDatabase через @ApplicationContext, с миграциями и без потери пользовательских данных. DAO получать методами базы, отдельный scope обычно не нужен. При отдельной БД на аккаунт вместо глобальной БД внедрять менеджер с контролируемым закрытием.
- NetworkModule.kt предоставляет общие OkHttpClient, Retrofit и клиент Supabase через @Provides. Использовать @Singleton только для дорогостоящих клиентов с общим пулом и управляемой сессией. Разные URL и политики авторизации разделять qualifiers. Не отправлять авторизацию Supabase внешнему словарю. Проверять текущую сессию при выполнении запроса.
- RepositoryModule.kt использует @Binds для доступной через @Inject реализации. Для обычных Kotlin-конструкторов использовать @Provides с явными аргументами. Один ключ должен иметь одну привязку. Scope назначать только при необходимости разделять состояние или ресурс.
- UseCaseModule.kt предоставляет обычные конструкторы через @Provides без scope. Не регистрировать сценарий до готовности всех его параметров. В таблице указаны полные имена классов без пакета.

| Будущий контракт → реализация | Сценарии с этим репозиторием | Дополнительные аргументы |
| --- | --- | --- |
| AuthRepository → AuthRepositoryImpl | SignInUseCase, SignUpUseCase, SignOutUseCase, ObserveCurrentUserUseCase | — |
| UserRepository → UserRepositoryImpl | Пока нет отдельного сценария профиля | — |
| DictionaryRepository → DictionaryRepositoryImpl | SearchDictionaryUseCase | — |
| WordRepository → WordRepositoryImpl | ObserveWordsUseCase, SaveWordUseCase, DeleteWordUseCase | Для сохранения и удаления ClockProvider |
| LearningRepository → LearningRepositoryImpl | GetDueWordsUseCase, FinishLearningSessionUseCase, StartLearningSessionUseCase | Всем ClockProvider, для старта также IdGenerator |
| WordRepository и LearningRepository | SubmitReviewUseCase | ClockProvider и IdGenerator |
| StatisticsRepository → StatisticsRepositoryImpl | ObserveDailyStatsUseCase, ObserveTotalXpUseCase, ObserveStreakUseCase | — |
| SettingsRepository → SettingsRepositoryImpl | ObserveSettingsUseCase, UpdateDailyGoalUseCase, UpdateReminderUseCase | — |
| SyncRepository → SyncRepositoryImpl | SyncDataUseCase | — |

Пример будущего метода в UseCaseModule после подключения обоих репозиториев

~~~kotlin
@Provides
fun submitReview(
    words: WordRepository,
    learning: LearningRepository,
    clock: ClockProvider,
    ids: IdGenerator,
): SubmitReviewUseCase = SubmitReviewUseCase(words, learning, clock, ids)
~~~

## Потребители и сессии

UI/UX создаёт @HiltViewModel с @Inject constructor, принимает сценарии и при необходимости SavedStateHandle. Получать ViewModel в точке навигации, передавать Compose состояние и обработчики событий. @ViewModelScoped подходит для состояния одной модели экрана, @ActivityRetainedScoped — для общего состояния между пересозданиями Activity. Не удерживать Activity в родительских компонентах.

Для [WorkManager](https://developer.android.com/training/dependency-injection/hilt-jetpack) позже подключить AndroidX Hilt Work и его компилятор в модуле воркера. В @HiltWorker использовать @AssistedInject, пометить Context и WorkerParameters через @Assisted. Доступны зависимости SingletonComponent без scope или с @Singleton. Архитектор добавляет Configuration.Provider в LexiApplication, передаёт HiltWorkerFactory и исключает штатный инициализатор WorkManager, сохраняя остальные AndroidX Startup initializers.

SingletonComponent живёт дольше входа в аккаунт. Не хранить в нём снимок текущего пользователя. При выходе остановить подписки и задания владельца, отменить запросы, сбросить сессию, токены и кеши в памяти. Отложенные записи изолировать по userId до повторного входа владельца. Перед применением результата повторно сверять владельца. Секреты и токены исключить из репозитория и логов. [Секретные ключи Supabase](https://supabase.com/docs/guides/api/api-keys) и service_role допустимы только на доверенном сервере. RLS и тесты межпользовательской изоляции ещё предстоит реализовать.

## Проверки и замены

JVM-тесты передают ClockProvider и IdGenerator непосредственно в конструктор. Для диспетчеров использовать тестовые реализации с общим планировщиком. ProvidersTest вызывает методы напрямую. GraphInstrumentedTest проверяет фактический граф приложения на устройстве через DebugGraph. Запускать на отдельном тестовом эмуляторе командой gradlew.bat :app:connectedDebugAndroidTest --max-workers=2.

Для будущих [Hilt-тестов](https://dagger.dev/hilt/testing) подключить hilt-android-testing и kspAndroidTest с hilt-compiler той же версии, настроить runner с HiltTestApplication и @HiltAndroidTest с HiltAndroidRule. Отделить такие тесты от проверки настоящей LexiApplication. В androidTest использовать @TestInstallIn(components = [SingletonComponent::class], replaces = [CoreModule::class]) и вернуть оба ключа, включая заменитель часов и предсказуемый генератор. При замене DispatcherModule сохранить три qualifier. Не устанавливать второй модуль поверх существующих ключей без replaces.
