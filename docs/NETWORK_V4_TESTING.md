# Lexi · Интеграционная проверка сети V4

## Чем проверялось

| Вид | Что настоящее | Что заменено |
| --- | --- | --- |
| `SyncTest` | Room, репозитории, сессия, движок обмена | Облако: `FakeCloud` повторяет правила SQL-миграций |
| MockWebServer | Retrofit, OkHttp, HTTPS, разбор ответов | Сервер |
| JVM | Сессия, слияние, расписание, маппинг | Сеть и хранилище |
| `LiveCloudTest` | Всё, включая проект Supabase | Ничего |

`FakeCloud` не доказывает поведение реального Supabase.

## Двадцать сценариев

| № | Сценарий | Тест | Реальный Supabase |
| --- | --- | --- | --- |
| 1 | Регистрация нового пользователя | `AuthApiTest`, `SessionTest` | Нет |
| 2 | Авторизация | `SessionTest`, `RepositoryIntegrationTest` | Вход подтверждён 27.12 |
| 3 | Сохранение персональных настроек | `PreferenceSyncTest`, `CloudPreferencesTest` | Нет, нужна миграция 008 |
| 4 | Завершение урока | `SyncTest.offlineLessonReachesCloudInRequiredOrder` | Подтверждено 27.12 |
| 5 | Сохранение прогресса | `SyncTest.offlineLessonReachesCloudInRequiredOrder` | Подтверждено 27.12 |
| 6 | Отключение интернета | `SyncTest.outageKeepsLocalChangesAndContinuesFromSamePlace` | Подтверждено 27.12 |
| 7 | Продолжение обучения офлайн | `RepositoryIntegrationTest.offlineReopenReviewAndDelete` | Не требуется |
| 8 | Восстановление соединения | `SyncRunnerTest`, `SessionNetworkTest` | Подтверждено 27.12 |
| 9 | Отправка накопленных изменений | `SyncTest.outageKeepsLocalChangesAndContinuesFromSamePlace` | Подтверждено 27.12 |
| 10 | Вход на втором устройстве | `SyncTest.twoDevicesExchangeNewLessons` | Подтверждено 27.12, один эмулятор |
| 11 | Восстановление облачных данных | `SyncTest.newDeviceRestoresWordsHistoryAndSettings` | Слова, прогресс и XP подтверждены 27.12 |
| 12 | Отсутствие дубликатов | `SyncTest.samePairFromTwoDevicesBecomesOneWord` | Нет |
| 13 | Отсутствие повторного XP | `SyncTest.lostRepliesNeverDuplicateAnswers` | Подтверждено 27.12 для повторного обмена |
| 14 | Изоляция двух аккаунтов | `SyncTest.accountsStaySeparateOnOneDevice` | Подтверждена 22.12, для кода V4 нет |
| 15 | Перезапуск после потери соединения | `SyncTest.restartedProcessContinuesInterruptedExchange`, `SessionNetworkTest` | Нет |
| 16 | Истечение токена | `SessionNetworkTest`, `SessionTest.rejectedRefreshClearsSession` | Обновление токена подтверждено 27.12 |
| 17 | Частичный сбой обмена | `SyncTest.refusedSettingsDoNotBlockLearningData` | Нет |
| 18 | Продолжение после прерывания | `SyncTest.cancellationAndParallelCallsAreSafe` | Нет |
| 19 | Смена аккаунта во время запроса | `SessionTest.lateResponseCannotFollowOwnerSwitch`, `SyncTest.signingOutStopsExchange` | Нет |
| 20 | Настройки на новом устройстве | `PreferenceSyncTest`, `CloudPreferencesTest` | Нет, нужна миграция 008 |

Словарь проверяют `DictionaryTest` и `DictionaryRemoteSourceTest`: шесть языков, коды 400, 404, 408, 429,
500, 502, 503, 504, обрыв, таймаут, отмена, пустой ответ и неверный JSON. MyMemory и dictionaryapi.dev
дополнительно проверены настоящими запросами 27.12.

## Проверка реального проекта

Нужны два отдельных тестовых аккаунта с подтверждённой почтой и запущенный эмулятор. Личный аккаунт
не подходит: занятия, ответы и XP остаются в истории, а предпочтения меняются. Тестовые слова удаляются.

```powershell
powershell -ExecutionPolicy Bypass -File .\supabase\tests\run_live.ps1
```

Скрипт спрашивает почту и пароль каждого аккаунта в окне со скрытым вводом. Пароли не сохраняются на
компьютере и не попадают в аргументы команд, Gradle, журналы и Git. На эмуляторе они лежат в закрытом
каталоге отдельной тестовой установки, пока тест их не прочитает. В конце установка удаляется.
Обычное приложение Lexi не затрагивается.

| Тест `LiveCloudTest` | Что проверяет |
| --- | --- |
| `firstEmulatorSaves`, `secondEmulatorRestores` | Один аккаунт на двух эмуляторах |
| `progressAndAwardsReachSecondDeviceOnce` | Слова, XP, серия и награды без дублей |
| `preferencesReachSecondDevice` | Маскот, тема, цели. Пропускается до миграции 008 |
| `rlsSeparatesTwoAccounts` | Чтение и запись чужих строк токеном другого аккаунта |
| `accountSwitchOnOneDeviceKeepsDataSeparate` | Смена аккаунта на одном устройстве |
| `expiredTokenIsReplacedOnce` | Обновление токена |
| `offlineLessonIsSentAfterReconnect` | Занятие при отключённой сети и отправка после подключения |
| `simultaneousEditsAreKeptAsConflict` | Правка одного слова на двух устройствах |
| `forgedTokenReadsNothing`, `unknownAccountIsRefusedWithoutSession`, `lostNetworkIsReportedAsOffline` | Без аккаунтов |

По умолчанию используется один эмулятор: между первым и вторым устройством данные тестовой установки
очищаются. Для двух эмуляторов: `-Serial emulator-5554,emulator-5556`. Регистрацию, код из письма и
восстановление пароля нужно пройти вручную. Награды за упражнения в облако не передаются.

SQL-тесты выполняет `supabase/tests/run_local.py` в одноразовом PostgreSQL, в CI он запускается при
каждом push. На машине разработчика PostgreSQL нет, поэтому миграции 008 и 009 и их тесты
локально не запускались. Перед применением нужен зелёный CI.
