# Lexi V4 · Адаптивный интерфейс

Исходное состояние — чистая feature/repository на 7d6bebe после 1b31d4e и 813db5a. В V3 было четыре вкладки, локальная атмосфера V4 на Home и в выборе персонажа, отдельное хранилище предпочтений по UUID. Проверена структура [Figma, страница 04](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=31-12). Для Home использованы варианты V4.1. Содержимое карточек ограничено функциями работающего приложения.

| V3 | V4 и источник |
| --- | --- |
| Загрузка, приветствие, выбор языка | Общая системная тема, Ocean и выбор языка. 34:2, 31:85, 32:2 |
| Вход, регистрация, проверка кода, восстановление и новый пароль | AuthPanel с ресурсами уведомлений, адаптивными полями и персонажем. 34:9–61. Сброс пароля сохраняет объединённую форму кода и пароля |
| Басты | Home с приветствием, реальными целями, XP, очередью и быстрым стартом. 38:91, 38:169 |
| Сөздік, поиск, результат, добавление, карточка слова, правка, удаление | Кітапхана с фильтрами, локальной коллекцией, состояниями загрузки, пустого списка и офлайна. 33:2, 34:177–209 |
| Прямой вход из Home | Сохранён, добавлена вкладка Оқу с переходом в Learning для изучаемого языка |
| Карточка, ответ, оценки, выход, итог | Тема распространяется на обе стороны карточки, реакции, прогресс и результат. 33:65, 34:251, 33:156 |
| Статистика и история | График трёх периодов, XP, серия, дневная цель, количество слов, переходы к итогам. 34:93 |
| Профиль, имя и настройки | Выбор персонажа и темы из профиля и Home, редакторы имени, языка, цели, напоминаний и выход. 34:72, 34:112, 34:135, 38:247 |

## Реализация

LexiTheme строит схему Material 3 из MascotPalette и LocalCompanion. Adaptive предоставляет семантические цвета для ранее статических компонентов. Базовые цвета персонажей сохранены, для кнопок и текста используются контрастные оттенки. LexiScaffold ограничивает ширину содержимого на больших экранах до 760 dp. MascotAtmosphere остаётся общей для Home и выбора. Авторизованный граф получает выбор из существующего DataStore, ключ контроллера навигации включает владельца и эпоху. Изменение темы не пересоздаёт контроллер. Выход и смена аккаунта сбрасывают сохранённые вкладки.

LexiBottomNavigation использует векторные пиктограммы Canvas, роль Tab, анимацию ширины и цвета. На телефоне подписана активная вкладка, при крупном тексте используются пиктограммы с семантическими подписями. На широком экране помещаются все подписи. Сохранены LexiTopBar, LexiPrimaryButton, LexiSecondaryButton, LexiIconButton, LexiTextField, LexiCard, LexiChip, LexiProgressBar, LexiLoadingState, LexiEmptyState, LexiErrorState и LexiMascot. LexiSearchBar, LexiBentoCard, LexiProgressCard, LexiDialog, LexiSnackbar и LexiBottomSheet переиспользуют общие компоненты и Material 3.

Нажатие занимает 120 мс, вкладки 250 мс, вход карточки 300 мс, атмосфера 450 мс, прогресс 800 мс. Лист использует spring. Compose учитывает системную длительность анимаций. При смене режима текст и поверхность переключаются одновременно для сохранения контраста.

Границы MVVM и UDF сохранены. Нет новых зависимостей, изменений Room, миграций, алгоритма повторения, начисления XP или сетевого транспорта. Уведомления авторизации передаются как идентификаторы ресурсов. Вымышленные профили и слова используются только в androidTest. Персонализированный onboarding и дополнительные виды упражнений не добавлялись.

## Скриншоты с Samsung A56

Compose captureToImage, изолированные данные AdaptiveUiTest. Каждая пара показывает один из пяти акцентов для сравнения. В приложении выбранный акцент единый для всех вкладок.

