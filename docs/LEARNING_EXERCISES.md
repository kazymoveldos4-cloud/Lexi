# Lexi V4 · Учебные упражнения

## Как запустить

В «Оқу» откройте текущий урок, выберите режим и нажмите «Сабақты бастау». К уроку также ведёт дневной план на Home. Отдельная команда интервального повторения поддерживает прежние занятия с карточками. Выход из упражнения требует подтверждения. При следующем запуске упражнений с тем же UUID и epoch приложение загружает открытое задание из Room.

| Режим | Задание | Проверка |
|---|---|---|
| Карточкалар | Перевернуть LexiFlipCard и выставить оценку | AGAIN, HARD, GOOD или EASY |
| Жазу | Ввести перевод казахского слова | Сравнение с сохранённым написанием на изучаемом языке |
| Тест | Выбрать казахский перевод | Один ожидаемый ответ, до трёх различных вариантов из каталога того же языка |
| Тыңдау | Прослушать исходное слово и выбрать перевод | Та же проверка выбора |
| Диктант | Записать услышанное | Та же проверка написания |
| Бос орынды толтыру | Восстановить и ввести слово целиком | Маска строится по границам символов BreakIterator |

Текст проходит NFC-нормализацию, нормализацию пробелов и приведение регистра с учётом языка, включая турецкий. Диакритика сохраняется. После несовпадения показывается «Күтілетін жауап». Варианты фиксируются при генерации. Источники — пользовательское слово и встроенный словарь v1. При небольшом уроке часть очереди повторяет слова для практики.

## Архитектура и результаты

ExerciseGenerator создаёт задания. ExerciseSessionViewModel принимает действия Compose, проверяет актуальную сессию и публикует ExerciseUiState. ExerciseContent отображает текущий вопрос, результат попытки, серию ответов и итог занятия. Экран использует общий Mascot Animation Engine, а карточки — нативный LexiFlipCard с поддержкой ограниченной анимации. Очередь содержит 5, 8, 10, 15 или 20 заданий в зависимости от ежедневного времени. В приоритете наступившие повторения. Посещение урока не записывает учебное событие. В итоговой точности учитывается первая попытка каждого задания.

Для Listening и Dictation приложение выбирает установленный локальный голос для языка, поддерживает воспроизведение и замедление. При недоступности голоса или ошибке воспроизведения открывается текстовая версия. При остановке экрана воспроизведение прекращается, при освобождении компонента вызывается shutdown. Микрофон для упражнений не требуется.

## Room v2 и защита начислений

| Таблица | Назначение |
|---|---|
| exercise_sessions | UUID, владелец, epoch, язык, версия каталога, ID урока, время и состояние, связь с learning_sessions для запланированного занятия |
| exercise_questions | UUID, сессия, позиция, слово, режим, предъявленный текст и ожидаемый ответ, исходный порядок вариантов, маска, черновик и состояние |
| exercise_attempts | UUID попытки, владелец и вопрос, номер попытки, исходный ввод и ожидаемый ответ, время, результат и необязательная связь с review_history |

MIGRATION_1_2 добавляет три таблицы и индексы. Семь таблиц v1 сохраняются. Составные внешние ключи проверяют владельцев на связях с занятиями, словами и событиями истории. Версии схем экспортированы в data/database/schemas. Ни одна операция миграции не удаляет строки.

ExerciseStore читает состояние и выполняет отправку в транзакции Room. Перед записью проверяются владелец, epoch, UUID актуального вопроса, порядковый номер попытки и срок повторения. Стабильный UUID выводится из владельца, UUID вопроса и номера попытки. Уникальность позиции, номера попытки и ссылки на событие защищается индексами SQLite. Ошибка после записи вложенного повторения откатывает всю внешнюю транзакцию.

Для запланированного повторения первая самостоятельная попытка даёт GOOD или AGAIN. Карточка использует явную оценку. SubmitReviewUseCase и существующий SpacedRepetition записывают ReviewHistory и WordProgress. XP берётся из реальных событий. AGAIN даёт 0 XP, HARD — 5, GOOD — 10, EASY — 15. Исправление после подсказки, повтор слова внутри одной очереди и тренировка ошибок сохраняются как локальная практика с нулевым XP.

## Контракты Stage 6 и Stage 8

Mistake Notebook может выбирать ошибочные попытки по владельцу и времени. Исходный ввод и ожидаемый ответ сохраняются локально. WorkManager сможет опираться на существующие идентификаторы событий review_history для подтверждённых повторений. Идентификаторы попыток и время устройства не являются серверными ревизиями. Схема Supabase и облачная очередь не менялись.

## Экраны на Galaxy A56

Снимки получены инструментальными тестами на физическом устройстве с тестовым словом computer.

![Flashcards](images/exercises/exercise-Flashcards.png)

![Writing](images/exercises/exercise-Writing.png)

![Quiz](images/exercises/exercise-Quiz.png)

![Listening](images/exercises/exercise-Listening.png)

![Dictation](images/exercises/exercise-Dictation.png)

