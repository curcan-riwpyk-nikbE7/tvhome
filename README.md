# TV Home

[![Build APK](https://github.com/curcan-riwpyk-nikbE7/tvhome/actions/workflows/build.yml/badge.svg)](https://github.com/curcan-riwpyk-nikbE7/tvhome/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

Лаунчер для Android TV: Kotlin, без Compose и AndroidX-UI. Весь интерфейс рисуется
на `Canvas` кастомными `View`, навигация — только с пульта.

![Главный экран](docs/screens/home.jpg)

## Возможности

- **Роль лаунчера**: `HOME`, `LEANBACK_LAUNCHER` и `LAUNCHER` — приложение можно
  назначить главным экраном, кнопка Home возвращает в TV Home.
- **Главный экран**: приветствие по времени суток, крупные часы по центру,
  дата с городом и температурой (`Суббота, 12 декабря · Ижевск -9°`),
  пилюля **Wi-Fi** (и **VPN**, когда активен), кнопка **PREMIUM**, три круглых
  действия (пункт управления / все приложения / настройки), подсказка
  «TV Home заменил старый экран?», лёгкий плавающий док с подсказкой над иконкой.
- **Погода**: Open-Meteo (без API-ключа) — геокодинг города и текущая температура,
  обновление раз в 30 минут; город выбирается в настройках из списка.
- **Пункт управления** (`MENU`): Wi-Fi, Bluetooth, Память, Вечерний фон, Звук,
  Обновления, Главный экран, Настройки ТВ, Входы ТВ, ТВ-каналы — с реальными
  значениями и переходом в системные экраны.
- **Premium**: экран-план платных возможностей.
- **Все приложения**: сетка с постраничной навигацией и реальными иконками.
- **Настройки**: обои, формат часов, дата, секунды, число значков в доке,
  город погоды, ручное обновление погоды.
- **Обои**: фото из `assets/wallpapers/photo.jpg` + 4 процедурные темы
  (Сумерки, Аврора, Геометрия, Ночь); типографика — шрифт Outfit.

| Пункт управления | Premium | Все приложения | Настройки |
|---|---|---|---|
| ![panel](docs/screens/control-panel.jpg) | ![premium](docs/screens/premium.jpg) | ![apps](docs/screens/all-apps.jpg) | ![settings](docs/screens/settings.jpg) |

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

Release подписывается ключом `keystore/tvhome.jks` (в репозиторий не входит):
положите свой файл или задайте `TVHOME_STORE_PASSWORD`, `TVHOME_KEY_ALIAS`,
`TVHOME_KEY_PASSWORD`. Без ключа проект собирает debug APK.

CI (`.github/workflows/build.yml`) собирает debug APK на каждый push в `main`.

## Установка на ТВ

```bash
adb connect <ip-телевизора>:5555     # включить отладку по сети
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Затем Home → выбрать **TV Home** → «Всегда».

## Управление с пульта

| Кнопка | Действие |
|---|---|
| ← → | иконка в доке / плитка в пункте управления / круглые кнопки |
| ↑ | перейти к PREMIUM и круглым кнопкам |
| ↓ | вернуться в док |
| OK | запустить приложение или выполнить действие |
| Menu | открыть «Пункт управления» |
| Back | на главный экран / закрыть панель |

## Структура

```
app/src/main/java/dev/tvhome/
  MainActivity.kt        — хост: экраны, key events, фоновое обновление погоды
  Screen.kt              — базовый экран: Canvas-рисование, dp, тексты
  HomeScreen.kt          — часы, приветствие, пилюли, PREMIUM, док, подсказка
  ControlPanelScreen.kt  — «Пункт управления»: сетка быстрых действий
  PremiumScreen.kt       — план платных возможностей
  AllAppsScreen.kt       — сетка приложений
  SettingsScreen.kt      — настройки
  WallpaperPainter.kt    — фото-обои + 4 процедурные темы
  WeatherClient.kt       — Open-Meteo: геокодинг, погода, поправка на снег
  UiFont.kt              — шрифт Outfit из assets
  LauncherApps.kt        — загрузка приложений, запуск, кэш иконок
  Prefs.kt               — SharedPreferences
```

Ключевое решение: **нет системы фокуса Android**. Activity перехватывает
`onKeyDown` и передаёт код текущему экрану; экран возвращает `true`, если событие
обработано.

## Свои обои

Положите JPEG в `app/src/main/assets/wallpapers/photo.jpg` — тема «Фото» покажет
его с обрезкой под экран.

## Что взято из cleanyourtv

Часть идей и кода адаптирована из [Gathin23/cleanyourtv](https://github.com/Gathin23/cleanyourtv)
(MIT, © 2026 Gathin), полные тексты лицензий — в [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md):

- **шрифт Outfit** (`assets/fonts/outfit.ttf`, SIL OFL 1.1);
- **погода**: Open-Meteo геокодинг + текущая температура и поправка «дождь → снег»
  по влажному термометру (Stull, 2011) — из аддона `addons/weather`;
- **идеи интерфейса**: плитки «Пункта управления», лёгкий док, подсказка над
  иконкой, экран Premium.

Всё остальное — собственная реализация: в апстриме лаунчер на Java и с другой
архитектурой, поэтому код не копировался, а переносились подходы.

## TODO / куда дорабатывать

- [ ] Выбор города по поиску (сейчас список из 10 городов).
- [ ] Погода на несколько дней и иконка состояния.
- [ ] Настройки с боковым меню разделов и превью обоев.
- [ ] Виджеты: погода, календарь, состояние ТВ.
- [ ] Свои фото и видеообои (слайдшоу, импорт через системный выбор файлов).
- [ ] Профили и расписания, PIN / родительский контроль.
- [ ] «Кино на вечер» (Кинопоиск/TMDB), поиск по приложениям.
- [ ] VPN-управление (WireGuard/Happ), таймер сна, заставка `DreamService`.
- [ ] Автообновление и подпись обновлений.

## Лицензия

MIT — см. [LICENSE](LICENSE).
