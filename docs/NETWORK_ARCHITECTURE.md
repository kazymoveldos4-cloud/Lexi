# Lexi · Сетевой слой 3.1

## Границы и зависимости

:data:network остаётся Kotlin JVM с bytecode 11. Из проектных модулей ему нужны :core:common и :core:model. :app собирает граф, :data:repository в будущем свяжет API с существующими контрактами Domain. Android Context и Room в сетевом модуле отсутствуют.

[Retrofit 3.0.0](https://github.com/square/retrofit/releases/tag/3.0.0) использует OkHttp 4.12.0. Конвертер converter-kotlinx-serialization взят из того же релиза. Минимумы [Retrofit](https://github.com/square/retrofit) и [OkHttp](https://github.com/square/okhttp/blob/parent-4.12.0/README.md) допускают Java 8 и Android API 21. Цели проекта JVM 11 и API 26 выше этих минимумов. [kotlinx.serialization JSON 1.9.0](https://github.com/Kotlin/kotlinx.serialization/releases/tag/v1.9.0) согласован с существующим core 1.9.0 и Kotlin 2.2.10. Coroutines 1.9.0 и JUnit 4.13.2 сохранены. MockWebServer и okhttp-tls 4.12.0 доступны только тестам.

В Stage 3.6 добавлены [авторизованные источники PostgREST](REMOTE_DATA_SOURCES.md).

## Использование

NetworkModule в SingletonComponent предоставляет Json, @PublicApi OkHttpClient, RetrofitFactory и NetworkExecutor. DebugGraph запрашивает все четыре привязки. Создавать один сервис для каждого доверенного базового URL при подключении провайдера. Повторно использовать клиент и его пул соединений. В configuration находятся Timeouts и networkJson, в client обе фабрики, в interceptor политика PublicPolicy, в error исполнитель запросов. Пакеты api, dto и mapper зарезервированы по назначению для конкретных контрактов Stage 3.2. Пустые классы и production endpoints не создавались.

RetrofitFactory.create принимает HTTPS URL с завершающим слешем без логина, пароля, query и fragment. Абсолютная подмена протокола, хоста или порта запрещена. Базовый URL задаёт приложение, его нельзя получать из пользовательского ввода. Таймауты подключения, чтения, записи и вызова по умолчанию составляют 10, 15, 15 и 25 секунд. Они задаются положительными значениями в миллисекундах. Редиректы и retryOnConnectionFailure отключены. Тела изменяющих запросов помечены one-shot для защиты от повторной отправки, включая 503 с Retry-After 0.

Сервис объявляет suspend-методы с Response<T>. Вызывать их внутри NetworkExecutor.execute. Для успешного ответа с телом ожидается application/json либо application/*+json. Неизвестные поля игнорируются. Для необязательного nullable-поля явно задать значение по умолчанию null. Отсутствие обязательного поля, неверный тип, пустое тело и повреждённый JSON дают ValidationError("response", INVALID_FORMAT). Исполнитель предназначен для обязательного JSON, контракт без тела потребует отдельной обработки.

| Результат | AppResult |
| --- | --- |
| Валидный JSON, в том числе пустая коллекция | Success, смысл пустого поиска определит адаптер |
| 401 / 403 | UNAUTHORIZED / FORBIDDEN |
| 404 / 408 / 429 | NotFound / Timeout / RateLimited |
| 400, 409 и прочие 4xx | OtherHttp с кодом, без предположений о синхронизации |
| 5xx | Server с кодом |
| Таймаут, DNS, соединение и прочие ошибки ввода-вывода | Timeout для InterruptedIOException, иначе Offline |
| TLS, запрещённый запрос или неподдерживаемый HTTP-статус | UnknownError |
| Отмена | CancellationException распространяется |

HTTP-коды обрабатывает classifyHttpError из :core:common. Существующие типы ограничивают точность классификации TLS и транспорта. Текст исключения и тело ошибки не возвращаются. Не преобразовывать сетевой сбой в NoResult.

## Безопасность и проверки

В манифесте добавлен INTERNET. Политика cleartext запрещает незашифрованный транспорт. Используются системные проверки сертификата и имени узла. Клиент не сохраняет cookie, не логирует тела и блокирует известные заголовки и query-параметры с учётными данными. Фильтр имён не анализирует тела и не заменяет проверку контракта провайдера. Не передавать секреты через публичный клиент. Для Supabase потребуется отдельная квалифицированная привязка с собственным доверенным origin и сессией. Никогда не помещать service_role в приложение.

Для проверки выполнить `.\gradlew.bat :data:network:build --max-workers=2`. 17 JVM-тестов проверяют локальные HTTPS-ответы, ошибки, отмену активного запроса, повторное использование соединения, изоляцию и запрет повторного POST. MockWebServer слушает 127.0.0.1. Временный сертификат доверен только клиенту теста. Реальные Dictionary, Translation и Supabase не вызываются.