| Экран | Светлая | Тёмная |
| --- | --- | --- |
| Home | ![Home Light](images/adaptive-v4/HomeLight.png) | ![Home Dark](images/adaptive-v4/HomeDark.png) |
| Library | ![Library Light](images/adaptive-v4/LibraryLight.png) | ![Library Dark](images/adaptive-v4/LibraryDark.png) |
| Study | ![Study Light](images/adaptive-v4/StudyLight.png) | ![Study Dark](images/adaptive-v4/StudyDark.png) |
| Stats | ![Stats Light](images/adaptive-v4/StatsLight.png) | ![Stats Dark](images/adaptive-v4/StatsDark.png) |
| Profile | ![Profile Light](images/adaptive-v4/ProfileLight.png) | ![Profile Dark](images/adaptive-v4/ProfileDark.png) |

## Проверка на Samsung Galaxy A56, Android 17

Использован отдельный пакет kz.lexi.app.instrumentation. Основное приложение и его данные не очищались.

- В первом прогоне приложения прошли 40 из 43. Обновлено устаревшее ожидание цвета фона V3 на проверку фона Ocean с учётом системного режима. Два теста запуска Activity не нашли дерево Compose. Причина не установлена. В полном повторном прогоне XML приложения содержит 43/43, XML базы 39/39. Ошибок, падений тестов и пропусков в этих отчётах нет. Повтор для снимков в сумму не включён.
- Проверены вкладки, переход к карточкам, темы, пять персонажей и повторное открытие DataStore с разными владельцами и устаревшей эпохой. Для компактных вкладок увеличена доступная ширина, при большом шрифте сохранена семантика подписей. При отсутствии общего XP показывается прочерк. Тесты используют в том числе ширину 320 dp и масштабы 1, 1.3 и 1.5.
- Пользователь вошёл в тестовый аккаунт на телефоне. После холодного запуска подтверждено Sunny/Dark. Реальный поиск вернул river → Өзен, словарь показал «Сақталды» и одну запись. После холодного запуска без сети проверены «Офлайн режим», та же запись, исходное освоение 0% и флеш-карта 1/1. Оценку не отправляли, XP не начисляли вручную. Проверено открытие статистики с нулевыми показателями. Существующие учебные данные не удалялись.
- Проверка не покрывает все комбинации ширины 320–430 dp, поворота и увеличения текста на каждом экране. Нет ручного прогона с озвучиванием TalkBack или отдельного физического планшета. Скриншоты отражают содержимое Compose без системных панелей. Отдельная проверка энергопотребления не проводилась.

## Изменённые файлы

