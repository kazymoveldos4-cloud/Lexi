# Lexi · Облачная схема 3.3

```mermaid
erDiagram
    AUTH_USERS ||--o| USER_PROFILES : profile
    AUTH_USERS ||--o| USER_SETTINGS : settings
    AUTH_USERS ||--o{ WORDS : owns
    AUTH_USERS ||--o{ LEARNING_SESSIONS : starts
    WORDS ||--o| WORD_PROGRESS : progress
    WORDS ||--o{ REVIEW_HISTORY : word
    LEARNING_SESSIONS ||--o{ REVIEW_HISTORY : session
    AUTH_USERS ||--o| OWNER_CLOCK : revisions
```

| Room v1 | PostgreSQL | Ключ и смысл |
| --- | --- | --- |
| users | auth.users | id UUID от Supabase Auth. Локальная запись не удостоверяет сессию. Публичной копии и паролей нет |
| user_profiles | public.user_profiles | user_id, непустое имя |
| user_settings | public.user_settings | user_id, зона PostgreSQL, положительная цель, напоминание и язык |
| words | public.words | user_id + id, языковая пара, исходный текст, перевод и опциональные поля |
| learning_sessions | public.learning_sessions | user_id + id, язык, started_at и ended_at |
| word_progress | public.word_progress | user_id + word_id, счётчики, mastery, расписание |
| review_history | public.review_history | user_id + id события, ссылки на слово и сессию с тем же владельцем, rating и вычисленный XP |

FK с RESTRICT сохраняют историю. Удаление аккаунта потребует отдельной доверенной процедуры. Удаление слова задаёт deleted_at серверным временем, оставляет запись для обмена и освобождает активный уникальный ключ владельца, языков и пары текстов. Восстановление через UPDATE запрещено. Ключи вычисляются trim по пробельным символам и lower в индексе. Перед запуском проверить Unicode-локаль базы, пограничные случаи Kotlin lowercase и размер индексируемых слов. Локальные active_key и SyncStatus не передаются. Индексы покрывают очередь, историю по периоду, слову, сессии и изменения каждой таблицы.

UUID остаётся uuid, коды и перечисления хранятся как text с CHECK, Int как integer, ревизии и микросекунды Duration как bigint. TIMESTAMPTZ хранит момент с микросекундной точностью, TIME(6) — настенное время, zone_id — имя зоны. При обмене округление вниз до микросекунд не должно переписывать локальный наносекундный маркер. Непредставимые даты и длительности отклонять до отправки. DailyStats вычислять из неудалённых событий за полуоткрытые границы дня в ZoneId, SUM(earned_xp) возвращает bigint. DATE нужен для проекции дня. Отдельного счётчика XP нет.

## Права

