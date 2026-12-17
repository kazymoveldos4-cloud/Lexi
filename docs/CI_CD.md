# Lexi · GitHub Actions

[Android CI](../.github/workflows/android-ci.yml) запускается для push в main, develop и feature/**, для PR с целью main или develop, а также вручную через workflow_dispatch после появления workflow в основной ветке. Публикации в магазин, деплоя и подписи release нет.

## Job verify

1. GitHub-hosted ubuntu-24.04, лимит 45 минут. Новый запуск на том же ref отменяет предыдущий. У GITHUB_TOKEN только contents: read, checkout не сохраняет учётные данные. PR выполняется через pull_request без передачи секретов.
2. setup-java устанавливает Temurin 25. Версия соответствует toolchainVersion из gradle/gradle-daemon-jvm.properties. Точная patch-версия может отличаться от Windows. В [образе Ubuntu](https://github.com/actions/runner-images/blob/main/images/ubuntu/Ubuntu2404-Readme.md) проверены JDK 25, Android CLI, platforms;android-37.0 и build-tools;36.0.0. Workflow проверяет android.jar и aapt2, при необходимости вызывает sdkmanager. Если SDK или лицензии недоступны, проверка завершится ошибкой.
3. setup-gradle проверяет Wrapper и управляет кешем Gradle. Запись разрешена только при push в main и develop. Ветки feature и PR читают доступный кеш. Для Linux задан LF для gradlew и выполняется chmod +x. Используется регистр путей Git, без local.properties из Windows.
4. Сравнить SHA-256 wrapper JAR с эталоном в workflow. ZIP проверяет сам Wrapper через distributionSha256Sum. При изменении версии обновить JAR, скрипты, обе контрольные суммы и сверить их с [Gradle](https://gradle.org/release-checksums/). Для обновления Actions проверить commit тега и action.yml, затем изменить SHA и комментарий версии одним PR.
5. Задача projects проверяет конфигурацию. Отчёт releaseRuntimeClasspath должен разрешиться без FAILED и без com.squareup.leakcanary. Далее общий вызов запускает testDebugUnitTest, test, lintDebug, assembleDebug и assembleDebugAndroidTest. Опция --continue даёт независимым задачам завершиться при сбое и сохраняет ненулевой код Gradle. Эмулятора в job нет.

## Артефакты

Откройте Actions → Android CI, выберите запуск по SHA и перейдите к Artifacts. Скачайте архив lexi-debug, распакуйте app-debug.apk. Не устанавливайте непроверенные APK из чужих PR. Ключ debug на runner может отличаться от локального. При несовпадении подписи используйте отдельный тестовый профиль или эмулятор. Не удаляйте пользовательскую установку.

| Имя | Содержимое | Когда |
| --- | --- | --- |
| unit-reports | JUnit XML, HTML и статические CSS/JS отчётов | Даже при ошибке, если файлы созданы |
| lint-reports | HTML, XML, TXT и SARIF lintDebug | Даже при ошибке, если файлы созданы |
| lexi-debug | Debug APK приложения | После успеха |
| lexi-android-test | APK инструментальных тестов app | После успеха |

Срок хранения 14 дней в пределах политики репозитория. Не включать в отчёты идентификаторы реальных пользователей, токены, дампы памяти, заголовки HTTP или тела ответов. Не расширять пути выгрузки на весь workspace или build.

## Проверка изменений

Локально выполнить actionlint .github/workflows/android-ci.yml и команды из [QA](QUALITY_ASSURANCE.md). После первого push проверить verify на реальном Linux runner, открыть отчёты, убедиться в наличии APK и проверить восстановление кеша на повторном запуске. Только затем согласовать обязательную проверку в правилах веток. Локальная проверка синтаксиса не доказывает работоспособность удалённого CI.
