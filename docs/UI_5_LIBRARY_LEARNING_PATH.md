# Lexi V4 · UI.5

Ветка feature/repository. Основа d7793c0. 18 модулей. Без изменений Room v2, Supabase, RLS, Exercise Engine, WorkManager и синхронизации.

## Сопоставление с Figma

[04 — Lexi V4 · Adaptive Learning](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=31-2). Повторная проверка имён через MCP и геометрии локального экспорта Lexi — Mobile App 2.0 (2) из Downloads. В рабочей копии design/figma отсутствовала. Исходный размер 393 × 852. Матрица из 60 кадров приведена ниже.

| Группа | Compose | Содержимое |
|---|---|---|
| Saved Words | DictionaryContent | Список Room, счётчик, фильтры, поиск, открытие по UUID. Изменение и удаление в карточке |
| Topic Dictionary | TopicContent | 12 тем, 648 записей по шести языкам, выбор уровня, фильтр, добавление по одной или набором |
| Search Results | SearchContent | Dictionary и MyMemory, отмена предыдущего запроса, ошибки и повтор |
| Word Detail | LookupContent, DetailsScreen, WordCard | Выбранный результат, доступные поля API, сохранение и проверка списка Room |
| Learning Path | PathContent | Число пройденных уроков и статусы из действующего LearningPlan |
| Lesson Preview | LessonPreview | Персонаж, новые слова, оценка времени, выбор режима, передача в действующий движок |

Сохранены поля 24 dp, высота поиска 52 dp, карточки со скруглением 18 dp, активный цвет персонажа. Реальные списки и длина переводов меняют вертикальную компоновку. Для доступа к ручному добавлению, фильтрам и режимам оставлены дополнительные действия. После первого сравнения фильтры темы свернуты под «Сүзгі». Нет подтверждения попиксельного совпадения, полной проверки шрифтов, System и всех ширин. В каталоге нет достоверных частей речи и примеров. Поля API, для которых нет колонок Room, не сохраняются отдельно.

## Проверки

- Gradle с -PlexiIsolatedTests=true -PlexiAuthFirstTests=ci, offline. assembleDebug и assembleDebugAndroidTest приложения, lintDebug успешны. 276 JVM из XML, без ошибок и пропусков.
- A56, изолированный пакет kz.lexi.app.authfirst.ci.instrumentation. Выборочный AndroidJUnitRunner, 9/9 в LibraryPathTest, VocabularyUiTest, NavigationTest, OfflineVoiceTest. Включая открытие второго слова каждой из 12 английских тем. Сначала тест выбирал и поле, и строку river. Уточнён селектор. Для отчёта голоса использовано внутреннее хранилище вместо недоступного внешнего.
- Локальный синтез TTS подтверждён для en. es, de, fr, tr, ko unavailable. Слуховая оценка не проводилась.
- Обзор sheet.png и 60 PNG в UI5.zip поставляются отдельно от Git в каталоге outputs/UI5. Это тестовые состояния Compose на A56, данные для снимков не записываются в пользовательские таблицы. Для повторения включить аргумент lexiCapture=true в LibraryPathTest.matrix. Строки обзора идут парами Light/Dark для Ocean, Bloom, Mint, Sunny, Luna. Столбцы в порядке таблицы.

- Длительность оценочная, округление вверх по 1,5 минуты на доступное слово. Прогресс берётся из модели без замены алгоритма.
- В Bloom (English A1) поиск sunflower дал күнбағыс, транскрипцию, noun и определение. Запущено произношение, источник аудио во время нажатия не трассировался. После сохранения сработало достижение первого слова. Back восстановил поиск. Повторное открытие показало сохранённое состояние без кнопки записи. Дублировавшееся при первом сохранении сообщение устранено.
- ADB wifi_on и mobile_data = 0. Холодный запуск, «Офлайн режим», ровно одно слово, открылись перевод, транскрипция и определение sunflower. Дублирование проверено через недоступность повторного сохранения и счётчик UI, без параллельных запросов к API.
- В «Оқу жолы» 0/36, активен Білім A1, последующие уроки заблокированы. Урок book, school, pencil открыл school, 1/10. По существующему правилу 15 минут задают 10 вопросов с циклическим повторением. Ответы не отправлялись. После холодного запуска сохранились четыре слова и 0/36. Счётчик новых слов в превью согласован с Home, учитывает только ещё не добавленные записи.
- Снимки сделаны перед правками двойного уведомления и подсчёта уже добавленных слов. На снимках нет состояния после сохранения и добавленных записей урока.
- После финальной сборки подтверждены 0 новых слов и восстановление school 1/10. Проверка по UI, идентификатор сессии напрямую не сравнивался. Git diff --check выполнен. Готово к рассмотрению перед UI.6, этап не начат.

