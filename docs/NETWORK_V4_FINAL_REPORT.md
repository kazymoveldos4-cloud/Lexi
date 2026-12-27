# Lexi · Сеть V4 · Итоговый отчёт · 27.12.2026

Ветка `feature/network-v4`, основа `feature/repository` (`f207329`). Схема Room, DAO,
публичные контракты `:domain`, навигация и оформление не менялись.

**Обмен данными одного аккаунта между устройствами проверен 27.12 в реальном проекте Supabase.
Изоляция двух аккаунтов кодом V4 ещё не проверена. Миграции 008 и 009 не применены.**

## Статус этапов

| Этап | Статус | Что осталось |
| --- | --- | --- |
| 8.1 Аудит | Готов | |
| 8.2 Авторизация и повторы | Готов | A4: выход без сети не отзывает сессию на сервере |
| 8.3 Предпочтения | Код готов | Применить миграцию 008 |
| 8.4 Прогресс | Частично | Упражнения и блокнот ошибок не передаются |
| 8.5 Словарь | Готов | Сообщение о частичном результате требует согласования UI |
| 8.6 Безопасность | Код готов | Применить миграцию 009, выполнить `rls_audit.sql` |
| 8.7 Проверки | Частично | Второй аккаунт, миграция 008, регистрация вручную |

**Этап 8 открыт** до успешной проверки с настоящим Supabase.

## Не проверено

| Функция | Чем проверена сейчас | Что нужно |
| --- | --- | --- |
| Два эмулятора одновременно | Один эмулятор с очисткой данных между устройствами | Второй эмулятор |
| Изоляция двух аккаунтов кодом V4 | Модель облака, проверка API 22.12 | Второй аккаунт: его вход сервер отклонил |
| Маскот, тема, цели в облаке | JVM и DataStore | Миграция 008 и аккаунт |
| Регистрация, код из письма, восстановление пароля | MockWebServer и JVM | Ручная проверка с почтой |
| Миграции 008, 009, откат и SQL-проверки | Чтение SQL | Зелёный CI |

## Архитектура

```mermaid
flowchart TB
    subgraph app[":app"]
        VM[ViewModel] --> Domain[Контракты domain]
        Hilt[Hilt]
    end
    subgraph repository[":data:repository"]
        Offline[Offline-репозитории]
        Engine[SyncRunner, OfflineSyncRepository, PreferenceSync]
        Session[SessionManager]
        Lookup[DictionaryRemoteSource]
    end
    subgraph network[":data:network"]
        Rest[RemoteClient, SupabaseTransport]
        Auth[SupabaseAuth]
        Retry[NetworkExecutor, RetryPolicy]
    end
    Domain --> Offline
    Offline --> Room[(Room)]
    Engine --> Room
    Engine --> Rest
    Session --> Auth
    Domain --> Lookup
    Rest --> Retry
    Auth --> Retry
    Retry --> Supabase[(Supabase Auth, PostgREST, RPC)]
    Lookup --> Words[MyMemory и Free Dictionary]
```

Порядок обмена, правила слияния и расписание описаны в [CLOUD_SYNC.md](CLOUD_SYNC.md).

## Room и Supabase

| Данные | Room или DataStore | Supabase | Направление |
| --- | --- | --- | --- |
| Профиль | `user_profiles` | `user_profiles` | В обе стороны |
| Настройки | `user_settings` | `user_settings` | В обе стороны |
| Слова | `words` | `words` | В обе стороны, удаление через `deleted_at` |
| Занятия | `learning_sessions` | `learning_sessions`, `finish_session` | В обе стороны, чужие после завершения |
| Ответы и XP | `review_history` | `commit_review` | В обе стороны, UUID исключает повтор |
| Прогресс слова | `word_progress` | `word_progress` | Каждая сторона вычисляет из ответов |
| Маскот, тема, цели, язык | DataStore | `learning_preferences` | После миграции 008 |
| Упражнения, блокнот ошибок | `exercise_*` | Нет | Не передаются |

XP, серия, статистика и план дня вычисляются из истории и отдельно не хранятся в облаке.

## API

