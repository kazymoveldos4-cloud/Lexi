# Владельцы модулей Lexi

Модули и прямые проектные зависимости актуализированы для Stage 2.2. Последние две колонки задают приёмку будущих PR. Прочерк означает отсутствие проектных зависимостей. A — Eldos, U — UI/UX, D — Database, N — Network. F означает :core:presentation и :core:designsystem. Имена без начального двоеточия читаются от корня Gradle.

|Модуль|Владелец|Зависимости|Назначение и граница API|Можно менять|Приёмка|Тесты|
|---|---|---|---|---|---|---|
|:app|A|core:common, core:designsystem, domain, data:database, data:repository, worker, все 8 feature|Запуск, внутренние Routes и SessionSource|DI, NavHost, DataStore|Выход очищает стек|Back, restart, смена аккаунта|
|:core:common|A|—|AppResult, AppError, ClockProvider, IdGenerator|Ошибки и провайдеры|Чистый JVM|Отмена, границы ошибок|
|:core:model|A|—|Word, User, RecordMeta и модели обучения|Инварианты|Без Entity и DTO|UUID, даты, диапазоны|
|:core:designsystem|U|—|Общие Compose-компоненты в плане|Тема, типографика, элементы|Без логики feature|Preview, контраст, масштаб|
|:core:presentation|A|core:common|UiState, UiAction, LoadState, collectUiState|Общие UI-контракты|Отмена устаревшего запроса|Гонки, ошибки|
|:domain|A|core:common, core:model|8 интерфейсов, 19 сценариев, SpacedRepetition|Правила и контракты|Детерминированный расчёт|Время, повторы, XP|
|:data:database|D|core:model, core:common|Entity, DAO и транзакции|Схема, индексы, миграции|Атомарная запись|Room, rollback, два владельца|
|:data:network|N|core:common|Будущие HTTP-клиенты и DTO|Транспорт и Auth|Нет утечек токенов|Timeout, 429, отмена|
|:data:repository|N|domain, core:model, data:database, data:network|Реализации domain в плане|Мапперы и синхронизация|Room остаётся источником чтения|Offline, конфликт, повтор|
|:worker|D|domain|Будущие фоновые задачи|Расписание и уведомления|Проверка владельца|Отмена, смена зоны|
|:feature:onboarding|U / A|F, core:model|Выбор языка, OnboardingUiState и действия|U экран и Route, A ViewModel|Выбор восстановлен|Поворот и Continue|
|:feature:auth|U / A|F, domain|Вход и регистрация, AuthUiState и действия|U экран и Route, A ViewModel|Пароль не сохраняется|Ошибки входа|
|:feature:home|U / A|F, domain|Сводка, HomeUiState и действия|U экран и Route, A ViewModel|Цель видна offline|Пустой день|
|:feature:search|U / A|F, domain|Поиск, SearchUiState и действия|U экран и Route, A ViewModel|Последний запрос побеждает|Отмена и retry|
|:feature:dictionary|U / A|F, domain|Список слов, DictionaryUiState и действия|U экран и Route, A ViewModel|Сохраняется фильтр|Удаление|
|:feature:learning|U / A|F, domain|Повторение, LearningUiState и действия|U экран и Route, A ViewModel|Один ответ на событие|Двойное нажатие|
|:feature:statistics|U / A|F, domain|Статистика, StatisticsUiState и действия|U экран и Route, A ViewModel|Диапазон включительный|Граница дня|
|:feature:profile|U / A|F, domain|Профиль и настройки, ProfileUiState и действия|U экран и Route, A ViewModel|Выход очищает данные UI|Напоминание и выход|

## Общие файлы

До правки settings.gradle.kts, корневого или модульного build.gradle.kts, gradle/libs.versions.toml, AndroidManifest.xml, Hilt composition root, Navigation, Core Models или Repository Interfaces согласовать с Eldos и затронутыми владельцами один PR и одного редактора на файл. В задаче закрепить поля, обратную совместимость и порядок обновления потребителей. Дождаться интеграции перед следующей пересекающейся правкой. Контракты UI согласуют U и A. Из feature запрещены связи в data и соседние feature. Проверять обратный путь при добавлении каждого ребра.

## Stage 2.6

См. [граф Hilt, изоляцию данных и правила версий](LOCAL_DATA_SOURCES.md).
