# Lexi V4 · UI.7 — Геймификация и профиль

Основа feature/repository, 8b79459. Сохранены 18 модулей, Room v2, RLS, протокол Supabase Auth и фоновые процессы.

## Дизайн

[04 — Lexi V4 · Adaptive Learning](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy?node-id=31-2). В MCP повторно прочитаны 80 идентификаторов, для восьми состояний Ocean Light получены контекст и изображения. Геометрия сверена с экспортом 393 × 852 в Downloads/Lexi — Mobile App 2.0 (2). Все имена приведены ниже. Сравнение визуальное, без попиксельного теста.

Обзор sheet.png · архив UI7.zip · все награды ui7-all.png. Файлы приложены отдельно в outputs/UI7. Снимки A56 из ProfileMatrixTest с lexiCapture=true. Только тестовые данные. Строки Ocean, Bloom, Mint, Sunny, Luna, у каждого Light и Dark. Порядок столбцов совпадает с таблицей.

| Экран | Фактическая реализация |
|---|---|
| Қателер дәптері | Число уникальных слов к повторению, поиск, фильтры Active, Practiced, Resolved, раскрытие попытки, повтор через прежний движок. Дополнительные фильтры в «Сүзгі» |
| Жетістіктер | Три колонки, счётчик обнаруженных достижений, замки и модальные подробности с реальными условиями |
| Жаңа жетістік! | Полноэкранный диалог, свой вектор для каждой награды, конфетти и масштабирование с учётом системного отключения анимации. Повторное открытие деталей не пишет XP |
| Жеке мәліметтер | Имя через Rename, старое ограничение 80 кодовых точек. Email только для чтения из данных текущей сессии после проверки владельца, эпохи и срока. Не используется для принятия решений о доступе |
| Оқу параметрлері | Язык, уровень, дневная цель и время. Используются прежние цели и интересы. Дневная цель хранится в количестве повторений. Записи цели и плана идут через разные хранилища и не образуют общей транзакции |
| Серігіңді өзгерту | Общая карусель UI.2. Back отменяет несохранённый выбор |
| Көрініс | Отдельный маршрут с Жүйе, Ашық и Қараңғы. Сохраняет текущего персонажа |
| Хабарландырулар | Время через UpdateReminder и проверка POST_NOTIFICATIONS на Android 13+. В ветке нет подключённого планировщика. Отправка, запрос разрешения и повторное планирование остаются Stage 8. Точка подключения — изменение UserSettings.reminderTime текущего владельца с учётом зоны и разрешения. Новые задачи не создавались |

## Соответствие наград

Градиенты и контуры из Achievements. Для Android радиальный градиент использует один радиус вместо двух близких осей SVG. Девять разных пар проверены в ресурсах и на снимке всех открытых карточек. Смешанная подпись заменена на «жетістік». Макет содержит другие пороги, поэтому оставлены названия и критерии действующего движка. Две модели не взаимозаменяемы.

| Позиция Figma | Действующее условие | Цвет |
|---|---|---|
| Алғашқы қадам | Первое сохранённое слово | #B273FF → #7024E8 |
| Алғашқы сабақ | 10 разных слов | #51BCFF → #0062EF |
| 3 күн | 7 дней подряд | #FF65AE → #E90075 |
| 7 күн | 100 XP | #65EA68 → #009F60 |
| 50 сөз | 10 правильных ответов подряд без помощи | #FFDB37 → #FF9900 |
| 100 сөз | 10 исправленных ошибок | #FF9C63 → #E64C12 |
| Мінсіз сабақ | 10 завершённых уроков | #59E8E2 → #008F9C |
| 500 XP | Слова на трёх языках | #FF777C → #C92445 |
| 1000 XP | 1000 XP | #C4D4E5 → #667C98 |

## Проверки