[RLS](https://supabase.com/docs/guides/database/postgres/row-level-security) включён в первой транзакции до выдачи прав. anon и анонимные сессии не получают строк. authenticated читает собственные строки, включая tombstones. INSERT ограничен профилем, настройками, словами и открытием сессии. UPDATE допускается для имени, настроек и части полей активного слова. Удаление слова мягкое. Смена владельца, hard delete, запись версий, отметок создания, XP, истории и прогресса закрыты. Завершение сессии требует будущего RPC. Столбцовые права не дают автоматического разрешения на upsert всей модели. Перед включением синхронизации замените безусловные изменения на операции с ожидаемой ревизией.

Единственная SECURITY DEFINER функция lexi_private.stamp работает как триггер с пустым search_path, проверяет владельца и анонимность. Доступ клиента к функции, схеме и таблице счётчика отозван. Владелец миграции должен иметь доступ к собственной таблице счётчиков. Проверить права по умолчанию и реальных ролей в проекте перед публикацией. Аудит политик Stage 3.5 ещё не выполнен.

## Порядок изменений

Для всех шести таблиц BEFORE-триггер повышает bigint в lexi_private.owner_clock по auth.uid(). Изменение строки счётчика удерживает блокировку до commit и откатывается вместе с данными. Следующий писатель того же владельца ждёт, поэтому более поздняя версия не публикуется раньше незавершённой. Другие владельцы независимы. Это курсор состояния, не журнал промежуточных изменений. auth.users ведётся отдельно через Auth.

Будущий pull объединяет шесть выборок владельца через UNION ALL в одном SQL-снимке, фильтрует server_revision > cursor и сортирует по возрастанию до LIMIT. Сохранять курсор последней реально применённой строки атомарно с пакетом в Room. Не перепрыгивать до значения счётчика и не ожидать непрерывности чисел. Хранить tombstones до безопасной очистки. Для групповых RPC сначала блокировать счётчик владельца, затем строки в фиксированном порядке. При deadlock повторять всю транзакцию с тем же ключом. Состояние сервера, бизнес-время ответа и локальная версия ACK независимы. Для произвольных мутаций понадобятся operation_id и квитанция с отпечатком запроса. Сетевой повтор UPDATE пока не идемпотентен.

## Контракт будущего commit_review, без доступного RPC

Вход — event_id, word_id, session_id, rating, reviewed_at и expected_progress_revision (null только для первого ответа). Владелец всегда из проверенного JWT. Сервер не принимает earnedXp или готовый прогресс.

1. Проверить auth.uid(), исключить анонимную сессию, проверить UUID и rating. Сериализовать запись для владельца. Найти квитанцию по (user_id, event_id) до проверки закрытия сессии и текущей версии. Для совпадающих слова, сессии и рейтинга вернуть исходную активную квитанцию без нового XP. Для другой идентичности или tombstone вернуть конфликт.
2. Проверить активное слово, открытую сессию того же владельца и языка, допустимое бизнес-время и точную ожидаемую ревизию прогресса. Не принимать клиентские часы за версию.
3. Применить правила SpacedRepetition на сервере. Одной транзакцией записать историю и прогресс, при ошибке откатить оба. XP вычисляется хранимой колонкой из rating (AGAIN 0, HARD 5, GOOD 10, EASY 15). Вернуть квитанцию с серверными ревизиями. Для повторной выдачи исходной версии прогресса потребуется сохранить её в квитанции перед открытием RPC.
4. До выдачи EXECUTE проверить права, пустой search_path, квалификацию объектов и конкурентные повторы. См. [Database Functions](https://supabase.com/docs/guides/database/functions). Уникальность события сейчас исключает двойную строку, но ещё не реализует возврат квитанции.

<a id="cloud-audit"></a>
## Контроль прав в Dashboard · 20.12.2026

REST без пользовательского JWT вернул 401 / 42501 для всех шести таблиц. lexi_private исключена из выбора схем через REST (406 / PGRST106). Это проверка границы Data API. Для проверки политик и привилегий владелец проекта может выполнить следующие SELECT в SQL Editor. В облаке они пока не выполнялись.

```sql
-- Только метаданные. Выполнить в Dashboard → SQL Editor.
with expected(name) as (values
 ('user_profiles'), ('user_settings'), ('words'), ('word_progress'),
 ('learning_sessions'), ('review_history'))
select e.name, c.oid is not null as present, c.relrowsecurity as rls,
 has_any_column_privilege('anon', c.oid, 'SELECT') as anon_read,
 has_any_column_privilege('anon', c.oid, 'INSERT, UPDATE, REFERENCES')
   or has_table_privilege('anon', c.oid, 'DELETE, TRUNCATE, TRIGGER') as anon_write,
 has_column_privilege('authenticated', c.oid, 'server_revision', 'INSERT, UPDATE')
   as client_revision_write,
 has_any_column_privilege('authenticated', c.oid, 'INSERT, UPDATE')
   as client_any_write
from expected e left join pg_class c
 on c.relnamespace='public'::regnamespace and c.relname=e.name and c.relkind='r'
order by e.name;

select tablename, policyname, roles, cmd, qual, with_check
from pg_policies where schemaname='public' and tablename in
 ('user_profiles','user_settings','words','word_progress','learning_sessions','review_history')
order by tablename, cmd;

select rolname, rolbypassrls,
 has_schema_privilege(rolname, 'lexi_private', 'USAGE') as private_usage,
 has_function_privilege(rolname, 'lexi_private.stamp()', 'EXECUTE') as stamp_execute,
 has_any_column_privilege(rolname, 'lexi_private.owner_clock', 'SELECT, INSERT, UPDATE')
   or has_table_privilege(rolname, 'lexi_private.owner_clock', 'DELETE, TRUNCATE') as clock_access
from pg_roles where rolname in ('anon','authenticated');
```

Ожидаются шесть строк с present и rls = true. anon_read, anon_write и client_revision_write должны быть false. Для word_progress и review_history client_any_write должен быть false. Проверить ограничения остальных столбцов по запросу в SUPABASE_SETUP.md. В политиках проверить роль authenticated, auth.uid(), запрет анонимных сессий, USING и WITH CHECK. В последней выборке все флаги для обеих ролей должны быть false. Реальные JWT и межаккаунтные операции остаются для Stage 3.4–3.5.
