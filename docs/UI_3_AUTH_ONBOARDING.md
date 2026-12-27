# Lexi V4 · UI.3

## Источники

Страница [04 — Lexi V4 · Adaptive Learning](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=31-2), Figma MCP. Имена 44 фреймов V4 Polish / сверены с экспортом Lexi — Mobile App 2.0 (2) / V4 Polish. В рабочем дереве design/figma отсутствует. Прочитаны локальные SVG размером 393 × 852 с Inter.

| Группа | Варианты | Compose |
|---|---|---|
| Welcome — Ocean, Ocean Light | 2 | Welcome |
| Sign in, Sign up, Email OTP, Recovery, Recovery OTP, New password | 12 | AuthPanel, EntryField |
| Onboarding 01 Language, 02 Level, 03 Goal, 04 Interests, 05 Daily time | 10 | PersonalizedOnboarding, Options |
| Onboarding 06 | 10 | MascotPicker |
| Onboarding 07 Plan | 10 | Summary |

## Авторизация

Загрузка сессии предшествует выбору корневого графа. Welcome доступен в Root.Auth. Бастау открывает регистрацию, Кіру открывает вход. Подтверждённая сессия направляется в Setup либо Main по данным владельца. Восстановление пароля состоит из запроса, ввода кода и нового пароля. Переход к вводу нового пароля проверяет формат кода. Подлинность проверяет Supabase при сохранении через существующий finishRecovery. Грант восстановления не открывает приложение. Пароли и код не записываются в маршрут или SavedStateHandle. Повторная отправка ручная, есть локальная задержка 60 секунд, серверные ограничения остаются обязательными.

## Персонализация

Сохранены шесть языков, A1–C2 и неизвестный уровень. Семь групп интересов отображают 12 исходных значений. При выборе группы сохраняются все её элементы. Старые частичные выборы сохраняются до редактирования. Сохранённый шаг Style открывается как Character. Подтверждение записывает тему, персонажа и переход к плану одним действием. План использует фактические ответы. Изменений схемы, авторизации на сервере, фоновой работы и синхронизации нет.

## Визуальная сверка

Использованы семь SVG-ресурсов с отдельными контурами для Welcome, шапки Auth и пяти вариантов плана. Общая шапка повторяет Sign in, включая блики снизу. У Welcome блики сверху. В SVG карточки от 46 dp, активные строки Compose имеют минимум 48 dp. Длинные строки переносятся. Сохранены дополнительные действия выхода, пропуска интересов и показа пароля. В отличие от статических примеров не подставляется выбранный ответ до ввода пользователя. На шаге 6 соседи полностью видимы, как в UI.2. Кнопки и поля доступны через прокрутку при нехватке высоты.

## Проверки

Samsung Galaxy A56 SM-A566E. Изолированное приложение с параметрами -PlexiIsolatedTests=true -PlexiAuthFirstTests=ci. Основное приложение не переустанавливалось.

- :app:assembleDebug, :app:assembleDebugAndroidTest, testDebugUnitTest, lintDebug прошли. Для чистых JVM-модулей отдельно выполнены :domain:test :core:model:test :core:common:test :data:network:test. Суммарно 276 тестов, 0 ошибок, 0 падений, 0 пропусков. Lint показал 28 предупреждений и 0 ошибок.
- AndroidJUnitRunner, классы EntryScreensTest, NavigationTest, NetworkRuntimeTest, MascotUiTest и PlanStoreTest. Прошли 21/21. Проверены переходы, возврат, выбор языков, семь шагов, крупный шрифт, выбор персонажей, открытие хранилища после закрытия, смена владельца, защищённые маршруты и восстановление старой опубликованной анкеты.
- Исправлены гонка запуска таймера повторной отправки, конфликт кнопки выхода с номером шага, фон над персонажем. На коротком экране и при увеличенном шрифте возможна прокрутка и перенос заголовка.
- Снимки сделаны через lexiCapture=true только на пустых формах и тестовых состояниях. Архив A56.zip приложен к отчёту вне репозитория. Файлы welcome, signin, signup, otp, recovery, reset, new-password, error, onboarding, LevelLight, Goals, Interests, Time, Companion, PlanDark и шесть night-*.
- Сценарии с синтетической плотностью для 320 и 430 dp не заменяют физические устройства других размеров. TalkBack вручную не проверялся.