- 277/277 JVM. На SM-A566E 18/18 выбранных тестов Android, включая ProfileMatrixTest, AwardsUiTest, NotebookTest, PlanStoreTest, NavigationTest, AccountUiTest, AdaptiveUiTest. Проверены 9 карточек с тестовыми значениями, фильтры, поиск, смена темы, конкурирующие вызовы разблокировки, практика с 0 XP и без Review History, раздельные планы пользователей. Условия всех девяти наград не проходились вручную на реальном аккаунте.
- Обе сборки APK и lintDebug успешны. Первый запуск lint упал в FIR при анализе ProfileMatrixTest. Повторный запуск на полном исходном коде прошёл без исключений и подавления проверок. git diff --check без ошибок.
- Офлайн на тестовой установке показан email, изменено и возвращено имя. После холодного запуска восстановились Sunny и 20 минут. После возврата к Bloom и 15 минутам отменён несохранённый выбор Luna. Повторный запуск показал Bloom, 15 минут, English A1 и прежние 3/10, Білім A2. Исходный режим Ашық выбран повторно. Уроки и ответы на этом аккаунте не запускались.
- С сетью подтверждён выход через диалог и переход на Welcome. После ручного входа снова зафиксирован Home с Bloom, 15 минутами, 3/10 и Білім A2.
- Полная матрица размеров 320–430 dp, системных шрифтов, TalkBack, Reduced Motion и живой смены системной темы не проверена. Изоляция проверена тестовыми хранилищами, без входа во второй облачный аккаунт. Расписание и доставка уведомлений не проверены.

## Файлы

- app/src/androidTest/java/kz/lexi/app/navigation/NotebookTest.kt
- app/src/androidTest/java/kz/lexi/app/navigation/ProfileMatrixTest.kt
- app/src/main/java/kz/lexi/app/navigation/AwardsScreen.kt
- app/src/main/java/kz/lexi/app/navigation/DashboardViewModels.kt
- app/src/main/java/kz/lexi/app/navigation/LexiApp.kt
- app/src/main/java/kz/lexi/app/navigation/MainScreens.kt
- app/src/main/java/kz/lexi/app/navigation/NotebookScreen.kt
- app/src/main/java/kz/lexi/app/navigation/ProfileSettings.kt
- app/src/main/java/kz/lexi/app/navigation/Routes.kt
- app/src/main/java/kz/lexi/app/navigation/StartupViewModel.kt
- app/src/main/res/drawable/award_0.xml
- app/src/main/res/drawable/award_1.xml
- app/src/main/res/drawable/award_2.xml
- app/src/main/res/drawable/award_3.xml
- app/src/main/res/drawable/award_4.xml
- app/src/main/res/drawable/award_5.xml
- app/src/main/res/drawable/award_6.xml
- app/src/main/res/drawable/award_7.xml
- app/src/main/res/drawable/award_8.xml
- app/src/main/res/drawable/award_lock.xml
- data/repository/src/main/kotlin/kz/lexi/data/repository/auth/SessionManager.kt
- docs/UI_7_GAMIFICATION_PROFILE.md

## Макеты