## Изменённые файлы

- app/src/androidTest/java/kz/lexi/app/navigation/LibraryPathTest.kt
- app/src/androidTest/java/kz/lexi/app/navigation/VocabularyUiTest.kt
- app/src/main/java/kz/lexi/app/navigation/LexiApp.kt
- app/src/main/java/kz/lexi/app/navigation/LibraryComponents.kt
- app/src/main/java/kz/lexi/app/navigation/PathScreens.kt
- app/src/main/java/kz/lexi/app/navigation/WordScreens.kt
- app/src/main/java/kz/lexi/app/navigation/WordViewModels.kt
- app/src/main/res/drawable/library_bookmark.xml
- app/src/main/res/drawable/library_lookup.xml
- app/src/main/res/drawable/library_sound.xml
- data/repository/src/main/kotlin/kz/lexi/data/repository/DictionaryRemoteSource.kt
- docs/UI_5_LIBRARY_LEARNING_PATH.md
- domain/src/main/kotlin/kz/lexi/domain/repository/Repositories.kt

## Макеты

- V4 Polish / Learning Path — Bloom — Dark
- V4 Polish / Learning Path — Bloom — Light
- V4 Polish / Learning Path — Luna — Dark
- V4 Polish / Learning Path — Luna — Light
- V4 Polish / Learning Path — Mint — Dark
- V4 Polish / Learning Path — Mint — Light
- V4 Polish / Learning Path — Ocean — Dark
- V4 Polish / Learning Path — Ocean — Light
- V4 Polish / Learning Path — Sunny — Dark
- V4 Polish / Learning Path — Sunny — Light
- V4 Polish / Lesson Preview — Bloom — Dark
- V4 Polish / Lesson Preview — Bloom — Light
- V4 Polish / Lesson Preview — Luna — Dark
- V4 Polish / Lesson Preview — Luna — Light
- V4 Polish / Lesson Preview — Mint — Dark
- V4 Polish / Lesson Preview — Mint — Light
- V4 Polish / Lesson Preview — Ocean — Dark
- V4 Polish / Lesson Preview — Ocean — Light
- V4 Polish / Lesson Preview — Sunny — Dark
- V4 Polish / Lesson Preview — Sunny — Light
- V4 Polish / Saved Words — Bloom — Dark
- V4 Polish / Saved Words — Bloom — Light
- V4 Polish / Saved Words — Luna — Dark
- V4 Polish / Saved Words — Luna — Light
- V4 Polish / Saved Words — Mint — Dark
- V4 Polish / Saved Words — Mint — Light
- V4 Polish / Saved Words — Ocean — Dark
- V4 Polish / Saved Words — Ocean — Light
- V4 Polish / Saved Words — Sunny — Dark
- V4 Polish / Saved Words — Sunny — Light
- V4 Polish / Search Results — Bloom — Dark
- V4 Polish / Search Results — Bloom — Light
- V4 Polish / Search Results — Luna — Dark
- V4 Polish / Search Results — Luna — Light
- V4 Polish / Search Results — Mint — Dark
- V4 Polish / Search Results — Mint — Light
- V4 Polish / Search Results — Ocean — Dark
- V4 Polish / Search Results — Ocean — Light
- V4 Polish / Search Results — Sunny — Dark
- V4 Polish / Search Results — Sunny — Light
- V4 Polish / Topic Dictionary — Bloom — Dark
- V4 Polish / Topic Dictionary — Bloom — Light
- V4 Polish / Topic Dictionary — Luna — Dark
- V4 Polish / Topic Dictionary — Luna — Light
- V4 Polish / Topic Dictionary — Mint — Dark
- V4 Polish / Topic Dictionary — Mint — Light
- V4 Polish / Topic Dictionary — Ocean — Dark
- V4 Polish / Topic Dictionary — Ocean — Light
- V4 Polish / Topic Dictionary — Sunny — Dark
- V4 Polish / Topic Dictionary — Sunny — Light
- V4 Polish / Word Detail — Bloom — Dark
- V4 Polish / Word Detail — Bloom — Light
- V4 Polish / Word Detail — Luna — Dark
- V4 Polish / Word Detail — Luna — Light
- V4 Polish / Word Detail — Mint — Dark
- V4 Polish / Word Detail — Mint — Light
- V4 Polish / Word Detail — Ocean — Dark
- V4 Polish / Word Detail — Ocean — Light
- V4 Polish / Word Detail — Sunny — Dark
- V4 Polish / Word Detail — Sunny — Light

Предлагаемый commit — feat(library): align vocabulary and personalized learning path with Lexi V4
