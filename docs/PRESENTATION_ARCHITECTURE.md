# Lexi · Архитектура представления 1.5

## Границы

App собирает зависимости и владеет NavHost. Текущий LexiWelcomeScreen остаётся стартовым экраном. Все восемь feature — независимые Android-библиотеки с Compose. Каждая использует core:presentation и core:designsystem. Onboarding подключает core:model, остальные — domain с публичными core:model и core:common. Запрещены зависимости между feature и прямой доступ из feature к data, worker и app. Android-ресурсы живут в presentation или соответствующей feature. JVM-модули остаются без Android.

## MVVM и однонаправленный поток

Экран получает снимок UiState и отправляет UiAction. ViewModel проверяет действие, вызывает сценарий и публикует новый снимок. Route отвечает за подписку, передачу событий и навигационные callbacks. Экран не получает репозиторий или NavController. Упрощённый пример подключения OnboardingViewModel. Текущий OnboardingRoute находится в app

~~~kotlin
@Composable
fun OnboardingRoute(vm: OnboardingViewModel, onFinished: (Language) -> Unit) {
    val state by vm.state.collectUiState()
    val language = state.selectedLanguage
    LaunchedEffect(state.completed, language) {
        if (state.completed && language != null) onFinished(language)
    }
    // Выбор языка отправляет vm.onAction(OnboardingUiAction.Select(code))
    // Кнопка продолжения отправляет vm.onAction(OnboardingUiAction.Continue)
}
~~~

collectUiState вызывает collectAsStateWithLifecycle. Подписка активна начиная со STARTED. Для экрана без обёртки используйте collectAsStateWithLifecycle напрямую. Не подписываться из тела Composable через launch. Preview получает снимок и callbacks, без Hilt.

В feature/onboarding находится рабочий пример. ViewModel создаётся штатной фабрикой с SavedStateHandle. Внутри viewModelScope приватный MutableStateFlow изменяется через update с чистой функцией, наружу отдаётся asStateFlow. Не записывать в update побочные эффекты, лямбда может выполниться повторно. Не менять списки и карты после публикации, при получении изменяемой коллекции делать toList или toMap. Не объявлять объект @Immutable без гарантии глубокой неизменяемости.

Выбор принимает ISO-коды из Language.studyLanguages. Пустой, неизвестный код и kk отклоняются. Continue без выбора оставляет экран открытым. После завершения новые действия игнорируются. Сохраняются только код и флаг завершения. SavedStateHandle поддерживает восстановление сохранённого состояния экрана. С Stage 1.6 код выбранного языка сохраняется в DataStore приложения.

## Доставка событий и навигация

UiEffect — маркер для необязательных эффектов, например вибрации. Для них допустим SharedFlow с replay = 0 и сбором внутри repeatOnLifecycle(STARTED). При отсутствии подписчика эффект теряется, при пересоздании ранее показанный эффект не повторяется. Для сообщения, которое нужно подтвердить, хранить id и содержимое в UiState до действия подтверждения. Завершение onboarding, активный аккаунт и неподтверждённый ответ — состояние.

В app подключён [Navigation Compose](NAVIGATION_ARCHITECTURE.md). Передавать между маршрутами только идентификаторы и коды языков. После сохранения onboarding app меняет корневой граф и исключает возврат на Welcome. Не передавать пароль, токены и объекты пользователя в аргументах. При выходе очищать защищённый back stack и связанные ViewModel.

## Контракты и будущие ViewModel

В таблице имена классов сценариев указаны без суффикса UseCase. В feature реализована OnboardingViewModel. В app запуском управляет StartupViewModel. Остальные контракты задают форму данных и действий до подключения настоящих репозиториев.

