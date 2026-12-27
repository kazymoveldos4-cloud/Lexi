# UI.6 · Learning Exercises

Ветка feature/repository. В проекте сохранены 18 модулей. Room v2, миграции, Supabase, WorkManager и синхронизация не изменялись.

## Макеты и экраны

[Figma · 04 — Lexi V4 · Adaptive Learning](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=31-2). MCP вернул 150 имён и идентификаторов. Получены контексты и рендеры 15 состояний Ocean Light. Для всей матрицы повторно разобраны SVG 393 × 852 из локального экспорта в Downloads. Реестр ниже.

| Состояние | Реализация |
|---|---|
| Карточкалар | LexiFlipCard, локальное произношение, 4 оценки и интервалы SpacedRepetition.nextInterval |
| Жазу | Ввод на изучаемом языке, перевод, проверка через AnswerValidator |
| Тыңдау | Локальное воспроизведение, медленный повтор, выбор, проверка |
| Диктант | Воспроизведение и ввод, проверка написания. При отсутствии голоса сохранён текстовый режим с явным сообщением |
| Тест | Выбор можно изменить до проверки. После неё правильный ответ зелёный, ошибочно выбранный красный |
| Бос орынды толтыру | Новые вопросы хранят предложение и перемешанные варианты в mask и choices. Старые задания с пропущенной буквой по-прежнему принимают текст |
| Сабақ аяқталды | Число правильных первых попыток / число вопросов, целый процент, XP из ExerciseSnapshot. Просмотр не записывает результат |

### Отличия и ограничения

Сетка в Compose использует поля 24 dp, полосу 8 dp, карточку от 308 dp, ответы от 52 dp, радиус 16 dp, кнопку звука 80 dp. Высота растёт при переносах. Персонаж из действующего движка, анимация реакции кратковременна. Конфетти однократное, при отключённых анимациях статическое. Снимок может показывать уже нейтральное состояние.

Сохранены замедленное произношение, повтор за 0 XP, дополнительные действия в меню итогов. Пустая проверка даёт подсказку. Фиксированные +10 XP из макетов обратной связи не выводятся. Транскрипция в вопросах отсутствует в сохранённой модели. Примеры с контекстом есть для отдельных английских слов. Для остальных используется языковой шаблон с переводом текущего слова. Произвольные слова не имеют гарантированного контекстного примера. Варианты берутся из каталога. Отдельной системы подсказок движок не содержит.

В первом сравнении кнопка проверки была серой, а ссылки под результатом частично уходили за край. Цвет исправлен, длительность, список ошибок и переход домой доступны через меню. Пиксельное совпадение, все ширины, System, увеличенный шрифт, TalkBack и Reduced Motion отдельно не сертифицировались.

## Проверка

- Изолированная установка Samsung A56. Wi-Fi и мобильные данные отключены. Gradle offline, lexiIsolatedTests=true, lexiAuthFirstTests=ci.
- JVM 277/277, включая NFC, турецкий регистр, корейский ввод, интервалы 10 минут, 1, 3, 7 дней и удвоение предыдущих 7 дней для успешных оценок. Потолок 365 дней сохранён.
- Room 43/43. В том числе миграция, конкурентные операции, откат, разделение пользователей и повторное открытие. В новом тесте на каждый режим создаётся отдельная база в памяти. Обработчик записи тестового review выдаёт 10 XP. Две отправки и два завершения дают один вызов записи, одну попытку, одно завершение и 10 XP при обоих чтениях. Это проверка транзакций с тестовым обработчиком, а не шесть полных занятий на пользовательском аккаунте.
- App 18/18 в двух выборочных прогонах. ExerciseUiTest, ExerciseMatrixTest, OfflineVoiceTest, LearningUiTest, LearningRecreationTest, NavigationTest, NotebookTest. Проверены смена выбора, ошибка на последнем варианте, запрет повторной отправки, исправление за 0 XP и итог 0%. Ввод текста проверен через Compose, отдельного ручного прогона клавиатур всех языков не было. Первые сбои тестов устранены ожиданием обработки нажатия и объединением семантики строки.
- Локальный TTS синтезировал en. На этом устройстве es, de, fr, tr, ko недоступны. Звучание на слух не оценивалось.
- После холодного запуска на SM-A566E через Білім A1 восстановилась Bloom, school 1/10. Без ответа и оценки.
- Снимки получены из Compose на A56 с контролируемыми данными. На экране итогов заданы 7 правильных первых попыток из 10 и тестовая сумма 70 XP. В приложении эти числа берутся из сессии. Обзор sheet.png и архив UI6.zip в outputs/UI6 поставляются отдельно. Матрица воспроизводится через ExerciseMatrixTest с lexiCapture=true. Порядок строк Ocean, Bloom, Mint, Sunny, Luna, у каждого Light затем Dark. Столбцы соответствуют 15 состояниям от Flashcard Question до Lesson Complete.
- assembleDebug, assembleDebugAndroidTest приложения и тестовая сборка БД, lintDebug и git diff --check успешны. Готово к согласованию с указанными ограничениями.

