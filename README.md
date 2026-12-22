# Lexi

Android-приложение для изучения слов с интерфейсом на казахском языке. Минимальная версия Android — API 26. Работают локальный выбор языка и стартовая навигация. Работает Supabase Auth. [Результаты Stage 3 и передача следующему этапу](docs/NETWORK_FINAL_REPORT.md).

Stage 2.7 · 156/156 тестов прошли, включая 46 на Samsung Galaxy A56 (Android 17). Проверка памяти остаётся отдельной задачей. [Отчёт по Room v1 и Android-тестированию](docs/DATABASE_FINAL_REPORT.md)

## Локальный запуск

Откройте корень в Android Studio. Установите JDK 25, платформу Android SDK 37.0 и Build Tools 36.0.0. Задайте ANDROID_HOME или локальный sdk.dir через Android Studio. Запускайте модуль app. Для проверки в PowerShell выполните

~~~powershell
.\gradlew.bat projects --max-workers=2
.\gradlew.bat testDebugUnitTest test lintDebug assembleDebug assembleDebugAndroidTest --max-workers=2
~~~

Debug APK находится в app/build/outputs/apk/debug/app-debug.apk. В нём включён LeakCanary. Используйте только тестовые данные.

## Документация

- [Архитектура](docs/ARCHITECTURE.md), [данные](docs/DATA_CONTRACTS.md), [domain](docs/DOMAIN_CONTRACTS.md) и [DI](docs/DEPENDENCY_INJECTION.md)
- [Presentation](docs/PRESENTATION_ARCHITECTURE.md) и [навигация](docs/NAVIGATION_ARCHITECTURE.md)
- [Работа в команде](docs/TEAM_WORKFLOW.md), [проверки](docs/QUALITY_ASSURANCE.md), [GitHub Actions](docs/CI_CD.md) и [безопасность](docs/SECURITY_CHECKLIST.md)

## Передача команде

[Владельцы](docs/MODULE_OWNERSHIP.md) · [UI/UX](docs/handover/UI_UX.md) · [Database](docs/handover/DATABASE.md) · [Network](docs/handover/NETWORK.md) · [Интеграция](docs/INTEGRATION_PLAN.md) · [Защита](docs/ACADEMIC_CHECKLIST.md)
