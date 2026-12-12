# TV Home

[![Build APK](https://github.com/curcan-riwpyk-nikbE7/tvhome/actions/workflows/build.yml/badge.svg)](https://github.com/curcan-riwpyk-nikbE7/tvhome/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
![minSdk](https://img.shields.io/badge/minSdk-26-blue)
![Kotlin](https://img.shields.io/badge/Kotlin-1.9.22-purple)

Лаунчер для Android TV: Kotlin, без Compose и AndroidX-UI. Весь интерфейс рисуется
на `Canvas` кастомными `View`, навигация — только с пульта. APK ≈1,2 МБ, потому что
обои не картинки, а шейдеры.

![Главный экран](docs/screens/home.jpg)

## Возможности

- **Роль лаунчера**: `HOME`, `LEANBACK_LAUNCHER` и `LAUNCHER` — приложение можно
  назначить главным экраном. Кнопка Home возвращает в TV Home.
- **Главный экран**: приветствие по времени суток, крупные часы по центру,
  строка «Суббота, 12 декабря · <город>», пилюли **Wi-Fi** и **VPN** с живым
  статусом, три круглых кнопки (пункт управления / все приложения / настройки),
  плавающий док с подсказкой над выбранной иконкой.
- **Пункт управления** (`MENU` или кнопка со слайдерами): Wi-Fi, Bluetooth,
  Память, Вечерний фон, Звук, Обновления, Главный экран, Настройки ТВ,
  Входы ТВ, ТВ-каналы. Плитки показывают реальные значения (память, громкость,
  состояние сетей) и открывают системные экраны.
- **Все приложения**: сетка с постраничной навигацией и реальными иконками.
- **Настройки**: обои, формат часов, дата, секунды, число значков в доке.
- **4 процедурных обоев**: Сумерки, Аврора, Геометрия, Ночь.

| Пункт управления | Все приложения | Настройки |
|---|---|---|
| ![panel](docs/screens/control-panel.jpg) | ![apps](docs/screens/all-apps.png) | ![settings](docs/screens/settings.png) |

| Аврора | Геометрия | Ночь |
|---|---|---|
| ![aurora](docs/screens/theme-aurora.jpg) | ![geometry](docs/screens/theme-geometry.jpg) | ![night](docs/screens/theme-night.jpg) |

## Сборка

Нужны JDK 17 и Android SDK (platform 34, build-tools 34).

```bash
git clone https://github.com/curcan-riwpyk-nikbE7/tvhome.git
cd tvhome
./gradlew :app:assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
```

Release-сборка подписывается ключом `keystore/tvhome.jks` (в репозиторий не входит):
положите свой файл или задайте `TVHOME_STORE_PASSWORD`, `TVHOME_KEY_ALIAS`,
`TVHOME_KEY_PASSWORD`. Без ключа проект всё равно собирает debug APK.

```bash
./gradlew :app:assembleRelease
```

CI (`.github/workflows/build.yml`) собирает debug APK на каждый push в `main`
и выкладывает артефакт.

## Установка на ТВ

```bash
adb connect <ip-телевизора>:5555     # включить отладку по сети на ТВ
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Затем Home → выбрать **TV Home** → «Всегда» (или «Настройки → Приложения →
Главный экран»).

## Управление с пульта

| Кнопка | Действие |
|---|---|
| ← → | выбор иконки в доке / плитки в пункте управления |
| ↑ | перейти к трём круглым кнопкам |
| ↓ | вернуться в док |
| OK | запустить приложение / выполнить плитку |
| Menu | открыть «Пункт управления» |
| Back | вернуться на главный экран, закрыть панель |

## Структура

```
app/src/main/java/dev/tvhome/
  MainActivity.kt        — хост: переключение экранов, диспетчеризация key events
  Screen.kt              — базовый экран: Canvas-рисование, dp, тексты, обрезка
  HomeScreen.kt          — часы, приветствие, пилюли, круглые кнопки, док
  ControlPanelScreen.kt  — «Пункт управления»: сетка быстрых действий
  AllAppsScreen.kt       — сетка приложений
  SettingsScreen.kt      — список настроек
  WallpaperPainter.kt    — 4 процедурных обоев + грануляция против бандинга
  LauncherApps.kt        — загрузка приложений, запуск, кэш иконок
  Prefs.kt               — SharedPreferences
```

Ключевое решение: **нет системы фокуса Android**. Activity перехватывает
`onKeyDown` и передаёт код текущему экрану; экран возвращает `true`, если событие
обработано. Это даёт полный контроль над D-pad-навигацией.

## TODO / куда дорабатывать

- [ ] Погода: MET Norway + выбор города (поля `city`/`temperature` в `Prefs` уже есть).
- [ ] Настройки с боковым меню разделов и превью обоев.
- [ ] Виджеты: погода, календарь, состояние ТВ.
- [ ] Свои фото и видеообои (слайдшоу, импорт через системный выбор файлов).
- [ ] Профили и расписания, PIN / родительский контроль.
- [ ] Поиск по приложениям и «кино на вечер» (интеграция с Кинопоиск/TMDB).
- [ ] VPN-управление (WireGuard/Happ), таймер сна, заставка `DreamService`.
- [ ] Автообновление и подпись обновлений.
- [ ] Юнит-тесты и скриншот-тесты.

## Лицензия

MIT — см. [LICENSE](LICENSE).

Проект написан с нуля. Он вдохновлён внешним видом коммерческого лаунчера
«Glass Home», но не содержит его кода, ресурсов или API: исходники Glass Home
не восстанавливались, все обои и элементы интерфейса нарисованы кодом.