## Файлы

- app/src/androidTest/java/kz/lexi/app/navigation/ExerciseMatrixTest.kt
- app/src/androidTest/java/kz/lexi/app/navigation/ExerciseUiTest.kt
- app/src/main/java/kz/lexi/app/navigation/ExerciseEngine.kt
- app/src/main/java/kz/lexi/app/navigation/ExerciseScreen.kt
- app/src/main/java/kz/lexi/app/navigation/ExerciseSessionViewModel.kt
- app/src/test/java/kz/lexi/app/navigation/ExerciseEngineTest.kt
- data/database/src/androidTest/kotlin/kz/lexi/data/database/ExerciseMigrationTest.kt
- docs/UI_6_LEARNING_EXERCISES.md
- domain/src/main/kotlin/kz/lexi/domain/Learning.kt

## Идентификаторы Figma

- 109:2 · V4 Polish / Flashcard Question — Ocean — Dark
- 109:81 · V4 Polish / Flashcard Answer — Ocean — Dark
- 109:175 · V4 Polish / Flashcard Question — Ocean — Light
- 109:254 · V4 Polish / Flashcard Answer — Ocean — Light
- 109:348 · V4 Polish / Flashcard Question — Bloom — Dark
- 109:427 · V4 Polish / Flashcard Answer — Bloom — Dark
- 109:521 · V4 Polish / Flashcard Question — Bloom — Light
- 109:600 · V4 Polish / Flashcard Answer — Bloom — Light
- 109:694 · V4 Polish / Flashcard Question — Mint — Dark
- 109:773 · V4 Polish / Flashcard Answer — Mint — Dark
- 109:867 · V4 Polish / Flashcard Question — Mint — Light
- 109:946 · V4 Polish / Flashcard Answer — Mint — Light
- 109:1040 · V4 Polish / Flashcard Question — Sunny — Dark
- 109:1119 · V4 Polish / Flashcard Answer — Sunny — Dark
- 109:1213 · V4 Polish / Flashcard Question — Sunny — Light
- 109:1292 · V4 Polish / Flashcard Answer — Sunny — Light
- 109:1386 · V4 Polish / Flashcard Question — Luna — Dark
- 109:1465 · V4 Polish / Flashcard Answer — Luna — Dark
- 109:1559 · V4 Polish / Flashcard Question — Luna — Light
- 109:1638 · V4 Polish / Flashcard Answer — Luna — Light
- 110:2 · V4 Polish / Writing Question — Ocean — Dark
- 110:32 · V4 Polish / Writing Feedback — Ocean — Dark
- 110:66 · V4 Polish / Writing Question — Ocean — Light
- 110:96 · V4 Polish / Writing Feedback — Ocean — Light
- 110:130 · V4 Polish / Writing Question — Bloom — Dark
- 110:160 · V4 Polish / Writing Feedback — Bloom — Dark
- 110:194 · V4 Polish / Writing Question — Bloom — Light
- 110:224 · V4 Polish / Writing Feedback — Bloom — Light
- 110:258 · V4 Polish / Writing Question — Mint — Dark
- 110:288 · V4 Polish / Writing Feedback — Mint — Dark
- 110:322 · V4 Polish / Writing Question — Mint — Light
- 110:352 · V4 Polish / Writing Feedback — Mint — Light
- 110:386 · V4 Polish / Writing Question — Sunny — Dark
- 110:416 · V4 Polish / Writing Feedback — Sunny — Dark
- 110:450 · V4 Polish / Writing Question — Sunny — Light
- 110:480 · V4 Polish / Writing Feedback — Sunny — Light
- 110:514 · V4 Polish / Writing Question — Luna — Dark
- 110:544 · V4 Polish / Writing Feedback — Luna — Dark
- 110:578 · V4 Polish / Writing Question — Luna — Light
- 110:608 · V4 Polish / Writing Feedback — Luna — Light
- 111:2 · V4 Polish / Listening Question — Ocean — Dark
- 111:38 · V4 Polish / Listening Feedback — Ocean — Dark
- 111:79 · V4 Polish / Listening Question — Ocean — Light
- 111:115 · V4 Polish / Listening Feedback — Ocean — Light
- 111:156 · V4 Polish / Listening Question — Bloom — Dark
- 111:192 · V4 Polish / Listening Feedback — Bloom — Dark
- 111:233 · V4 Polish / Listening Question — Bloom — Light
- 111:269 · V4 Polish / Listening Feedback — Bloom — Light
- 111:310 · V4 Polish / Listening Question — Mint — Dark
- 111:346 · V4 Polish / Listening Feedback — Mint — Dark
- 111:387 · V4 Polish / Listening Question — Mint — Light
- 111:423 · V4 Polish / Listening Feedback — Mint — Light
- 111:464 · V4 Polish / Listening Question — Sunny — Dark
- 111:500 · V4 Polish / Listening Feedback — Sunny — Dark
- 111:541 · V4 Polish / Listening Question — Sunny — Light
- 111:577 · V4 Polish / Listening Feedback — Sunny — Light
- 111:618 · V4 Polish / Listening Question — Luna — Dark
- 111:654 · V4 Polish / Listening Feedback — Luna — Dark
- 111:695 · V4 Polish / Listening Question — Luna — Light
- 111:731 · V4 Polish / Listening Feedback — Luna — Light
- 113:2 · V4 Polish / Dictation Question — Ocean — Dark
- 113:27 · V4 Polish / Dictation Feedback — Ocean — Dark
- 113:56 · V4 Polish / Dictation Question — Ocean — Light
- 113:81 · V4 Polish / Dictation Feedback — Ocean — Light
- 113:110 · V4 Polish / Dictation Question — Bloom — Dark
- 113:135 · V4 Polish / Dictation Feedback — Bloom — Dark
- 113:164 · V4 Polish / Dictation Question — Bloom — Light
- 113:189 · V4 Polish / Dictation Feedback — Bloom — Light
- 113:218 · V4 Polish / Dictation Question — Mint — Dark
- 113:243 · V4 Polish / Dictation Feedback — Mint — Dark
- 113:272 · V4 Polish / Dictation Question — Mint — Light
- 113:297 · V4 Polish / Dictation Feedback — Mint — Light
- 113:326 · V4 Polish / Dictation Question — Sunny — Dark
- 113:351 · V4 Polish / Dictation Feedback — Sunny — Dark
- 113:380 · V4 Polish / Dictation Question — Sunny — Light
- 113:405 · V4 Polish / Dictation Feedback — Sunny — Light
- 113:434 · V4 Polish / Dictation Question — Luna — Dark
- 113:459 · V4 Polish / Dictation Feedback — Luna — Dark
- 113:488 · V4 Polish / Dictation Question — Luna — Light
- 113:513 · V4 Polish / Dictation Feedback — Luna — Light
- 114:2 · V4 Polish / Quiz Question — Ocean — Dark
- 114:33 · V4 Polish / Quiz Correct — Ocean — Dark
- 114:65 · V4 Polish / Quiz Incorrect — Ocean — Dark
- 114:105 · V4 Polish / Quiz Question — Ocean — Light
- 114:136 · V4 Polish / Quiz Correct — Ocean — Light
- 114:168 · V4 Polish / Quiz Incorrect — Ocean — Light
- 114:208 · V4 Polish / Quiz Question — Bloom — Dark
- 114:239 · V4 Polish / Quiz Correct — Bloom — Dark
- 114:271 · V4 Polish / Quiz Incorrect — Bloom — Dark
- 114:311 · V4 Polish / Quiz Question — Bloom — Light
- 114:342 · V4 Polish / Quiz Correct — Bloom — Light
- 114:374 · V4 Polish / Quiz Incorrect — Bloom — Light
- 114:414 · V4 Polish / Quiz Question — Mint — Dark
- 114:445 · V4 Polish / Quiz Correct — Mint — Dark
- 114:477 · V4 Polish / Quiz Incorrect — Mint — Dark
- 114:517 · V4 Polish / Quiz Question — Mint — Light
- 114:548 · V4 Polish / Quiz Correct — Mint — Light
- 114:580 · V4 Polish / Quiz Incorrect — Mint — Light
- 114:620 · V4 Polish / Quiz Question — Sunny — Dark
- 114:651 · V4 Polish / Quiz Correct — Sunny — Dark
- 114:683 · V4 Polish / Quiz Incorrect — Sunny — Dark
- 114:723 · V4 Polish / Quiz Question — Sunny — Light
- 114:754 · V4 Polish / Quiz Correct — Sunny — Light
- 114:786 · V4 Polish / Quiz Incorrect — Sunny — Light
- 114:826 · V4 Polish / Quiz Question — Luna — Dark
- 114:857 · V4 Polish / Quiz Correct — Luna — Dark
- 114:889 · V4 Polish / Quiz Incorrect — Luna — Dark
- 114:929 · V4 Polish / Quiz Question — Luna — Light
- 114:960 · V4 Polish / Quiz Correct — Luna — Light
- 114:992 · V4 Polish / Quiz Incorrect — Luna — Light
- 115:2 · V4 Polish / Fill Blank Question — Ocean — Dark
- 115:30 · V4 Polish / Fill Blank Correct — Ocean — Dark
- 115:59 · V4 Polish / Fill Blank Incorrect — Ocean — Dark
- 115:96 · V4 Polish / Fill Blank Question — Ocean — Light
- 115:124 · V4 Polish / Fill Blank Correct — Ocean — Light
- 115:153 · V4 Polish / Fill Blank Incorrect — Ocean — Light
- 115:190 · V4 Polish / Fill Blank Question — Bloom — Dark
- 115:218 · V4 Polish / Fill Blank Correct — Bloom — Dark
- 115:247 · V4 Polish / Fill Blank Incorrect — Bloom — Dark
- 115:284 · V4 Polish / Fill Blank Question — Bloom — Light
- 115:312 · V4 Polish / Fill Blank Correct — Bloom — Light
- 115:341 · V4 Polish / Fill Blank Incorrect — Bloom — Light
- 115:378 · V4 Polish / Fill Blank Question — Mint — Dark
- 115:406 · V4 Polish / Fill Blank Correct — Mint — Dark
- 115:435 · V4 Polish / Fill Blank Incorrect — Mint — Dark
- 115:472 · V4 Polish / Fill Blank Question — Mint — Light
- 115:500 · V4 Polish / Fill Blank Correct — Mint — Light
- 115:529 · V4 Polish / Fill Blank Incorrect — Mint — Light
- 115:566 · V4 Polish / Fill Blank Question — Sunny — Dark
- 115:594 · V4 Polish / Fill Blank Correct — Sunny — Dark
- 115:623 · V4 Polish / Fill Blank Incorrect — Sunny — Dark
- 115:660 · V4 Polish / Fill Blank Question — Sunny — Light
- 115:688 · V4 Polish / Fill Blank Correct — Sunny — Light
- 115:717 · V4 Polish / Fill Blank Incorrect — Sunny — Light
- 115:754 · V4 Polish / Fill Blank Question — Luna — Dark
- 115:782 · V4 Polish / Fill Blank Correct — Luna — Dark
- 115:811 · V4 Polish / Fill Blank Incorrect — Luna — Dark
- 115:848 · V4 Polish / Fill Blank Question — Luna — Light
- 115:876 · V4 Polish / Fill Blank Correct — Luna — Light
- 115:905 · V4 Polish / Fill Blank Incorrect — Luna — Light
- 116:2 · V4 Polish / Lesson Complete — Ocean — Dark
- 116:62 · V4 Polish / Lesson Complete — Ocean — Light
- 116:122 · V4 Polish / Lesson Complete — Bloom — Dark
- 116:182 · V4 Polish / Lesson Complete — Bloom — Light
- 116:242 · V4 Polish / Lesson Complete — Mint — Dark
- 116:302 · V4 Polish / Lesson Complete — Mint — Light
- 116:362 · V4 Polish / Lesson Complete — Sunny — Dark
- 116:422 · V4 Polish / Lesson Complete — Sunny — Light
- 116:482 · V4 Polish / Lesson Complete — Luna — Dark
- 116:542 · V4 Polish / Lesson Complete — Luna — Light

Предлагаемый commit — feat(learning): align six exercise modes and lesson results with Lexi V4

UI.7 не начат.