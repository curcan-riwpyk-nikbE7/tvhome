package dev.tvhome

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.KeyEvent

/** Minimal TV-style settings list: D-pad left/right changes a value. */
class SettingsScreen(
    context: Context,
    private val prefs: Prefs,
    private val painter: WallpaperPainter,
    private val onOpenAllApps: () -> Unit,
    private val onRefreshWeather: () -> Unit,
) : Screen(context) {

    private var selected = 0

    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT
        typeface = UiFont.regular(context)
    }
    private val rowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT
        typeface = UiFont.regular(context)
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT_DIM
        typeface = UiFont.bold(context)
        textAlign = Paint.Align.RIGHT
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x99A7B4C2.toInt()
        typeface = UiFont.regular(context)
        textAlign = Paint.Align.CENTER
    }

    private class Row(val title: String, val kind: Int, val action: Int)

    private val rows = listOf(
        Row("Тема", KIND_VALUE, ACT_THEME),
        Row("Обои", KIND_VALUE, ACT_WALLPAPER),
        Row("Формат часов", KIND_TOGGLE, ACT_CLOCK),
        Row("Дата", KIND_TOGGLE, ACT_DATE),
        Row("Секунды", KIND_TOGGLE, ACT_SECONDS),
        Row("Значков в панели", KIND_VALUE, ACT_DOCK),
        Row("Город погоды", KIND_VALUE, ACT_CITY),
        Row("Погода", KIND_ACTION, ACT_WEATHER),
        Row("Все приложения", KIND_ACTION, ACT_ALL_APPS),
        Row("Настройки Android", KIND_ACTION, ACT_SYSTEM),
        Row("О программе", KIND_INFO, ACT_NONE),
    )

    override fun handleKey(keyCode: Int, event: KeyEvent): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP -> {
            if (selected > 0) selected--
            invalidate()
            true
        }
        KeyEvent.KEYCODE_DPAD_DOWN -> {
            if (selected < rows.size - 1) selected++
            invalidate()
            true
        }
        KeyEvent.KEYCODE_DPAD_LEFT -> {
            adjust(-1)
            true
        }
        KeyEvent.KEYCODE_DPAD_RIGHT -> {
            adjust(1)
            true
        }
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
            activate()
            true
        }
        else -> false
    }

    private fun adjust(direction: Int) {
        when (rows[selected].action) {
            ACT_THEME -> {
                val ids = themeIds() + "procedural"
                val current = ids.indexOf(prefs.themeId).coerceAtLeast(0)
                prefs.themeId = ids[(current + direction + ids.size) % ids.size]
                prefs.wallpaperIndex = 0
                prefs.wallpaperAt = 0L
                invalidate()
            }
            ACT_WALLPAPER -> {
                val theme = ThemeStore.byId(context, prefs.themeId)
                if (theme != null && theme.wallpapers.isNotEmpty()) {
                    prefs.wallpaperIndex = Math.floorMod(prefs.wallpaperIndex + direction, theme.wallpapers.size)
                    prefs.wallpaperAt = System.currentTimeMillis()
                } else {
                    prefs.wallpaper = (prefs.wallpaper + direction + painter.count()) % painter.count()
                }
                invalidate()
            }
            ACT_DOCK -> {
                prefs.dockSlots = (prefs.dockSlots + direction).coerceIn(3, 7)
                invalidate()
            }
            ACT_CITY -> {
                val current = CITIES.indexOf(prefs.city).coerceAtLeast(0)
                val next = (current + direction + CITIES.size) % CITIES.size
                prefs.city = CITIES[next]
                prefs.temperature = ""
                prefs.weatherAt = 0L
                onRefreshWeather()
                invalidate()
            }
            ACT_CLOCK, ACT_DATE, ACT_SECONDS -> {
                toggle()
            }
        }
    }

    private fun toggle() {
        when (rows[selected].action) {
            ACT_CLOCK -> prefs.clock24 = !prefs.clock24
            ACT_DATE -> prefs.showDate = !prefs.showDate
            ACT_SECONDS -> prefs.showSeconds = !prefs.showSeconds
        }
        invalidate()
    }

    private fun activate() {
        when (rows[selected].action) {
            ACT_WALLPAPER, ACT_DOCK, ACT_CITY, ACT_THEME -> adjust(1)
            ACT_CLOCK, ACT_DATE, ACT_SECONDS -> toggle()
            ACT_WEATHER -> {
                onRefreshWeather()
                invalidate()
            }
            ACT_ALL_APPS -> onOpenAllApps()
            ACT_SYSTEM -> LauncherApps.openSystemSettings(context)
        }
    }

    private fun themeIds(): List<String> = ThemeStore.bundled(context).map { it.id }

    private fun valueOf(action: Int): String = when (action) {
        ACT_THEME -> ThemeStore.byId(context, prefs.themeId)?.title ?: "Градиенты"
        ACT_WALLPAPER -> {
            val theme = ThemeStore.byId(context, prefs.themeId)
            if (theme != null && theme.wallpapers.isNotEmpty()) {
                val path = theme.wallpapers[Math.floorMod(prefs.wallpaperIndex, theme.wallpapers.size)]
                theme.captionFor(path) ?: "${Math.floorMod(prefs.wallpaperIndex, theme.wallpapers.size) + 1}/${theme.wallpapers.size}"
            } else {
                painter.name(prefs.wallpaper)
            }
        }
        ACT_CLOCK -> if (prefs.clock24) "24 часа" else "12 часов"
        ACT_DATE -> if (prefs.showDate) "Показывать" else "Скрыта"
        ACT_SECONDS -> if (prefs.showSeconds) "Показывать" else "Скрыты"
        ACT_DOCK -> "${prefs.dockSlots}"
        ACT_CITY -> prefs.city
        ACT_WEATHER -> prefs.temperature.ifBlank { "Обновить" }
        ACT_ALL_APPS -> "Открыть ›"
        ACT_SYSTEM -> "Открыть ›"
        else -> version(context)
    }

    private fun version(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.1.0"
    }.getOrDefault("0.1.0")

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawBitmap(painter.bitmap(width, height, prefs.wallpaper), 0f, 0f, null)
        fillPaint.color = 0xE6070B10.toInt()
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        val accent = painter.accent(prefs.wallpaper)
        val contentLeft = w * 0.14f
        val contentRight = w * 0.86f

        titlePaint.textSize = h * 0.062f
        canvas.drawText("Настройки", contentLeft, h * 0.10f, titlePaint)
        titlePaint.textSize = h * 0.028f
        titlePaint.color = COLOR_TEXT_DIM
        canvas.drawText("TV Home · ${version(context)}", contentLeft, h * 0.145f, titlePaint)
        titlePaint.color = COLOR_TEXT

        val rowHeight = minOf(h * 0.068f, dp(46f))
        val top = h * 0.145f

        rows.forEachIndexed { index, row ->
            val rowTop = top + index * rowHeight
            val rowBottom = rowTop + rowHeight
            val focused = index == selected

            if (focused) {
                fillPaint.color = COLOR_PANEL_LIGHT
                roundRect(canvas, contentLeft - dp(10f), rowTop, contentRight + dp(10f), rowBottom, rowHeight * 0.24f, fillPaint)
                fillPaint.color = accent
                roundRect(
                    canvas,
                    contentLeft - dp(10f),
                    rowTop + rowHeight * 0.18f,
                    contentLeft - dp(6f),
                    rowBottom - rowHeight * 0.18f,
                    dp(2f),
                    fillPaint,
                )
            }

            rowPaint.color = if (focused) COLOR_TEXT else 0xFFD3DDE7.toInt()
            rowPaint.textSize = minOf(h * 0.036f, dp(22f))
            val baseline = rowTop + rowHeight * 0.62f
            canvas.drawText(row.title, contentLeft + dp(12f), baseline, rowPaint)

            valuePaint.color = if (focused) accent else COLOR_TEXT_DIM
            valuePaint.textSize = rowPaint.textSize
            canvas.drawText(valueOf(row.action), contentRight - dp(12f), baseline, valuePaint)
        }

        hintPaint.textSize = h * 0.026f
        canvas.drawText("Влево/вправо — изменить   ·   OK — выбрать   ·   Назад — на главный", w / 2f, h * 0.955f, hintPaint)
    }

    private companion object {
        val CITIES = listOf(
            "Ижевск", "Москва", "Санкт-Петербург", "Казань", "Екатеринбург",
            "Новосибирск", "Краснодар", "Владивосток", "Самара", "Уфа",
        )

        const val KIND_VALUE = 0
        const val KIND_TOGGLE = 1
        const val KIND_ACTION = 2
        const val KIND_INFO = 3

        const val ACT_NONE = 0
        const val ACT_WALLPAPER = 1
        const val ACT_CLOCK = 2
        const val ACT_DATE = 3
        const val ACT_SECONDS = 4
        const val ACT_DOCK = 5
        const val ACT_ALL_APPS = 6
        const val ACT_SYSTEM = 7
        const val ACT_CITY = 8
        const val ACT_WEATHER = 9
        const val ACT_THEME = 10
    }
}