- 108:2 · V4 Polish / Settings Жеке мәліметтер — Ocean — Dark
- 108:80 · V4 Polish / Settings Оқу параметрлері — Ocean — Dark
- 108:164 · V4 Polish / Settings Көрініс — Ocean — Dark
- 108:245 · V4 Polish / Settings Хабарландырулар — Ocean — Dark
- 108:323 · V4 Polish / Settings Жеке мәліметтер — Ocean — Light
- 108:401 · V4 Polish / Settings Оқу параметрлері — Ocean — Light
- 108:485 · V4 Polish / Settings Көрініс — Ocean — Light
- 108:566 · V4 Polish / Settings Хабарландырулар — Ocean — Light
- 108:644 · V4 Polish / Settings Жеке мәліметтер — Bloom — Dark
- 108:722 · V4 Polish / Settings Оқу параметрлері — Bloom — Dark
- 108:806 · V4 Polish / Settings Көрініс — Bloom — Dark
- 108:887 · V4 Polish / Settings Хабарландырулар — Bloom — Dark
- 108:965 · V4 Polish / Settings Жеке мәліметтер — Bloom — Light
- 108:1043 · V4 Polish / Settings Оқу параметрлері — Bloom — Light
- 108:1127 · V4 Polish / Settings Көрініс — Bloom — Light
- 108:1208 · V4 Polish / Settings Хабарландырулар — Bloom — Light
- 108:1286 · V4 Polish / Settings Жеке мәліметтер — Mint — Dark
- 108:1364 · V4 Polish / Settings Оқу параметрлері — Mint — Dark
- 108:1448 · V4 Polish / Settings Көрініс — Mint — Dark
- 108:1529 · V4 Polish / Settings Хабарландырулар — Mint — Dark
- 108:1607 · V4 Polish / Settings Жеке мәліметтер — Mint — Light
- 108:1685 · V4 Polish / Settings Оқу параметрлері — Mint — Light
- 108:1769 · V4 Polish / Settings Көрініс — Mint — Light
- 108:1850 · V4 Polish / Settings Хабарландырулар — Mint — Light
- 108:1928 · V4 Polish / Settings Жеке мәліметтер — Sunny — Dark
- 108:2006 · V4 Polish / Settings Оқу параметрлері — Sunny — Dark
- 108:2090 · V4 Polish / Settings Көрініс — Sunny — Dark
- 108:2171 · V4 Polish / Settings Хабарландырулар — Sunny — Dark
- 108:2249 · V4 Polish / Settings Жеке мәліметтер — Sunny — Light
- 108:2327 · V4 Polish / Settings Оқу параметрлері — Sunny — Light
- 108:2411 · V4 Polish / Settings Көрініс — Sunny — Light
- 108:2492 · V4 Polish / Settings Хабарландырулар — Sunny — Light
- 108:2570 · V4 Polish / Settings Жеке мәліметтер — Luna — Dark
- 108:2648 · V4 Polish / Settings Оқу параметрлері — Luna — Dark
- 108:2732 · V4 Polish / Settings Көрініс — Luna — Dark
- 108:2813 · V4 Polish / Settings Хабарландырулар — Luna — Dark
- 108:2891 · V4 Polish / Settings Жеке мәліметтер — Luna — Light
- 108:2969 · V4 Polish / Settings Оқу параметрлері — Luna — Light
- 108:3053 · V4 Polish / Settings Көрініс — Luna — Light
- 108:3134 · V4 Polish / Settings Хабарландырулар — Luna — Light
- 117:2 · V4 Polish / Mistake Notebook — Ocean — Dark
- 117:80 · V4 Polish / Mistake Notebook — Ocean — Light
- 117:158 · V4 Polish / Mistake Notebook — Bloom — Dark
- 117:236 · V4 Polish / Mistake Notebook — Bloom — Light
- 117:314 · V4 Polish / Mistake Notebook — Mint — Dark
- 117:392 · V4 Polish / Mistake Notebook — Mint — Light
- 117:470 · V4 Polish / Mistake Notebook — Sunny — Dark
- 117:548 · V4 Polish / Mistake Notebook — Sunny — Light
- 117:626 · V4 Polish / Mistake Notebook — Luna — Dark
- 117:704 · V4 Polish / Mistake Notebook — Luna — Light
- 118:2 · V4 Polish / Achievements — Ocean — Dark
- 118:153 · V4 Polish / Achievement Reward — Ocean — Dark
- 118:203 · V4 Polish / Achievements — Ocean — Light
- 118:354 · V4 Polish / Achievement Reward — Ocean — Light
- 118:404 · V4 Polish / Achievements — Bloom — Dark
- 118:555 · V4 Polish / Achievement Reward — Bloom — Dark
- 118:605 · V4 Polish / Achievements — Bloom — Light
- 118:756 · V4 Polish / Achievement Reward — Bloom — Light
- 118:806 · V4 Polish / Achievements — Mint — Dark
- 118:957 · V4 Polish / Achievement Reward — Mint — Dark
- 118:1007 · V4 Polish / Achievements — Mint — Light
- 118:1158 · V4 Polish / Achievement Reward — Mint — Light
- 118:1208 · V4 Polish / Achievements — Sunny — Dark
- 118:1359 · V4 Polish / Achievement Reward — Sunny — Dark
- 118:1409 · V4 Polish / Achievements — Sunny — Light
- 118:1560 · V4 Polish / Achievement Reward — Sunny — Light
- 118:1610 · V4 Polish / Achievements — Luna — Dark
- 118:1761 · V4 Polish / Achievement Reward — Luna — Dark
- 118:1811 · V4 Polish / Achievements — Luna — Light
- 118:1962 · V4 Polish / Achievement Reward — Luna — Light
- 123:538 · V4 Polish / Profile Companion — Ocean — Dark
- 123:579 · V4 Polish / Profile Companion — Ocean — Light
- 123:620 · V4 Polish / Profile Companion — Bloom — Dark
- 123:661 · V4 Polish / Profile Companion — Bloom — Light
- 123:702 · V4 Polish / Profile Companion — Mint — Dark
- 123:743 · V4 Polish / Profile Companion — Mint — Light
- 123:784 · V4 Polish / Profile Companion — Sunny — Dark
- 123:825 · V4 Polish / Profile Companion — Sunny — Light
- 123:866 · V4 Polish / Profile Companion — Luna — Dark
- 123:907 · V4 Polish / Profile Companion — Luna — Light

Предложение для commit — feat(profile): align achievements, mistake notebook and settings with Lexi V4

Готово к согласованию перед UI.8 с указанными ограничениями. UI.8 не начат.