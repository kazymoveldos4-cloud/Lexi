# Lexi Playful Premium V3 · Stage 5.1

Источник — [Figma Lexi](https://www.figma.com/design/KtXxI7iESFJ3s9Fi7RhOSy).
Проверены 01 — Foundations & Components (1:13 и 1:50–1:58) и 02 — Mobile Screens.
Ориентиры V3 — Welcome 13:20, Onboarding 13:23, Authentication 13:26, Home 3:200,
Search 16:20, Dictionary 16:23, Word Details 16:26, Learning 17:20 и 17:22,
Result 17:24, Statistics 3:455, Profile 18:20, Settings 18:21, Collection 19:210.
Экраны используются для сверки компонентов. Полный перенос экранов и персонажей в этот этап не входит.

## Подключение

Зависимость UI-модуля — `implementation(project(":core:designsystem"))`.
Пакет `kz.lexi.core.designsystem`. Корень приложения применяет светлую `LexiTheme`.
Она задаёт Material 3 ColorScheme, Typography и Shapes. Динамическая палитра отключена.
Превью и отдельные Compose-тесты тоже оборачивайте в LexiTheme. Данные, навигация,
строки экрана и состояние приходят от вызывающего кода. В библиотеке нет ViewModel,
репозиториев, Hilt, сети, хранилища или ссылок на feature. Не копируйте HEX в feature.

## Палитра LexiColors

| Токен | Цвет | Назначение |
|---|---|---|
| Ink | #142C23 | text, action, активный прогресс |
| Lime | #D0F478 | selected, вторичная кнопка |
| Canvas | #F7F7F0 | background |
| Peach | #FFAF80 | повторение, сложный ответ |
| Sky | #9BDCF5 | карточка слова, хороший ответ |
| Lilac | #D7C6FA | сводка, обратная сторона |
| Rose | #F5B8CE | errorContainer, повторный ответ |
| Sun | #FBE18C | акцент награды |
| White | #FFFFFF | panel, текст на Ink |
| Muted | #52645A | supporting |

Текст на пастельных фонах — Ink. Ошибка сопровождается текстом и семантикой.
Для disabled используется Ink с прозрачностью 12% и подпись Muted.

## Шрифты

LexiType задаёт размер и межстрочный интервал в sp. Display 40/50 ExtraBold,
Heading 28/36 Bold, Body 16/24 Regular, Caption 12/18 Regular.
Кнопка 18/25 Bold и подпись 14/20 Bold. Все ресурсы поставляются с APK.

Исходники — [Manrope](https://github.com/google/fonts/tree/main/ofl/manrope) и
[Noto Sans](https://github.com/google/fonts/tree/main/ofl/notosans) из Google Fonts.
В Manrope отсутствуют Ә Ғ Қ Ң Ұ и их строчные пары. В локальных статических файлах
Lexi Sans только эти десять знаков дополнены контурами и метриками Noto Sans соответствующего веса.
Остальные знаки, включая Ө Ү Һ І, взяты из Manrope. Производное семейство переименовано.
Оба уведомления SIL OFL 1.1 находятся в res/raw/ofl_manrope.txt и res/raw/ofl_notosans.txt.
Сохраняйте их при распространении. Файлы созданы через fontTools 4.68.0, ось wght
400/700/800, ширина Noto Sans 100, координаты приведены к unitsPerEm Manrope.
При замене проверяйте cmap и Android Paint для «ӘҒҚҢӨҰҮҺІәғқңөұүһі» во всех весах.

SHA-256 исходных файлов до преобразования (каталоги ofl/manrope и ofl/notosans в Google Fonts)

- `Manrope[wght].ttf` — `3AE11C49DB0455A3CC33E37D380F20FDB8C7F8B41DC07625C177E3D87A9D6AE6`
- `NotoSans[wdth,wght].ttf` — `BFB7BB691513F12E734DC346C03A03F784912432D7E3FA8E56EFCF906FE86B3D`

## Размеры и движение

- LexiSpace — s4, s8, s12, s16, s20, s24, s32, s40 в dp. screen 24, touch 48.
- LexiShapes — small 12, medium 16, card 20, large 24, hero 32 dp, pill 50%.
- Основа 1:50/52 — кнопки высотой от 60 dp. Поле использует стандарт 1:56
  (56 dp и радиус 20), у конкретных экранов есть варианты 54–58 и радиус 18–20.
  Панель V3 имеет отступы 16, высоту от 68, радиус 30 и вкладки с радиусом 22.
  Макет 393×852 не задаёт размеры устройства.
- LexiMotion в мс — Press 120, Micro 200, Screen 350, Carousel 450, Flip 600,
  Reward 1000, Bounce 1400. Используются Compose tween для нажатия, выбора и прогресса.
  Остальные значения зарезервированы для следующих этапов.

## Компоненты

```kotlin
LexiTextField(query, onQueryChange, stringResource(R.string.search))
LexiPrimaryButton(label, onSubmit, enabled = valid, loading = saving)
LexiProgressBar(fraction, goalDescription)
```

| API | Правила |
|---|---|
| LexiPrimaryButton, LexiSecondaryButton | Передайте текст и callback. loading блокирует повтор и сообщает состояние |
| LexiIconButton | Обязательное описание действия, у декоративной иконки contentDescription = null |
| LexiTextField, LexiPasswordField | value и onValueChange, errorMessage для ошибки. Видимость пароля контролирует экран, по умолчанию скрывайте |
| LexiCard | Цвет фона и содержимое ColumnScope, высота по содержимому |
| LexiProgressBar | Доля от 0 до 1, локализованное описание цели |
| LexiChip | Выбор принадлежит экрану, передайте selected и onClick |
| LexiTopBar | Заголовок, слоты navigation и actions. Передайте нулевые insets, если их уже учёл родитель |
| LexiBottomNavigation | Список LexiTab, индекс и onSelect. В приложении сохраняются исходные маршруты и иконки |
| LexiLoadingState, LexiEmptyState, LexiErrorState | Сообщение, дополнительное действие для пустого экрана, onRetry для ошибки |

## Доступность и следующие шаги

Казахские строки экрана берите из ресурсов. Сохраняйте переносы, минимальные зоны нажатия,
семантику выбора, заголовков и ошибок. Вкладки учитывают нижнюю панель и IME.
Формы помещайте в прокручиваемый контейнер и учитывайте уже потреблённые WindowInsets.
Не записывайте пароли в saved state или логи. Превью ComponentsPreview покрывает
обычный и узкий экран с крупным шрифтом.

Остаются отдельная визуальная сверка каждого экрана, проверка TalkBack вручную,
подключение иллюстраций к остальным экранам, карусель, переворот карточек и награды.
Не заменяйте персонажей эмодзи. Старые экраны могут сохранять собственное оформление.

## Стикеры V3 · Stage 5.2

[Каталог и правила экспорта](STICKER_ASSETS.md). Девять персонажей доступны через
Sticker. Для нижней навигации используйте LexiTab(label, sticker). Не дублируйте
описание декоративной иконки. Состояния открытия, выбора и запуск движения принадлежат
вызывающему экрану. Условие выдачи награды не входит в дизайн-систему.
