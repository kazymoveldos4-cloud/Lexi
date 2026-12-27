# Lexi V4 · UI.4 · Основные экраны

Исходная ветка feature/repository, HEAD b303e4e. Рабочее дерево было чистым. Файл [Figma, 04 — Lexi V4 · Adaptive Learning](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=31-2) повторно открыт через MCP. Папка design/figma в репозитории отсутствовала. Для локальной сверки использован экспорт Lexi — Mobile App 2.0 (2) / V4 Polish на диске D.

## Соответствие

| Экран | Реализация и источник | Проверяемые особенности |
|---|---|---|
| Home | MainHome, HomeViewModel, PathViewModel | Язык, уровень, фактическая цель и ответы, текущий урок, слово дня без перевода, TTS, повторение. Нажатие слова открывает запись в каталоге. |
| Library | LibraryMain, DictionaryViewModel | Поиск, число сохранённых слов, 6 быстрых ссылок в TopicLibrary. Полный каталог проверен по vocabulary_v1.psv, 108 строк × 6 языков, 12 тем. |
| Learning | StudyMain, PathViewModel | Карточка открывает дорожную карту, продолжение открывает урок, значок открывает Notebook. Все шесть режимов передаются в существующий маршрут Learning. Приоритет восстановления незавершённой сессии сохранён. |
| Statistics | StatsMain, StatisticsViewModel, LocalAwards | Неделя начинается с понедельника в зоне статистики. Дни без XP остаются пустыми. Отображаются освоенные слова, завершённые уроки и сохранённые достижения. Сводка открывает подробную историю. |
| Leaderboard | RankingMain | Внутренний маршрут Statistics, активна вкладка статистики. В data, domain и supabase не найден источник рейтинга. В приложении показана недоступность рейтинга. Пять участников и список проверяются отдельно на данных androidTest. Облачная схема не менялась. |
| Profile | ProfileMain, ProfileViewModel | Имя из профиля, персонаж и шесть действий. Личные данные открывают существующий профиль, параметры обучения открывают редактирование плана. Персонаж и вид открывают общую карусель. Уведомления открывают редактор напоминания. Выход запрашивает подтверждение. |

## Визуальная сверка

Все 60 SVG имеют viewBox 393 × 852, Inter и согласованный фон внутри каждого сочетания темы и персонажа. Сопоставлены 32 контура в 21 новом VectorDrawable. Нижняя навигация использует пять иконок UI.1 и одинаковую ширину вкладок. Основные поля 24 dp, радиусы карточек 18–24 dp. В сетке по две колонки. Высота карточек может расти вместе с текстом. Учитываются системные отступы, настройки анимации Android и состояние выбора пользователя.

По первой серии снимков исправлены вертикальные отступы иконок упражнений и ряд персонажей в карточке достижений. Для статистики высота зависит от XP относительно максимума недели. В Android длинное название упражнения переносится на две строки. В рейтинге вместо вымышленных пользователей показывается пустое состояние. Анализ интерфейса визуальный, сходство до пикселя не измерялось.

## Макеты

Каждой строке соответствует файл V4 Polish / <имя>.svg.

| Имя | Figma |
|---|---|
| Home — Ocean — Dark | [91:2](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=91-2) |
| Home — Ocean — Light | [91:51](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=91-51) |
| Home — Bloom — Dark | [91:100](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=91-100) |
| Home — Bloom — Light | [91:149](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=91-149) |
| Home — Mint — Dark | [91:198](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=91-198) |
| Home — Mint — Light | [91:247](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=91-247) |
| Home — Sunny — Dark | [91:296](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=91-296) |
| Home — Sunny — Light | [91:345](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=91-345) |
| Home — Luna — Dark | [91:394](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=91-394) |
| Home — Luna — Light | [91:443](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=91-443) |
| Library — Ocean — Dark | [96:2](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=96-2) |
| Library — Ocean — Light | [96:72](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=96-72) |
| Library — Bloom — Dark | [96:142](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=96-142) |
| Library — Bloom — Light | [96:212](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=96-212) |
| Library — Mint — Dark | [96:282](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=96-282) |
| Library — Mint — Light | [96:352](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=96-352) |
| Library — Sunny — Dark | [96:422](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=96-422) |
| Library — Sunny — Light | [96:492](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=96-492) |
| Library — Luna — Dark | [96:562](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=96-562) |
| Library — Luna — Light | [96:632](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=96-632) |
| Learning — Ocean — Dark | [100:2](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=100-2) |
| Learning — Ocean — Light | [100:95](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=100-95) |
| Learning — Bloom — Dark | [100:188](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=100-188) |
| Learning — Bloom — Light | [100:281](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=100-281) |
| Learning — Mint — Dark | [100:374](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=100-374) |
| Learning — Mint — Light | [100:467](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=100-467) |
| Learning — Sunny — Dark | [100:560](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=100-560) |
| Learning — Sunny — Light | [100:653](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=100-653) |
| Learning — Luna — Dark | [100:746](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=100-746) |
| Learning — Luna — Light | [100:839](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=100-839) |
| Statistics — Ocean — Dark | [102:2](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=102-2) |
| Statistics — Ocean — Light | [102:169](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=102-169) |
| Statistics — Bloom — Dark | [102:336](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=102-336) |
| Statistics — Bloom — Light | [102:503](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=102-503) |
| Statistics — Mint — Dark | [102:670](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=102-670) |
| Statistics — Mint — Light | [102:837](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=102-837) |
| Statistics — Sunny — Dark | [102:1004](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=102-1004) |
| Statistics — Sunny — Light | [102:1171](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=102-1171) |
| Statistics — Luna — Dark | [102:1338](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=102-1338) |
| Statistics — Luna — Light | [102:1505](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=102-1505) |
| Leaderboard — Ocean — Dark | [104:2](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=104-2) |
| Leaderboard — Ocean — Light | [104:236](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=104-236) |
| Leaderboard — Bloom — Dark | [104:470](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=104-470) |
| Leaderboard — Bloom — Light | [104:704](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=104-704) |
| Leaderboard — Mint — Dark | [104:938](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=104-938) |
| Leaderboard — Mint — Light | [104:1172](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=104-1172) |
| Leaderboard — Sunny — Dark | [104:1406](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=104-1406) |
| Leaderboard — Sunny — Light | [104:1640](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=104-1640) |
| Leaderboard — Luna — Dark | [104:1874](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=104-1874) |
| Leaderboard — Luna — Light | [104:2108](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=104-2108) |
| Profile — Ocean — Dark | [107:2](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=107-2) |
| Profile — Ocean — Light | [107:169](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=107-169) |
| Profile — Bloom — Dark | [107:336](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=107-336) |
| Profile — Bloom — Light | [107:503](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=107-503) |
| Profile — Mint — Dark | [107:670](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=107-670) |
| Profile — Mint — Light | [107:837](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=107-837) |
| Profile — Sunny — Dark | [107:1004](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=107-1004) |
| Profile — Sunny — Light | [107:1171](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=107-1171) |
| Profile — Luna — Dark | [107:1338](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=107-1338) |
| Profile — Luna — Light | [107:1505](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=107-1505) |