| Сервис | Операции | Документ |
| --- | --- | --- |
| Supabase Auth | signup, verify, resend, token, recover, user, logout | [AUTHENTICATION.md](AUTHENTICATION.md) |
| PostgREST | GET, POST, PATCH только своих строк, две RPC | [REMOTE_DATA_SOURCES.md](REMOTE_DATA_SOURCES.md) |
| MyMemory | Перевод шести языков на казахский | [DICTIONARY_API.md](DICTIONARY_API.md) |
| Free Dictionary | Определения, транскрипция и аудио для английского | [DICTIONARY_API.md](DICTIONARY_API.md) |

## Ошибки, повторы и сессия

* До двух повторов с растущей случайной паузой и общим пределом времени. `Retry-After` учитывается.
* Автоматически повторяются GET и идемпотентные `commit_review` и `finish_session`. Вход,
  регистрация и создание записей не повторяются.
* Сессию удаляет только подтверждённый отказ сервера авторизации. Сбой сети или TLS её сохраняет.
* На 401 от REST токен обновляется один раз и запрос повторяется один раз. 403 сессию не завершает.
* Отмена экрана во время ротации не теряет новую пару токенов.
* Без сети данные доступны 24 часа после последнего подтверждения сервером.
* Ошибка перевода больше не скрывает найденное определение. Перевод в этом случае пуст, а не выдуман.

## Исправленные замечания аудита

| Код | Проблема | Коммит |
| --- | --- | --- |
| A1 | Временный сбой удалял сессию | `5b93245` |
| A2 | Не было реакции на 401 | `5b93245` |
| N1 | Не было безопасных повторов | `5b93245` |
| A3 | Сессия не восстанавливалась после появления сети | `bf55e97` |
| A5 | Токены терялись при отмене | `bf55e97` |
| D1 | Ошибка перевода скрывала определение | `0dffc86` |

## Изменённые файлы

| Место | Файлы |
| --- | --- |
| `:data:network` | `RetryPolicy`, `NetworkExecutor`, `RemoteClient`, `PostgrestApi`, `PreferenceSource`, `AccountSources`, `LearningSources`, `WordSources`, `RemoteSources`, `SupabaseAuth`, `SupabaseTransport` |
| `:data:repository` | `SessionManager`, `AccountRest`, `DictionaryRemoteSource`, пакет `sync` |
| `:app` | `SessionModule`, `DatabaseModule`, `DebugGraph`, `StartupViewModel`, `CloudPreferences` |
| `supabase` | Миграции 008 и 009, `checks/rls_audit.sql`, `tests/preferences.sql`, `tests/run_local.py`, `tests/run_live.ps1` |
| Тесты | `RetryTest`, `SessionNetworkTest`, `PreferenceSyncTest`, `SyncRunnerTest`, `SyncTest`, `CloudPreferencesTest`, `LiveCloudTest`, дополнены `DictionaryTest`, `DictionaryRemoteSourceTest`, `RemoteSourcesTest`, `AuthApiTest`, `NetworkTest` |

Полный список: `git diff --stat f207329..feature/network-v4`.

## Тесты

| Набор | До этапа 8.3 | Сейчас | Результат |
| --- | --- | --- | --- |
| Unit | 301 | 326 | Все прошли |
| Приложение на эмуляторе, API 37 | 61 | 81 | Все прошли |
| Room на эмуляторе | 42 | 42 | Все прошли |
| Реальный Supabase без аккаунта | 0 | 3 | Все прошли |
| Реальный Supabase с аккаунтами | 0 | 9 | 6 прошли, 2 не прошли: UNAUTHORIZED, вероятно отклонён вход второго аккаунта, 1 пропущен без миграции 008 |
| Lint | 0 ошибок, 34 предупреждения | 0 ошибок, 33 предупреждения | |

`assembleDebug` и `git diff --check` прошли. В одном прогоне вместе со сборкой и lint тест
`LearningUiTest.reducedMotionAndCardIdentity` не дождался закрытия экрана на загруженной машине. В отдельном
прогоне набор прошёл полностью. Файл теста и проверяемый экран в этой ветке не менялись.

Сценарии и способ проверки перечислены в [NETWORK_V4_TESTING.md](NETWORK_V4_TESTING.md).

## Реальный проект Supabase

