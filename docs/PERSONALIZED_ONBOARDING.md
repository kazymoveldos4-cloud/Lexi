# Lexi V4 · Персональное знакомство с приложением

Исходная ветка feature/repository, чистый b5ac9bd после 7d6bebe. Проверены существующие документы Adaptive UI и Mascot Animation Engine, навигация, SessionManager, настройки и локальная инициализация пользователя. В [Figma, страница 04](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=31-92) встречаются семь и восемь шагов. Использованы восемь шагов из задания с отдельными экранами персонажа и оформления.

## Сценарий

| Шаг | Выбор и проверка |
| --- | --- |
| 1. Қай тілді үйренгің келеді? | Один из шести Language.studyLanguages, название на родном и казахском языках. Казахский остаётся языком интерфейса и перевода. |
| 2. Тілді қаншалықты білесің? | Самооценка A1–C2 с пояснениями. Білмеймін сохраняется как Unknown. Никакой оценки тестом нет. |
| 3. Тілді не үшін үйренгің келеді? | Непустое множество из семи LearningGoal. |
| 4. Сені не қызықтырады? | Любое подмножество 12 LearningInterest. Пропуск очищает выбор. |
| 5. Күніне қанша уақыт бөле аласың? | DailyStudyDuration, 5, 10, 15, 20 или 30 минут. Цель по ответам и напоминания не меняются. |
| 6. Серігіңді таңда | Существующий MascotPicker в режиме characterOnly. После остановки карусели выбор сохраняется в черновик. |
| 7. Өзіңе ыңғайлы стильді таңда | Предпросмотр System, Light, Dark с выбранным акцентом. Можно оставить текущий вариант. |
| 8. Жеке оқу жоспарың дайын! | Сводка и подтверждение. Unknown и A1 получают совет начать с базовых слов. Для остальных короткие занятия предполагают повторение, длинные — поиск и повторение. Тема примера берётся из интересов или целей в стабильном порядке. |

## Архитектура и хранение

В feature/onboarding сохранён поток MVVM и UDF. OnboardingViewModel последовательно обрабатывает OnboardingUiAction, публикует неизменяемый OnboardingUiState и отправляет разовые OnboardingEffect для выхода или завершения. Для прогресса используется OnboardingStep. Общие компоненты V4 обеспечивают анимации, семантику и поддержку системной длительности движения. При крупном шрифте сетка становится одноколоночной. Повторное подтверждение после успеха игнорируется.

В app реализация OnboardingRepository использует существующий Preferences DataStore lexi_startup. OnboardingDraft кодирует версию, шаг и LearningPreferences. Записываются только поддерживаемый языковой код, имена вариантов, множества, длительность и MascotChoice. Никаких полей формы авторизации. Состояние шага обновляется после записи. При ошибке доступен повтор. После перезапуска приложение читает черновик до построения графа. Для экрана без хранилища в тестах используется SavedStateHandle.

- Welcome → Onboarding → Auth → Main. С Welcome доступен прямой вход для существующего пользователя. До авторизации plan_guest_v1 не принадлежит учётной записи. plan_waiting_for_auth означает готовность к переносу, а не завершение.
- Только после подтверждения сессии вызывается attachPlan. Один edit записывает learning_v1_<UUID>, study_<UUID> и companion_v4_<UUID>, удаляет временные ключи и устанавливает признак известной установки. Он нужен для маршрутизации после выхода, не является профилем. Существующий план, язык и оформление защищены от автоматической перезаписи. Если уже есть персональные настройки без плана, импортированные ответы можно проверить в редакторе перед явным сохранением.
- Профиль → Оқу жоспарым открывает типизированный EditPlan. Незавершённые правки хранятся в learning_edit_v1_<UUID>. Проверяются владелец и эпоха. При новом редактировании сохранённый план дополняется текущими языком и оформлением из настроек. Старая общая настройка языка при необходимости переносится однократно.
- Внешняя авторизация требует сети. Формирование плана, редактирование и хранение ответов локальные. Схема Room, Supabase, репозитории слов, XP и интервалы не изменены. Тестовый пакет с параметрами -PlexiIsolatedTests=true -PlexiPlanTests=true отделён от пакета Stage 2.

## Контракт для будущих этапов

Learning Plan сможет использовать только подтверждённые предпочтения. Перед чтением следует учитывать последние значения study и companion. Неопределённый уровень нужно сохранять как Unknown. План уроков, словари по темам и Placement Test не реализованы.

Для Stage 8 предлагается передавать owner UUID, schemaVersion, languageCode, selfAssessment, goals, interests, minutesPerDay, mascot, theme, clientMutationId и baseRevision. Не передавать гостевой и редакторский черновики. WorkManager должен повторно проверять сессию и владельца, применять идемпотентный upsert с проверкой ревизии и RLS по подтверждённому UUID. При конфликте не заменять локальное состояние молча. Метаданные ревизий, очередь и межустройственная синхронизация пока не реализованы.

