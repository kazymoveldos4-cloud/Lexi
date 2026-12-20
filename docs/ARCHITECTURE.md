# Архитектура Lexi

Стрелка означает прямую зависимость Gradle. Domain экспортирует core:model и core:common через api. Другие публичные связи отмечены в таблице. Остальные используют implementation.

| Модуль | Тип | Зависит от | Назначение |
| --- | --- | --- | --- |
| :app | Android Application | :core:common, :core:designsystem, :domain, :data:database, :data:repository, :worker, все :feature:* | Точка сборки приложения, связывание реализаций с контрактами, запуск UI |
| :core:presentation | Android Library | :core:common (api) | UDF, загрузка, строки и lifecycle |
| :feature:onboarding | Android Library | :core:presentation (api), :core:model (api), :core:designsystem | Выбор языка |
| :feature:auth, home, search, dictionary, learning, statistics, profile | Android Library | :core:presentation (api), :domain (api), :core:designsystem | Контракты независимых экранов |
| :core:common | JVM | — | Общие утилиты без Android и прикладных зависимостей |
| :core:model | JVM | — | Чистые Kotlin-модели без аннотаций хранения, транспорта и UI |
| :core:designsystem | Android Library | — | Общие компоненты Compose, цвета и типографика |
| :domain | JVM | :core:model, :core:common | Контракты репозиториев и сценарии использования |
| :data:database | Android Library | :core:model, :core:common | Локальные сущности и хранение |
| :data:network | JVM | :core:common | Сетевые источники и DTO без Android |
| :data:repository | Android Library | :domain, :core:model, :data:database, :data:network | Реализации контрактов и преобразование DTO и сущностей в модели |
| :worker | Android Library | :domain | Фоновые задачи через контракты domain |

## Границы

В Stage 1.1 библиотеки задают границы сборки. Реализации появятся в следующих этапах. Текущий LexiWelcomeScreen остаётся в app. Для будущих экранов используем MVVM. Compose отображает состояние и передаёт события во ViewModel. ViewModel обращается к domain. Строки интерфейса пишем на казахском и выносим в ресурсы.

Только app выбирает реализации. Worker не импортирует data. Database и network не зависят друг от друга. Типы источников остаются внутри слоя данных. Новое ребро согласуем с архитектором и обновляем таблицу. Если из целевого модуля есть путь обратно к исходному, связь запрещена.

## Сборка

Gradle Wrapper 9.6.0, JDK 25, байткод JVM 11. SDK 37, минимум Android 26. Версии SDK, библиотек и проектных плагинов задаются в gradle/libs.versions.toml. Android-модули используют встроенный Kotlin AGP 9, JVM-модули используют kotlin-jvm. Плагин Compose подключён в app, core/designsystem, core/presentation и восьми feature.

## Stage 1.2

Общие модели находятся в :core:model, результаты, ошибки и источники времени и UUID — в :core:common. Оба модуля остаются независимыми JVM-библиотеками. [Контракты данных](DATA_CONTRACTS.md) описывают поля, владение, источники истины и правила будущих адаптеров.

## Stage 1.3

[Контракты domain](DOMAIN_CONTRACTS.md) задают границы репозиториев, сценарии и расчёт повторений. Публичные типы AppResult, модели и Flow доступны через api. Реализации хранения и сети остаются в data. Worker вызывает сценарии domain.

## Stage 1.4

В app настроены часы, UUID и диспетчеры. [Внедрение зависимостей](DEPENDENCY_INJECTION.md) описывает граф и порядок подключения будущих реализаций.

## Stage 1.5

[Архитектура представления](PRESENTATION_ARCHITECTURE.md) определяет границы восьми feature, MVVM, UDF и правила подписок. App владеет навигацией. Между feature нет прямых зависимостей.

## Stage 1.6

В app размещены [типизированные графы навигации](NAVIGATION_ARCHITECTURE.md). StartupViewModel проверяет локальное завершение выбора языка и наблюдает опциональный источник сессии. Без подтверждения сессии защищённые маршруты недоступны.

## Stage 2.6

См. [граф Hilt, изоляцию данных и правила версий](LOCAL_DATA_SOURCES.md).

## Stage 2.7

[Итог проверки Room, ограничения и условия интеграции](DATABASE_FINAL_REPORT.md).