| Модуль | Состояние и действия | Подключение |
| --- | --- | --- |
| onboarding | Выбор, ошибка, завершение. Select, Continue | SavedStateHandle, без репозитория |
| auth | Email, загрузка, ValidationError и AppError включая AuthenticationError. EmailChanged, SignIn, SignUp | SignIn, SignUp, ObserveCurrentUser |
| home | Профиль, дневная статистика, цель, количество слов, SyncState. Refresh, StartReview, Sync | ObserveDailyStats, ObserveSettings, GetDueWords, SyncData. Нужны сценарии профиля и наблюдения синхронизации |
| search | Запрос, язык, результаты DictionaryEntry и ошибка сохранения. QueryChanged, SelectLanguage, Retry, SaveWord | SearchDictionary, SaveWord. Перед сохранением проверить перевод и создать Word |
| dictionary | Слова, фильтр, строка поиска, прогресс по UUID слова. Filter, Search, DeleteWord | ObserveWords, DeleteWord. Для прогресса нужен групповой запрос |
| learning | Сессия, слово, прогресс, начисленные XP и PendingAnswer. Start, Rate, RetryPending, Finish | GetDueWords, StartLearningSession, SubmitReview, FinishLearningSession. Чтение прогресса согласовать с domain |
| statistics | XP, серия, дневные данные и включительный период. SelectRange, Refresh | ObserveDailyStats, ObserveTotalXp, ObserveStreak. Запрос периода требует отдельного сценария |
| profile | Профиль, настройки, вычисляемые цель и напоминание. UpdateGoal, UpdateReminder, ChangeTranslation, SignOut | ObserveSettings, UpdateDailyGoal, UpdateReminder, SignOut. Согласовать чтение профиля и смену языка перевода |

Для Rate создать один eventId через SubmitReviewUseCase.newEventId и сохранить PendingAnswer до вызова. На RetryPending использовать тот же снимок и ключ. Защищать от повторного нажатия. Не начислять XP локально повторно. До подключения хранилища восстановление ответа после завершения процесса не реализовано.

## Обновления, ошибки и память

LoadState добавлять только для независимо загружаемых частей. Idle означает отсутствие запроса. Loading и Error могут хранить previous. Success содержит данные. Empty соответствует отсутствию результата. null для статистики означает, что значение ещё неизвестно.

Для поиска создать один LatestRequest в viewModelScope. Ключ включает userId, нормализованный запрос и оба языка. Передать isEmpty = { it.isEmpty() } для списка. Вызывать request при изменении ключа, clear для пустого запроса или выхода. Повтор активного или успешного ключа игнорируется. refresh = true перезапускает загрузку с сохранением данных того же ключа. Другой ключ сбрасывает предыдущую выдачу. Отмена Job и проверка поколения блокируют устаревший ответ. Для задержки ввода применять delay внутри отменяемой загрузки. Ожидаемые ошибки возвращать как AppResult.Failure. Отмену не перехватывать.

NoResult переводится в Empty. HTTP 404 остаётся технической ошибкой, если адаптер не подтвердил отсутствие результата. В UI применять stringResource(error.messageRes()). Казахские строки в values/strings.xml используются по умолчанию. Для других локалей добавлять переводы с теми же ключами. Не показывать исключения, содержимое HTTP-ответов или значения полей ошибок.

Для аккаунта использовать поток UUID? и accountData с flatMapLatest. При смене владельца предыдущая подписка отменяется, сначала публикуется null. Сбрасывать отдельные кэши и активные запросы. Для stateIn применять viewModelScope и WhileSubscribed с ограниченным временем ожидания и replayExpirationMillis = 0 для приватных данных. При смене аккаунта уничтожать прежний граф экранов. Не держать Activity, View, Context или NavController в ViewModel. GlobalScope запрещён.

Пароль хранить в локальном состоянии формы без rememberSaveable. Передавать временный CharArray один раз, не помещать действия в replay, логи или аналитику. В finally вызывать fill с нулевым символом и очищать форму при выходе. Действующий сценарий принимает String, поэтому создавать строку только на границе вызова. JVM не гарантирует стирание этой строки.

## Интеграция

UI/UX создаёт Route и Screen без собственного состояния для каждой feature, добавляет тесты переходов, Preview и проверки доступности. Подключать @HiltViewModel только после регистрации реальных зависимостей. Изменения публичных типов и зависимостей согласовать с архитектором до изменения потребителей. Инструментальная проверка lifecycle, памяти и восстановление после уничтожения процесса остаются отдельными задачами. LeakCanary 2.14 подключён только в debug.