## Снимки с физического Samsung A56

Контролируемый сценарий EntryScreensTest, во время снимков нет авторизованного пользователя. Тёмная сводка показывает пример детерминированной рекомендации для неопределённого уровня.

| Язык | Самооценка | План |
| --- | --- | --- |
| ![Жарық](images/onboarding/onboarding.png) | ![Жарық](images/onboarding/LevelLight.png) | ![Қараңғы](images/onboarding/PlanDark.png) |

## Изменённые файлы

- `app/build.gradle.kts`
- `app/src/androidTest/java/kz/lexi/app/di/NetworkRuntimeTest.kt`
- `app/src/androidTest/java/kz/lexi/app/navigation/EntryScreensTest.kt`
- `app/src/androidTest/java/kz/lexi/app/navigation/NavigationTest.kt`
- `app/src/main/java/kz/lexi/app/navigation/DashboardScreens.kt`
- `app/src/main/java/kz/lexi/app/navigation/LexiApp.kt`
- `app/src/main/java/kz/lexi/app/navigation/Routes.kt`
- `app/src/main/java/kz/lexi/app/navigation/Screens.kt`
- `app/src/main/java/kz/lexi/app/navigation/StartupViewModel.kt`
- `core/designsystem/src/main/kotlin/kz/lexi/core/designsystem/MascotPicker.kt`
- `docs/ADAPTIVE_UI_V4.md`
- `feature/onboarding/build.gradle.kts`
- `feature/onboarding/src/main/kotlin/kz/lexi/feature/onboarding/IntroScreens.kt`
- `feature/onboarding/src/main/kotlin/kz/lexi/feature/onboarding/OnboardingViewModel.kt`
- `feature/onboarding/src/test/kotlin/kz/lexi/feature/onboarding/OnboardingTest.kt`
- `feature/profile/src/main/kotlin/kz/lexi/feature/profile/AccountContent.kt`
- `feature/profile/src/main/res/values/strings_account_content.xml`
- `app/src/androidTest/java/kz/lexi/app/navigation/PlanStoreTest.kt`
- `app/src/main/java/kz/lexi/app/navigation/PlanStore.kt`
- `docs/PERSONALIZED_ONBOARDING.md`
- `docs/images/onboarding/LevelLight.png`
- `docs/images/onboarding/PlanDark.png`
- `docs/images/onboarding/onboarding.png`
- `feature/onboarding/src/main/kotlin/kz/lexi/feature/onboarding/PersonalizedOnboarding.kt`
- `feature/onboarding/src/main/res/values/plan.xml`

## Проверки и ограничения

- Gradle build, lintDebug, :app:assembleDebug, testDebugUnitTest --rerun и test --rerun прошли за 3 мин 56 с. XML debug и JVM без повторного учёта release — 259 тестов. LintDebug — 32 предупреждения, ошибок нет.
- Samsung Galaxy A56 SM-A566E, Android 17. По XML 46 тестов приложения и 39 базы. Всего 344 успешных, 0 ошибок, 0 неудачных, 0 пропусков. Повтор для скриншотов не учитывается. Git diff --check прошёл.
- Пройдены восемь шагов и переход в Auth, возврат, множественный выбор, пропуск интересов, 320 dp с текстом 150%, восстановление при пересоздании Activity. Проверены отклонение некорректного черновика, восстановление через повторное чтение хранилища, повторное присоединение, смена владельца, сохранение существующих настроек и правки. Режим уменьшения движения проверялся тестом общего движка. Системные флаги телефона не менялись.
- Stage 2. После восстановления сети пользователь подтвердил выход и повторный вход в тестовый аккаунт. На Home наблюдались Sunny и одно слово. Старая установка не удалялась.
- Stage 3. На телефоне пользователь прошёл сценарий с Mint и тёмным оформлением и вошёл в существующий тестовый аккаунт. До входа в отдельном пакете наблюдался гостевой черновик. После входа обнаружен один персональный план, сохранены язык и Mint/Dark, временные ключи отсутствуют. После принудительной остановки и холодного старта снова открылась Басты с Mint, сохранился один план без дублирования.
- Отдельного уничтожения процесса посередине каждого шага, ручного прогона с TalkBack и прохождения всех шагов при физически отключённой сети не было. Работа без сети проверялась на локальном хранилище. Второй аккаунт и изменение плана проверены изолированными тестами, без второго облачного входа. Для продолжения проверки на телефоне оставлена активная тестовая сессия в отдельном пакете.