## Изменённые файлы

- app/src/main/java/kz/lexi/app/navigation/DashboardScreens.kt
- app/src/main/java/kz/lexi/app/navigation/ExerciseScreen.kt
- app/src/main/java/kz/lexi/app/navigation/LexiApp.kt
- app/src/main/java/kz/lexi/app/navigation/PathScreens.kt
- app/src/main/java/kz/lexi/app/navigation/Routes.kt
- core/designsystem/src/main/kotlin/kz/lexi/core/designsystem/Layout.kt
- feature/profile/src/main/kotlin/kz/lexi/feature/profile/AccountContent.kt
- app/src/androidTest/java/kz/lexi/app/navigation/MainScreensTest.kt
- app/src/main/java/kz/lexi/app/navigation/MainScreens.kt
- app/src/main/java/kz/lexi/app/navigation/MainStatistics.kt
- app/src/main/res/drawable/main_bell.xml
- app/src/main/res/drawable/main_blank.xml
- app/src/main/res/drawable/main_cards.xml
- app/src/main/res/drawable/main_chart.xml
- app/src/main/res/drawable/main_companion.xml
- app/src/main/res/drawable/main_culture.xml
- app/src/main/res/drawable/main_daily.xml
- app/src/main/res/drawable/main_dictation.xml
- app/src/main/res/drawable/main_education.xml
- app/src/main/res/drawable/main_listening.xml
- app/src/main/res/drawable/main_logout.xml
- app/src/main/res/drawable/main_mistakes.xml
- app/src/main/res/drawable/main_person.xml
- app/src/main/res/drawable/main_plan.xml
- app/src/main/res/drawable/main_quiz.xml
- app/src/main/res/drawable/main_ranking.xml
- app/src/main/res/drawable/main_tech.xml
- app/src/main/res/drawable/main_theme.xml
- app/src/main/res/drawable/main_travel.xml
- app/src/main/res/drawable/main_work.xml
- app/src/main/res/drawable/main_writing.xml
- docs/UI_4_MAIN_SCREENS.md

## Итог проверки

- 276 JVM-тестов из XML testDebugUnitTest и test модулей core:common, core:model, domain и data:network. Ошибок, падений и пропусков нет.
- На SM-A566E изолированная debug-установка с -PlexiIsolatedTests=true -PlexiAuthFirstTests=ci. AndroidJUnitRunner выполнил 16 тестов MainScreensTest, NavigationTest, AdaptiveUiTest, PlanStoreTest и AccountUiTest за 48,38 с. Полная инструментальная регрессия всех модулей не запускалась.
- Gradle :app:assembleDebug, :app:assembleDebugAndroidTest, JVM и lintDebug успешны. 26 предупреждений Lint, 0 ошибок. git diff --check пройден.
- В живой тестовой сессии при отключённых Wi-Fi и мобильных данных проверены пять вкладок, переход к рейтингу и возврат, смена Mint/Dark на Luna/Light и холодный запуск. Исходная пара Mint/Dark восстановлена и подтверждена после перезапуска. После последних правок дополнительно проверены холодный запуск и системный Back от рейтинга через статистику до Home.
- Внешнее приложение к отчёту Lexi-UI4-A56.zip содержит 60 снимков Compose из теста matrix на устройстве. Имена, слова и показатели на снимках относятся только к тестовым состояниям. Отдельный ui4-sample-ranking.png иллюстрирует заполненный компонент исключительно с тестовыми участниками. Android не получает рейтинг с сервера. Выбор шести упражнений проверен по переданным типам, ответы и начисление XP в этом прогоне не выполнялись.
- Ширина 320 dp с масштабом 1,5 покрыта для двух сеток, полная матрица размеров и системных режимов для каждого экрана не проверялась. Нет отдельного замера Reduced Motion.

UI.4 готов к приёмке с ограничением по рейтингу. UI.5 не начат.

Предлагаемый коммит `feat(ui): implement Lexi V4 main screens and adaptive tab navigation`.
