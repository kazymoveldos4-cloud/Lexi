# Lexi · Требования сети к локальной базе V4

Документ для Database Developer. Ни одно из изменений ниже ещё не внесено. Текущая
[синхронизация](CLOUD_SYNC.md) работает через существующие методы и имеет перечисленные здесь
ограничения.

## Уже используется

| Метод | Назначение |
| --- | --- |
| `LocalSync.batch` | Очередь PENDING, до 100 строк каждого вида |
| `LocalSync.acknowledge` | SYNCED только для версии с тем же `updated_at` |
| `DatabaseTransactions.saveWord` | Вставка и правка слова из облака |
| `DatabaseTransactions.commitReview` | Повтор ответа из облачной истории |
| `LocalStorage.start`, `finish`, `softDelete` | Восстановление занятия и удаление слова |
| `LocalStorage.rename`, `updateGoal`, `updateZone`, `updateReminder`, `updateTranslationLanguage` | Применение профиля и настроек |
| `LocalStorage.event`, `progress`, `active` | Поиск дубликатов и открытого занятия |

Несколько вызовов объединяются в одну транзакцию через `LexiDatabase.withTransaction` в `:app`.
Важное следствие: ошибка вложенной операции откатывает всю внешнюю транзакцию.

## Обязательные изменения

Без них обмен работает, но данные двух устройств могут разойтись.

### M1. Вставка пропущенного ответа

Ответ с другого устройства может быть старше локального ответа по тому же слову.
`commitReview` его отклоняет, поэтому XP и статистика расходятся.

```kotlin
suspend fun applyRemoteReview(
    owner: UUID,
    event: ReviewHistory,       // syncStatus = SYNCED
    progress: WordProgress?,    // состояние сервера после последнего ответа
): AppResult<Boolean>           // false, если UUID уже есть с теми же данными
```

В одной транзакции:

1. Найти событие по `(user_id, id)`. Те же слово, занятие, оценка и время дают `false`,
   другие данные дают `SyncError.CONFLICT`.
2. Вставить событие со статусом SYNCED. Разрешить занятие с `ended_at` и слово с `deleted_at`.
3. Если по слову нет локальных ответов PENDING, записать `progress`. Иначе пересчитать
   прогресс по всей истории слова в порядке `reviewed_at, id`.

### M2. Запись облачной строки

```kotlin
suspend fun applyRemote(owner: UUID, row: SyncRow, revision: Long): AppResult<ApplyResult>

enum class ApplyResult { APPLIED, UNCHANGED, KEPT_LOCAL }
```

* Вид строки: профиль, настройки, слово, занятие, включая удалённые и открытые занятия.
* Локальная строка PENDING не меняется, результат `KEPT_LOCAL`.
* Ревизия не больше сохранённой: `UNCHANGED`.
* Иначе строка записывается целиком со статусом SYNCED и ревизией, `APPLIED`.
* `created_at`, `updated_at`, `deleted_at` принимаются из облака, `normalized_*` и `active_key`
  вычисляются локально.

### M3. Ревизия сервера

Столбец `server_revision INTEGER NOT NULL DEFAULT 0` в `user_profiles`, `user_settings`,
`words`, `word_progress`, `learning_sessions`, `review_history`. Ноль означает, что строка
ещё не подтверждена.

```kotlin
suspend fun acknowledge(
    owner: UUID, kind: RecordKind, id: UUID, expectedAt: Instant, revision: Long,
): AppResult<Unit>
```

Ревизия позволяет точно узнать, менялось ли слово на другом устройстве, вместо сравнения часов.
Прежний `acknowledge` можно оставить для совместимости.

### M4. Снятие конфликта

```kotlin
suspend fun resolve(owner: UUID, kind: RecordKind, id: UUID, revision: Long): AppResult<Unit>
```

Переводит CONFLICT в PENDING и записывает ревизию, с которой пользователь согласился. Без этого
статус CONFLICT навсегда блокирует правку и удаление, поэтому сеть его сейчас не ставит.

## Можно отложить

| Код | Изменение | Что даёт |
| --- | --- | --- |
| O1 | Таблица `sync_cursors(user_id, kind, revision)`, ключ `(user_id, kind)`. Курсор сохраняется в одной транзакции с применённой страницей | Чтение только новых записей после перезапуска |
| O2 | `pending` с продолжением от `(updated_at, id)` и `countPending(owner)` | Строка, которую сервер отклоняет, не занимает место в очереди |
| O3 | Не возвращать в очередь нулевой `word_progress` | Точный список неотправленного |
| O4 | `updated_at`, `deleted_at`, `sync_status`, `server_revision` в `exercise_sessions`, `exercise_questions`, `exercise_attempts` | Обмен упражнениями и блокнотом ошибок |
| O5 | `mergeWords(owner, from, to)`: перенос ответов и вопросов на другое слово, пересчёт прогресса | Объединение слова, добавленного на двух устройствах |

Для O4 также нужны облачные таблицы. Поле `epoch` относится к входу на одном устройстве и
передаваться не должно. Восстановленные занятия должны храниться завершёнными.

## Ограничения и индексы

* Все запросы содержат `user_id`. Чужой UUID возвращает `FORBIDDEN` или `NoResult`.
* `CHECK` в Room не описывается аннотациями, поэтому `server_revision >= 0` проверяет код записи.
* Индекс `(user_id, sync_status, updated_at, id)` нужен для O2, если его нет у таблицы.
* Первичный ключ `sync_cursors` закрывает поиск курсора.
* Уникальность `(user_id, id)` событий сохраняется, она защищает от повторного XP.

## Миграция Room

Переход аддитивный: `ALTER TABLE … ADD COLUMN … DEFAULT 0` и новые таблицы. Destructive
migration не использовать. Существующие строки остаются PENDING или SYNCED. При ревизии 0
сеть один раз сверяет строку с облаком.

## Проверки

1. Ответ старше последнего локального: XP суммируется один раз, прогресс пересчитан.
2. Повтор того же события и ошибка посередине транзакции не меняют данные.
3. Облачная строка не затирает PENDING и применяется к SYNCED.
4. Устаревшая ревизия игнорируется.
5. Два владельца с одинаковыми UUID слов не пересекаются.
6. Миграция с текущей версии сохраняет строки, статусы и достижения.

После появления M1–M4 изменения со стороны сети ограничатся `SyncExchange.kt` и `RestCloud`.
