# Lexi · Настройка Supabase 3.3

## Dashboard

1. Создайте отдельный проект разработки через [Dashboard](https://supabase.com/dashboard). Выберите регион и сохраните пароль БД только в менеджере секретов администратора. Дождитесь готовности проекта. Не применяйте начальную схему поверх одноимённых рабочих таблиц.
2. В настройках Data API включите API для public. Отключите автоматическое предоставление доступа новым таблицам, если переключатель доступен. Не добавляйте auth и lexi_private в Exposed schemas. В Authentication → Providers оставьте анонимный вход выключенным.
3. Перед применением проверьте `select lower('СУ') = 'су';`. Если результат false, выберите базу с поддержкой Unicode или подготовьте отдельный индекс с явной ICU-локалью. В SQL Editor → New query выполните из корня репозитория содержимое каждого из четырёх файлов по отдельности в указанном порядке. Не выполняйте файлы из tests. При ошибке остановитесь и проверьте результат транзакции. Не редактируйте уже применённые миграции, используйте новый файл.
   - `supabase/migrations/20261220000100_schema.sql`
   - `supabase/migrations/20261220000200_integrity.sql`
   - `supabase/migrations/20261220000300_revisions.sql`
   - `supabase/migrations/20261220000400_rls.sql`
4. Проверьте запросами ниже шесть публичных таблиц и закрытый счётчик. В Table Editor убедитесь, что RLS включён. Результаты от имени владельца в SQL Editor не доказывают изоляцию клиентов. Отдельно проверьте PostgREST с двумя тестовыми сессиями, когда появится Auth.
5. В Connect скопируйте Project URL и publishable key (также в Settings → API Keys). В существующий корневой local.properties добавьте две строки из local.properties.example, сохранив sdk.dir. Укажите SUPABASE_URL в виде https://<20-символьный-ref>.supabase.co и SUPABASE_PUBLISHABLE_KEY с префиксом sb_publishable_ без кавычек. Синхронизируйте Gradle и выполните `.\gradlew.bat assembleDebug --max-workers=2`. Без обеих настроек облако выключено. Одна настройка без второй или неверный формат останавливают сборку.

```sql
select n.nspname, c.relname, c.relrowsecurity
from pg_class c join pg_namespace n on n.oid=c.relnamespace
where c.relkind='r' and n.nspname in ('public','lexi_private');
select tablename, cmd, roles, qual, with_check from pg_policies where schemaname='public';
select table_name, column_name, privilege_type from information_schema.column_privileges
where table_schema='public' and grantee in ('anon','authenticated') order by 1,2,3;
```

SQL Editor не регистрирует файлы как применённые в истории CLI. Вести журнал версий отдельно. Перед переходом на CLI сверить историю и схему, не применять начальные файлы повторно.

## Android

[PostgREST](https://supabase.com/docs/guides/api) доступен через существующий Retrofit и Kotlin Serialization. [Kotlin SDK](https://supabase.com/docs/guides/getting-started/quickstarts/kotlin) даёт управление сессиями, но потребовал бы Ktor и ещё один стек. SupabaseTransport создаёт собственный OkHttpClient, без cookie, редиректов и повторов при разрыве. Разрешён только GET на /rest/v1/ своего HTTPS-проекта. Клиент не используется словарём. Endpoint и сессии пока отсутствуют.

[Publishable key](https://supabase.com/docs/guides/getting-started/api-keys) виден в APK и идентифицирует приложение. Без JWT пользовательские строки недоступны. Не помещать service_role, secret key, пароль БД или JWT в настройки сборки. Следующий этап должен добавить проверенный JWT только к запросам проекта, защиту refresh token через Android Keystore, сериализацию обновления сессии и отмену при logout. Токены не сохраняются в Room.

## Локальная проверка

Нужны Python 3 и PostgreSQL 15+ с ICU, initdb, pg_ctl и psql. Из корня в PowerShell:

```powershell
$env:PG_BIN = 'C:\Program Files\PostgreSQL\19\bin'
python -u supabase/tests/run_local.py
```

Сценарий создаёт одноразовый кластер на 127.0.0.1, применяет SQL и проверяет две параллельные транзакции. Только в нём создаются имитации auth.users, auth.uid(), auth.jwt() и ролей. Это не проверка облачной версии PostgreSQL, подписей JWT, реального Supabase Auth или PostgREST.

Справка по [миграциям](https://supabase.com/docs/guides/deployment/database-migrations), [защите API](https://supabase.com/docs/guides/api/securing-your-api) и [Auth](https://supabase.com/docs/guides/auth).

Проверено на PostgreSQL 19.0 (Windows, ICU und). Все четыре миграции применены на чистом кластере. Проверены FK, CHECK, дубликаты и soft delete, RLS, запреты записи, изоляция пользователей, повтор event UUID, вычисление XP и порядок двух конкурентных записей (12, 13). См. [схему и план RPC](CLOUD_DATABASE_SCHEMA.md).

## Проверка облака · 20.12.2026

Владелец сообщил о применении 4 миграций через Dashboard. На клиенте проверены формат hosted HTTPS URL и publishable key, исключение local.properties из Git и совпадение обоих значений с Debug APK без их публикации. Сборки :app:assembleDebug и :app:assembleDebugAndroidTest успешны. Повторно выполнены 36/36 JVM-тестов :data:network, включая запрет передачи ключа клиентам словаря и перевода. В этом прогоне ADB не обнаружил устройства. Предыдущие Android-тесты относятся к локальной конфигурации.

Только GET без пользовательского JWT. Через SupabaseTransport на JVM и независимый HTTPS-клиент запросы к каждой из шести таблиц с limit=0 дали 401 / 42501 (permission denied for table). Это отказ в правах, а не вывод из пустой выборки. Без ключа words вернул 401 от шлюза. Для /rest/v1/ OpenAPI получен 401. Для owner_clock с Accept-Profile: lexi_private получен 406 / PGRST106, через public — 404 / PGRST205. Серверные права записи, исходный текст политик и фактическое применение каждого SQL-файла этими ответами не подтверждаются. Облачных записей и запуска локальных SQL-фикстур не было.

В [описании схемы](CLOUD_DATABASE_SCHEMA.md#cloud-audit) приведена проверка метаданных для Dashboard. Не повторяйте начальные миграции на созданном проекте.