| Проверка | Результат |
| --- | --- |
| Доступность Auth, подтверждение почты включено, анонимный вход выключен | Подтверждено |
| Чтение шести таблиц и `finish_session` без входа | Отказ 42501 |
| Схема `lexi_private` | Не опубликована |
| Поддельный токен, неверный refresh token, неизвестный аккаунт | Отказ, сессия не создаётся |
| Изоляция двух владельцев | Подтверждена 22.12 на этапе 3.7, для кода V4 не повторялась |
| Отключение сети на эмуляторе | Offline, после подключения запросы проходят |
| Вход, обмен и восстановление данных одного аккаунта | Подтверждены |
| Занятие без сети, отправка после подключения | Подтверждены, XP начислен один раз |
| Обновление токена, конфликт правок слова | Подтверждены |
| Регистрация и восстановление пароля кодом V4 | Не проверялись |

Проверки 27.12 не создавали аккаунтов. В тестовом аккаунте остались занятия и история ответов, тестовые слова
помечены удалёнными. Безопасность подробно описана в
[ACCOUNT_SECURITY.md](ACCOUNT_SECURITY.md).

## SQL

| Файл | Назначение | Состояние |
| --- | --- | --- |
| `20261227000800_learning_preferences.sql` | Таблица предпочтений, RLS, ревизия | Подготовлена, [согласование и откат](MIGRATION_008_REVIEW.md) |
| `rollback/20261227000800_learning_preferences.sql` | Скрывает таблицу без удаления данных | Подготовлен |
| `checks/learning_preferences.sql` | Состояние до и после миграции 008 | Для SQL Editor |
| `20261227000900_default_privileges.sql` | Новые таблицы без клиентских прав по умолчанию | Подготовлена |
| `checks/rls_audit.sql` | Чтение метаданных прав | Для SQL Editor |

Файлы не запускались локально: PostgreSQL на машине разработчика нет. `run_local.py` проверяет их в CI.
Применять после зелёного CI и согласия архитектора, сначала 008, затем 009.

## Требования к локальной базе

M1–M4 обязательны для точного совпадения устройств, O1–O5 можно отложить. Сигнатуры и тесты описаны в
[NETWORK_V4_DATABASE_CONTRACT.md](NETWORK_V4_DATABASE_CONTRACT.md).

## Ограничения

* Ответ старше уже принятого для этого слова сервер отклоняет. XP на устройствах может различаться.
* Обмен идёт только при открытом приложении. Курсор хранится в памяти, после запуска история читается заново.
* Упражнения и блокнот ошибок не передаются. «Мерген» и «Қателер шебері» на новом устройстве начинаются заново.
* Экрана для выбора версии при конфликте слова нет.
* Бесплатные API словаря не гарантируют доступность и точность. У MyMemory есть суточная квота.

## Рекомендации

1. Архитектору: проверить CI, применить 008 и 009, выполнить `rls_audit.sql`.
2. Проверить обмен на двух тестовых аккаунтах через `supabase/tests/run_live.ps1` и пройти регистрацию вручную.
3. Database Developer: реализовать M1–M4.
4. Согласовать экран конфликта слова и сообщение о частичном результате словаря.
5. После M1–M4 добавить фоновый обмен через WorkManager.

## Коммиты

| Коммит | Сообщение |
| --- | --- |
| `a7dd727` | docs(network): audit V4 network architecture and synchronization |
| `5b93245` | fix(auth): preserve sessions on transient failures and bound request retries |
| `bf55e97` | fix(auth): resume stored sessions and keep rotated tokens after cancellation |
| `8ba3216` | feat(sync): synchronize personalized user preferences |
| `70178f8` | feat(sync): synchronize V4 learning progress |
| `0dffc86` | fix(network): improve multilingual dictionary reliability |
| `1c99a5b` | fix(security): harden network and account isolation |
| `4a7bc65` | test(network): verify offline and multi-device synchronization |
| `e024e55` | docs(network): complete V4 network integration report |
| `46c05f2` | docs(database): prepare learning preferences review and rollback |
| `65c5069` | perf(network): reuse recent dictionary replies |
| `4c301f5` | test(database): include learning preferences in the access audit |
| `fba219a` | test(network): name the account refused at sign-in |

Отчёт обновляется отдельными коммитами `docs`.
