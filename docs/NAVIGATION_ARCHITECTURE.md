# Lexi · Навигация 1.6

## Корневой поток

NavHost и типы маршрутов находятся в app/navigation. MainActivity открывает LexiApp внутри прежней MaterialTheme. StartupViewModel получает application context и Optional<SessionSource> от Hilt. Проверка настроек и сессии предшествует созданию контроллера. Loading — временное состояние, оно не попадает в историю.

| Условие | Какой граф создаётся |
| --- | --- |
| DataStore ещё читается или сессия Checking | Никакой. Отображается индикатор |
| Ошибка ввода-вывода | Повтор чтения или записи с сохранением выбранного языка в памяти |
| Подтверждённая сессия | Main и вложенные маршруты обучения |
| Подтверждённый выход LoggedOut | Auth |
| Нет сессии, локальный выбор уже сохранён | Auth |
| Остальные случаи | Startup |

В DataStore lexi_startup записывается только ISO-код onboarding_language. Это предпочтение установки для первого запуска. Оно не изменяет UserSettings, язык перевода или права аккаунта. OnboardingViewModel использует SavedStateHandle для незавершённого выбора. OnboardingRoute наблюдает StateFlow через collectAsStateWithLifecycle и обрабатывает completed в RESUMED. Повторная запись блокируется, переход происходит после сохранения. Back с выбора языка возвращает Welcome. После смены корня Back не открывает старый граф.

## Карта маршрутов

Все типы объявлены с @Serializable в Routes.kt. Применены Navigation Compose 2.9.7, плагин Kotlin Serialization 2.2.10 и serialization-core 1.9.0. Регистрация через composable<T> и navigation<T>, извлечение через toRoute<T>. Не склеивать URI из строк.

| Граф | Destination | Аргумент | Действие |
| --- | --- | --- | --- |
| StartupGraph | Welcome | — | Продолжить к Onboarding |
| StartupGraph | Onboarding | — | Выбрать язык, сохранить и открыть Auth |
| AuthGraph | SignIn | — | Перейти к SignUp |
| AuthGraph | SignUp | — | Вернуться к SignIn через popBackStack |
| MainGraph | Home | — | Открыть Search или выбрать язык для Learning |
| MainGraph | Search | — | Back к вызвавшему разделу |
| MainGraph | Dictionary | — | Открыть Search или передать UUID выбранного слова |
| MainGraph | WordDetails | wordId | Проверить UUID, затем запросить слово текущего владельца |
| MainGraph | Statistics | — | Корень вкладки статистики |
| MainGraph | Profile | — | Перейти к Settings |
| MainGraph | Settings | — | Back к профилю |
| LearningGraph | Learning | languageCode | Начать повторение для одного изучаемого языка |
| LearningGraph | LearningResult | sessionId | Вернуться на Home |

~~~mermaid
flowchart TD
    Loading --> Welcome --> Onboarding --> SignIn
    Loading --> SignIn
    SignIn <--> SignUp
    Loading -->|подтверждённая сессия| Home
    SignIn -->|подтверждение сессии| Home
    SignUp -->|подтверждение сессии| Home
    Home <--> Dictionary
    Home <--> Statistics
    Home <--> Profile
    Home --> Search
    Dictionary --> Search
    Dictionary --> WordDetails
    Home --> Learning --> LearningResult --> Home
    Profile --> Settings
    Settings -->|подтверждённый выход из любого защищённого экрана| SignIn
~~~

## Сессия и восстановление

Сейчас SessionModule объявляет @BindsOptionalOf без реализации. Отсутствующий источник даёт Unavailable. Production не создаёт подтверждение входа. Кнопки Auth переключают только формы-заглушки. Никакой переключатель сборки не открывает Main.

