# Lexi · Навигация 4.6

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
| AuthGraph | SignIn | — | Вход, регистрация, OTP и восстановление через AuthPanel |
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
    Loading -->|подтверждённая сессия| Home
    SignIn -->|подтверждение сессии| Home
    Home <--> Dictionary
    Home <--> Statistics
    Statistics --> LearningResult
    LearningResult --> Learning
    Home <--> Profile
    Home --> Search
    Dictionary --> Search
    Dictionary --> WordDetails
    Home --> Learning --> LearningResult --> Home
    Profile --> Settings
    Settings -->|подтверждённый выход из любого защищённого экрана| SignIn
~~~

## Сессия и восстановление

StartupViewModel наблюдает SessionManager.active и восстанавливает вход через AuthRepository.
При выходе, потере сессии или смене эпохи защищённый граф удаляется.
Смена онлайн-режима в пределах одной сессии сохраняет вкладки.
SignIn и регистрация используют AuthPanel с общей AuthViewModel.

Для доступа в Main обе метки должны быть ненулевыми UUID. Confirmed содержит owner и локальную epoch — случайную метку отдельного входа, не токен. Сохранять метку только на срок той же подтверждённой сессии. Новый вход даже в прежний аккаунт получает другую метку. Ключ Compose по владельцу и эпохе отделяет rememberNavController и сохранённые вкладки. При смене корня старый контроллер удаляется из композиции. Для восстановления после пересоздания Activity нужен тот же корень. На выходе дополнительно отменять подписки, задания, очищать пользовательские кэши и секреты в слое сессии. Защищённые destinations вообще не регистрируются вне Root.Main. Обязательны отдельные проверки доступа в репозиториях, локальных запросах и Supabase RLS.

## Вкладки и Back

Material 3 NavigationBar видна только в Home, Dictionary, Statistics, Profile. Выбранная вкладка определяется фактической destination. Повторное нажатие игнорируется. Переключение использует popUpTo<Home> с saveState, launchSingleTop и restoreState. Back из дочернего экрана возвращает к источнику, из другой вкладки на Home. На Home системный Back выходит из приложения. Действия принимаются от текущей записи в RESUMED, поэтому старый callback во время анимации не открывает повторный маршрут.

После подтверждённого завершения занятия обработчик получает sessionId. При переходе к LearningResult удаляются записи выше Home без сохранения. Back и кнопка возврата ведут на Home. Само завершение сессии выполняет будущая LearningViewModel через FinishLearningSessionUseCase.

## Аргументы и уведомления

Разрешены канонические ненулевые UUID и точные ISO-коды из Language.studyLanguages. Learning получает только код, необходимый GetDueWordsUseCase и StartLearningSessionUseCase. Не передавать профили, слова, пароли, ключи, токены или тексты ответов. Некорректные значения не запускают бизнес-операции. Не писать аргументы в логи.

Внешние deep links пока не зарегистрированы. Для будущего уведомления WorkManager использовать явный PendingIntent, дождаться завершения проверки сессии, сопоставить владельца задания и текущую сессию через reminderTarget. Не доверять переданным извне данным. Проверить актуальность задания и наличие слов в репозитории. Переход выполнять один раз в RESUMED. При выходе удалить ожидающий запрос. Смена владельца исключает автоматический переход.

## Подключение экранов

В production MainActivity получает ScreenModels через Hilt. LexiHost создаёт
ViewModel для каждой записи back stack. Для WordDetails и LearningResult
SavedStateHandle.toRoute декодирует типизированный маршрут, затем validId
проверяет UUID. Данные загружаются через репозитории текущего владельца.
Завершение урока и удаление карточки обрабатываются в состоянии RESUMED.
Переход к результату исключает завершённое занятие из стека. Упрощённые
маршруты без ScreenModels оставлены для изолированных NavigationTest.

## Проверки

RoutingTest проверяет правила маршрутизации на JVM. NavigationTest проверяет Compose-переходы в изолированном хосте на Android. Для проверки на отдельном тестовом устройстве запускать gradlew.bat :app:connectedDebugAndroidTest --max-workers=2. Дополнительно вручную проверить поворот экрана, повторный запуск приложения после выбора языка, системный Back и смену аккаунта после подключения авторизации.