- `app/src/androidTest/java/kz/lexi/app/DesignSystemTest.kt`
- `app/src/main/java/kz/lexi/app/navigation/AuthViewModel.kt`
- `app/src/main/java/kz/lexi/app/navigation/DashboardScreens.kt`
- `app/src/main/java/kz/lexi/app/navigation/LexiApp.kt`
- `app/src/main/java/kz/lexi/app/navigation/Routes.kt`
- `app/src/main/java/kz/lexi/app/navigation/WordScreens.kt`
- `app/src/main/res/values/navigation.xml`
- `core/designsystem/src/main/kotlin/kz/lexi/core/designsystem/Controls.kt`
- `core/designsystem/src/main/kotlin/kz/lexi/core/designsystem/Layout.kt`
- `core/designsystem/src/main/kotlin/kz/lexi/core/designsystem/LexiFlipCard.kt`
- `core/designsystem/src/main/kotlin/kz/lexi/core/designsystem/LexiProgressChart.kt`
- `core/designsystem/src/main/kotlin/kz/lexi/core/designsystem/LexiTheme.kt`
- `core/designsystem/src/main/kotlin/kz/lexi/core/designsystem/MascotPicker.kt`
- `core/designsystem/src/main/kotlin/kz/lexi/core/designsystem/Previews.kt`
- `core/designsystem/src/main/kotlin/kz/lexi/core/designsystem/Stickers.kt`
- `core/designsystem/src/test/kotlin/kz/lexi/core/designsystem/FoundationTest.kt`
- `feature/auth/src/main/kotlin/kz/lexi/feature/auth/AuthContract.kt`
- `feature/auth/src/main/kotlin/kz/lexi/feature/auth/AuthPanel.kt`
- `feature/dictionary/src/main/kotlin/kz/lexi/feature/dictionary/WordCards.kt`
- `feature/home/src/main/kotlin/kz/lexi/feature/home/HomeContent.kt`
- `feature/learning/src/main/kotlin/kz/lexi/feature/learning/LearningContent.kt`
- `feature/onboarding/src/main/kotlin/kz/lexi/feature/onboarding/IntroScreens.kt`
- `feature/profile/src/main/kotlin/kz/lexi/feature/profile/AccountContent.kt`
- `feature/search/src/main/kotlin/kz/lexi/feature/search/SearchResultCard.kt`
- `feature/statistics/src/main/kotlin/kz/lexi/feature/statistics/StatisticsContent.kt`
- `app/src/androidTest/java/kz/lexi/app/navigation/AdaptiveUiTest.kt`
- `app/src/main/java/kz/lexi/app/navigation/StudyLanding.kt`
- `app/src/main/res/values/strings_auth_view_model.xml`
- `app/src/main/res/values/strings_dashboard_screens.xml`
- `app/src/main/res/values/strings_word_screens.xml`
- `core/designsystem/src/main/kotlin/kz/lexi/core/designsystem/AdaptiveLayout.kt`
- `core/designsystem/src/main/res/values/strings_lexi_flip_card.xml`
- `core/designsystem/src/main/res/values/strings_lexi_progress_chart.xml`
- `core/designsystem/src/main/res/values/strings_mascot_picker.xml`
- `docs/ADAPTIVE_UI_V4.md`
- `feature/auth/src/main/res/values/strings_auth_panel.xml`
- `feature/dictionary/src/main/res/values/strings_word_cards.xml`
- `feature/home/src/main/res/values/strings_home_content.xml`
- `feature/learning/src/main/res/values/strings_learning_content.xml`
- `feature/onboarding/src/main/res/values/strings_intro_screens.xml`
- `feature/profile/src/main/res/values/strings_account_content.xml`
- `feature/search/src/main/res/values/strings_search_result_card.xml`
- `feature/statistics/src/main/res/values/strings_statistics_content.xml`

Десять PNG приведены в таблице выше.

## Итог и открытые проверки

После прерывания первой сборки повторный запуск build, lintDebug, :app:assembleDebug, testDebugUnitTest --rerun и test --rerun прошёл за 3 мин 41 с. По XML выполнено 258 JVM + 43 Android app + 39 Android database = 340 тестов. Ошибок, неудачных тестов и пропусков нет. Проверены десять сочетаний акцента и режима для основных пар цветов. LintDebug выдал 32 предупреждения без ошибок. Новое ConfigurationScreenWidthHeight в Layout.kt относится к использованию screenWidthDp. Следует уточнить порог подписей по фактической ширине контейнера в многооконном режиме и повторить проверку на устройстве. Git diff --check прошёл.

Во время проверки карточки пропало USB-соединение. Повторное подключение к сети, просмотр оборота на реальном слове, выход и новый вход в этот аккаунт после смены темы не подтверждены. Изолированная сессия может оставаться активной. После подключения проверить сохранность Sunny/Dark и river при повторном входе. Финальная ручная приёмка остаётся открытой.

### Повторная проверка во время Stage 3

После восстановления сети ADB подтвердил доступную сеть и открытый Home. Пользователь подтвердил выход и повторный вход в тот же тестовый аккаунт на Samsung. После этого на Home через ADB видны Sunny, одно слово, 0/10, 0 XP и продолжение занятия. Оценка не отправлялась. Выход и ввод данных выполнял пользователь. Название слова и режим оформления после повторного входа отдельно не проверялись.