![Blank](images/exercises/exercise-Blank.png)

## Проверка на Samsung Galaxy A56, Android 17

26 декабря 2026 года. Изолированная установка, Wi-Fi и мобильные данные отключены. MigrationTestHelper открыл экспортированную v1, заполнил семь таблиц контрольными строками, выполнил явную миграцию, сверил содержимое и сумму XP и проверил foreign_key_check. Отдельное сравнение SQLite подтвердило эквивалентность колонок, внешних ключей и индексов чистой и мигрированной v2. Тесты проверяют откат при исключении, четыре конкурентных отправки, повтор, исправление за 0 XP и изоляцию владельца и epoch.

ExerciseProcessTest записал вопрос и ошибочную попытку, затем после принудительной остановки отдельный процесс прочитал тот же UUID, варианты и ответ. Обе фазы прошли. Зашифрованное хранилище сессии теперь сохраняет epoch при наличии привязки к загрузке устройства. Новый вход создаёт другой epoch. Для старого формата идентификатор создаётся при чтении.

Ограничения проверки включают отсутствие ручной оценки произношения и отдельного аудита TalkBack при масштабе 150%. Испытания проводились с тестовыми данными. Скриншоты показывают Compose с контрольным вопросом. Отдельная команда старого повторения использует прежний экран результатов.

Итоговый прогон Gradle build, test, testDebugUnitTest, lintDebug, assembleDebug и connectedDebugAndroidTest завершился успешно за 3 мин 32 с. По XML прошли 268 JVM, 58 app и 42 database, всего 368 из 368 без пропусков. Отдельные фазы проверки процесса повторно в сумму не входят. SixOfflineSessions проверил шесть очередей по пять заданий через ViewModel с одним словом на очередь и суммой 10 XP на каждую.

OfflineVoiceTest получил аудиофайл для en. На данном устройстве es, de, fr, tr и ko не имели подходящего локального голоса. Для них доступна текстовая замена.

## Изменённые файлы

- `app/src/androidTest/java/kz/lexi/app/di/RepositoryIntegrationTest.kt`
- `app/src/androidTest/java/kz/lexi/app/navigation/ExerciseUiTest.kt`
- `app/src/androidTest/java/kz/lexi/app/navigation/OfflineVoiceTest.kt`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/kz/lexi/app/navigation/AccountViewModel.kt`
- `app/src/main/java/kz/lexi/app/navigation/ExerciseEngine.kt`
- `app/src/main/java/kz/lexi/app/navigation/ExerciseScreen.kt`
- `app/src/main/java/kz/lexi/app/navigation/ExerciseSessionViewModel.kt`
- `app/src/main/java/kz/lexi/app/navigation/LexiApp.kt`
- `app/src/main/java/kz/lexi/app/navigation/PathScreens.kt`
- `app/src/main/java/kz/lexi/app/navigation/PathViewModel.kt`
- `app/src/main/java/kz/lexi/app/navigation/Routes.kt`
- `app/src/main/res/values/path.xml`
- `app/src/test/java/kz/lexi/app/navigation/ExerciseEngineTest.kt`
- `data/database/schemas/kz.lexi.data.database.LexiDatabase/2.json`
- `data/database/src/androidTest/kotlin/kz/lexi/data/database/ExerciseMigrationTest.kt`
- `data/database/src/androidTest/kotlin/kz/lexi/data/database/ExerciseProcessTest.kt`
- `data/database/src/androidTest/kotlin/kz/lexi/data/database/SchemaTest.kt`
- `data/database/src/main/kotlin/kz/lexi/data/database/ExerciseMigration.kt`
- `data/database/src/main/kotlin/kz/lexi/data/database/ExerciseStore.kt`
- `data/database/src/main/kotlin/kz/lexi/data/database/LexiDatabase.kt`
- `data/database/src/main/kotlin/kz/lexi/data/database/LexiDatabaseFactory.kt`
- `data/database/src/main/kotlin/kz/lexi/data/database/configuration/DatabaseConfig.kt`
- `data/database/src/main/kotlin/kz/lexi/data/database/dao/ExerciseDao.kt`
- `data/database/src/main/kotlin/kz/lexi/data/database/entity/ExerciseEntities.kt`
- `data/database/src/main/kotlin/kz/lexi/data/database/entity/ReviewHistoryEntity.kt`
- `data/repository/src/main/kotlin/kz/lexi/data/repository/auth/AndroidSessionVault.kt`
- `data/repository/src/main/kotlin/kz/lexi/data/repository/auth/SessionManager.kt`
- `docs/DATABASE_SCHEMA.md`
- `docs/LEARNING_EXERCISES.md`
- `docs/images/exercises/exercise-Blank.png`
- `docs/images/exercises/exercise-Dictation.png`
- `docs/images/exercises/exercise-Flashcards.png`
- `docs/images/exercises/exercise-Listening.png`
- `docs/images/exercises/exercise-Quiz.png`
- `docs/images/exercises/exercise-Writing.png`
