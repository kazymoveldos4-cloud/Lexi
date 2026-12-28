# Lexi V4 · UI.1

Исходная точка feature/repository, f207329. До начала работы дерево было чистым. В settings.gradle.kts зарегистрированы 18 модулей. Общие темы и компоненты находятся в core/designsystem. Навигация, сборка зависимостей Hilt и экранные ViewModel находятся в app. Состояние передаётся через StateFlow и действия UDF. Пользовательская история хранится в Room v2. Параметры персонажа и темы читаются через существующие настройки аккаунта.

## Карта V4 Polish / → Compose

[04 — Lexi V4 · Adaptive Learning](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy). Разобраны локальные XML из Lexi — Mobile App 2.0 (2) / V4 Polish. Все 394 SVG имеют размер 393 × 852. У 37 групп по 10 вариантов, у 12 по два. Статические файлы не подтверждают 1378 переходов. Таблица указывает место интеграции, визуальная реализация экранов относится к следующим этапам.

| Группа V4 Polish / | Точка входа Compose | Зона повторного использования |
|---|---|---|
| Welcome | Отдельного стартового маршрута нет | По предыдущему решению старт с Кіру |
| Sign in, Sign up | AuthGraph, SignIn, SignUp | AuthViewModel, формы feature/auth |
| Email OTP, Recovery, Recovery OTP, New password | Состояния авторизации | Существующая проверка OTP |
| Onboarding, персональный план | Onboarding, EditPlan | OnboardingDraft, PlanStore, семь шагов и план |
| Персонаж и тема | CompanionPicker | MascotPicker, LexiMascot, MascotAnimationController |
| Home | Home | HomeContent, DailyCards, MistakeBento, AwardSummary |
| Library, темы | Dictionary, Topics | WordScreens.kt, TopicLibrary |
| Поиск и слово | Search, LookupDetails, WordDetails | WordScreens.kt |
| Learning, урок | StudyHub, LessonDetails | PathScreen, LessonDetailsScreen |
| Шесть режимов | Learning | ExerciseContent, LexiFlipCard, VoiceButtons |
| Итоги | LearningResult и итог ExerciseContent | ResultScreen, данные сессии |
| Statistics | Statistics | StatsScreen, StatisticsContent |
| Leaderboard | Отдельного маршрута нет | Поиск leaderboard в data/network и supabase не дал совпадений. Развёрнутый сервер отдельно не проверялся |
| Профиль и настройки | Profile, Settings, EditPlan | ProfileContent, SettingsContent |
| Ошибки | Notebook | NotebookContent |
| Коллекция и детали | Awards | AwardsScreen, AwardCelebration |

## Токены и компоненты

- Home задаёт вертикальный градиент от цвета персонажа до #F7F8FA или #101010 на 42% высоты. Поверхности #FFFFFF и #202124. Режим System следует текущей теме Android.
- Ocean #087FFF, Bloom #E93D8D, Mint #159B58, Sunny #D98B00, Luna #8242E5. Для текста на оттеночных карточках вместо #666B75 и #B5B7C0 выбраны #4C515B и #D4D6DC для контраста. Акцент и контрастная заливка действия остаются разными ролями.
- Поля 24 dp, карточка 345 dp на холсте 393, радиус 20 dp, поля ввода 16 dp по радиусу, навигация 22 dp, основная кнопка 56 dp, минимум касания 48 dp. Ширина адаптивна. Скругление рамки телефона не применяется ко всему окну.
- Inter Regular и Bold из Google Fonts (OFL, статические экземпляры). Display 34, heading 25, section 20, кнопка 17, ввод 16, основной текст 14, подпись 12 sp. Высоты строк подобраны для Compose, SVG задаёт позиции базовых линий.
- Из Home Ocean Light перенесены восемь путей пяти иконок в VectorDrawable. Сохранены существующие маршруты. [Формы персонажей](UI_1_MASCOTS.svg) извлечены из Home Light в порядке Ocean, Bloom, Mint, Sunny, Luna. По шесть путей и радиальный градиент на персонажа. Это эталон для UI.2 вне APK.
- Отдельного SVG персонального плана среди 49 названий нет. Семь групп Onboarding не служат основанием для удаления шага плана. Welcome также не меняет текущий запуск с Кіру.

## Инвентаризация

| Имя группы | SVG | Целевая область Compose |
|---|---:|---|
| Achievement Reward | 10 | AwardCelebration |
| Achievements | 10 | AwardsScreen |
| Dictation Feedback | 10 | ExerciseContent |
| Dictation Question | 10 | ExerciseContent |
| Email OTP | 2 | AuthGraph |
| Fill Blank Correct | 10 | ExerciseContent |
| Fill Blank Incorrect | 10 | ExerciseContent |
| Fill Blank Question | 10 | ExerciseContent |
| Flashcard Answer | 10 | ExerciseContent |
| Flashcard Question | 10 | ExerciseContent |
| Home | 10 | HomeContent |
| Leaderboard | 10 | отсутствует |
| Learning | 10 | StudyHub |
| Learning Path | 10 | PathScreen |
| Lesson Complete | 10 | ResultScreen |
| Lesson Preview | 10 | LessonDetailsScreen |
| Library | 10 | Dictionary |
| Listening Feedback | 10 | ExerciseContent |
| Listening Question | 10 | ExerciseContent |
| Mistake Notebook | 10 | NotebookContent |
| New password | 2 | AuthGraph |
| Onboarding 01 | 2 | Onboarding |
| Onboarding 02 | 2 | Onboarding |
| Onboarding 03 | 2 | Onboarding |
| Onboarding 04 | 2 | Onboarding |
| Onboarding 05 | 2 | Onboarding |
| Onboarding 06 | 10 | Onboarding |
| Onboarding 07 | 10 | Onboarding |
| Profile | 10 | ProfileContent |
| Profile Companion | 10 | CompanionPicker |
| Quiz Correct | 10 | ExerciseContent |
| Quiz Incorrect | 10 | ExerciseContent |
| Quiz Question | 10 | ExerciseContent |
| Recovery | 2 | AuthGraph |
| Recovery OTP | 2 | AuthGraph |
| Saved Words | 10 | Dictionary |
| Search Results | 10 | Search |
| Settings Жеке мәліметтер | 10 | SettingsContent |
| Settings Көрініс | 10 | SettingsContent |
| Settings Оқу параметрлері | 10 | SettingsContent |
| Settings Хабарландырулар | 10 | SettingsContent |
| Sign in | 2 | AuthGraph |
| Sign up | 2 | AuthGraph |
| Statistics | 10 | StatsScreen |
| Topic Dictionary | 10 | TopicLibrary |
| Welcome | 2 | отсутствует |
| Word Detail | 10 | WordDetails |
| Writing Feedback | 10 | ExerciseContent |
| Writing Question | 10 | ExerciseContent |