## Изменённые файлы

- app/src/androidTest/java/kz/lexi/app/di/NetworkRuntimeTest.kt
- app/src/androidTest/java/kz/lexi/app/navigation/EntryScreensTest.kt
- app/src/androidTest/java/kz/lexi/app/navigation/NavigationTest.kt
- app/src/main/java/kz/lexi/app/navigation/AuthViewModel.kt
- app/src/main/java/kz/lexi/app/navigation/LexiApp.kt
- app/src/main/java/kz/lexi/app/navigation/Screens.kt
- app/src/test/java/kz/lexi/app/navigation/AuthViewModelTest.kt
- core/designsystem/src/main/kotlin/kz/lexi/core/designsystem/AdaptiveLayout.kt
- core/designsystem/src/main/kotlin/kz/lexi/core/designsystem/EntryHeader.kt
- core/designsystem/src/main/kotlin/kz/lexi/core/designsystem/LexiMascot.kt
- core/designsystem/src/main/kotlin/kz/lexi/core/designsystem/MascotArtwork.kt
- core/designsystem/src/main/kotlin/kz/lexi/core/designsystem/MascotPicker.kt
- core/designsystem/src/main/res/raw/entry_auth.svg
- core/designsystem/src/main/res/raw/entry_plan_bloom.svg
- core/designsystem/src/main/res/raw/entry_plan_luna.svg
- core/designsystem/src/main/res/raw/entry_plan_mint.svg
- core/designsystem/src/main/res/raw/entry_plan_ocean.svg
- core/designsystem/src/main/res/raw/entry_plan_sunny.svg
- core/designsystem/src/main/res/raw/entry_welcome.svg
- docs/UI_3_AUTH_ONBOARDING.md
- feature/auth/src/main/kotlin/kz/lexi/feature/auth/AuthContract.kt
- feature/auth/src/main/kotlin/kz/lexi/feature/auth/AuthPanel.kt
- feature/onboarding/src/main/kotlin/kz/lexi/feature/onboarding/OnboardingViewModel.kt
- feature/onboarding/src/main/kotlin/kz/lexi/feature/onboarding/PersonalizedOnboarding.kt
- feature/onboarding/src/test/kotlin/kz/lexi/feature/onboarding/OnboardingTest.kt

Изменение MascotUiTest.kt присутствовало до UI.3 и не входит в этот перечень.

Предлагаемый коммит `feat(entry): align authentication and seven-step onboarding with Lexi V4`.

## Проверка реальной сессии

На A56 пользователь зарегистрировал новый тестовый аккаунт и ввёл код только в Lexi. Наблюдались Поштаны растау и переход к персонализации. После остановки процесса изолированной установки и запуска с LaunchState COLD восстановился шаг 3 / 7. Пользователь подтвердил соответствие итогового плана ответам. Открылась Басты с Mint. Второй холодный запуск восстановил Басты и Mint без входа и анкеты. Данные учётной записи и содержимое писем не включены в отчёт.

После выхода пользователь прошёл восстановление тестового аккаунта. На A56 наблюдались экран кода восстановления и возврат к форме входа. Пользователь подтвердил, что после смены пароля повторный вход сразу открыл Home. Изоляцию двух владельцев проверили на A56 в PlanStoreTest и MascotUiTest с разными UUID и при смене сессии. Отдельного переключения двух реальных облачных аккаунтов не проводили. Режим полёта не включался. Проверки не охватывают всю Android-регрессию или попиксельное сравнение каждого сочетания. Для макетов разной ширины возможны другие переносы и отступы. На снимках night-* тестовая форма запущена отдельно от общего Scaffold, поэтому у системной панели возможна полупрозрачная полоса.

UI.4 не начат. После приёмки UI.3 можно переходить к основным экранам.