После интеграции AuthRepository архитектор подключает единственную привязку SessionSource в app. Источник публикует Checking до окончания восстановления, SignedOut при отсутствии сессии, Confirmed после проверки и LoggedOut при подтверждённом выходе. Для offline-first восстановление ранее проверенной локальной сессии должно учитывать действительность, срок действия и политику отзыва. Не требовать обязательного запроса при каждом старте. Локальный выбор языка или UUID сами по себе не подтверждают вход.

Для доступа в Main обе метки должны быть ненулевыми UUID. Confirmed содержит owner и локальную epoch — случайную метку отдельного входа, не токен. Сохранять метку только на срок той же подтверждённой сессии. Новый вход даже в прежний аккаунт получает другую метку. Ключ Compose key(root) отделяет rememberNavController и сохранённые вкладки. При смене корня старый контроллер удаляется из композиции. Для восстановления после пересоздания Activity нужен тот же корень. На выходе дополнительно отменять подписки, задания, очищать пользовательские кэши и секреты в слое сессии. Защищённые destinations вообще не регистрируются вне Root.Main. Обязательны отдельные проверки доступа в репозиториях, локальных запросах и Supabase RLS.

## Вкладки и Back

Material 3 NavigationBar видна только в Home, Dictionary, Statistics, Profile. Выбранная вкладка определяется фактической destination. Повторное нажатие игнорируется. Переключение использует popUpTo<Home> с saveState, launchSingleTop и restoreState. Back из дочернего экрана возвращает к источнику, из другой вкладки на Home. На Home системный Back выходит из приложения. Действия принимаются от текущей записи в RESUMED, поэтому старый callback во время анимации не открывает повторный маршрут.

После подтверждённого завершения занятия обработчик получает sessionId. При переходе к LearningResult удаляются записи выше Home без сохранения. Back и кнопка возврата ведут на Home. Само завершение сессии выполняет будущая LearningViewModel через FinishLearningSessionUseCase.

## Аргументы и уведомления

Разрешены канонические ненулевые UUID и точные ISO-коды из Language.studyLanguages. Learning получает только код, необходимый GetDueWordsUseCase и StartLearningSessionUseCase. Не передавать профили, слова, пароли, ключи, токены или тексты ответов. Некорректные значения не запускают бизнес-операции. Не писать аргументы в логи.

Внешние deep links пока не зарегистрированы. Для будущего уведомления WorkManager использовать явный PendingIntent, дождаться завершения проверки сессии, сопоставить владельца задания и текущую сессию через reminderTarget. Не доверять переданным извне данным. Проверить актуальность задания и наличие слов в репозитории. Переход выполнять один раз в RESUMED. При выходе удалить ожидающий запрос. Смена владельца исключает автоматический переход.

## Подключение экранов

UI/UX заменяет Placeholder на FeatureRoute и передаёт в FeatureScreen только состояние и callbacks. NavController остаётся в app. Функции навигации не вызываются из тела Composable при каждой рекомпозиции. Для одноразового действия после успешного сохранения применять lifecycle-aware эффект и подтверждение обработки. Для Dictionary предусмотрены callbacks поиска и выбора существующего UUID. Для Learning предусмотрены выбранный язык и callback результата с реальным UUID завершённой сессии. Заглушки не создают фиктивные записи. Пока реальных данных нет, открыть WordDetails и LearningResult через эти заглушки нельзя.

Функциональны Welcome и локальный выбор языка. SignIn, SignUp и защищённые экраны демонстрируют структуру переходов без авторизации, сетевых запросов и записи прогресса. Проверки защищённой навигации с тестовыми идентификаторами находятся только в androidTest.

## Проверки

RoutingTest проверяет правила маршрутизации на JVM. NavigationTest проверяет Compose-переходы в изолированном хосте на Android. Для проверки на отдельном тестовом устройстве запускать gradlew.bat :app:connectedDebugAndroidTest --max-workers=2. Дополнительно вручную проверить поворот экрана, повторный запуск приложения после выбора языка, системный Back и смену аккаунта после подключения авторизации.
