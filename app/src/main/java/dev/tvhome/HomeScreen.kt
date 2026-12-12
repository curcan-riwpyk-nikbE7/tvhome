package dev.tvhome

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Home screen modelled after the reference launcher: greeting + centred clock,
 * weather-style status line, Wi-Fi/VPN pills, three round actions on the right
 * and a floating dock with a tooltip above the focused icon.
 */
class HomeScreen(
    context: Context,
    private val prefs: Prefs,
    private val apps: List<AppEntry>,
    private val icons: IconCache,
    private val painter: WallpaperPainter,
) : Screen(context) {

    var onAllApps: (() -> Unit)? = null
    var onSettings: (() -> Unit)? = null
    var onControlPanel: (() -> Unit)? = null

    private companion object {
        const val ACT_CONTROL = 0
        const val ACT_APPS = 1
        const val ACT_SETTINGS = 2

        const val KIND_APP = 0
        const val KIND_SETTINGS = 1
        const val KIND_MORE = 2
    }

    private class Item(val kind: Int, val entry: AppEntry?, val label: String)

    private var inActions = false
    private var dockIndex = 0
    private var actionIndex = 2

    private val greetingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT
        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val infoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE7EDF5.toInt()
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val pillText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.LEFT
    }
    private val tooltipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = COLOR_TEXT
    }

    private var clock24 = prefs.clock24
    private var timeFormat = formatter(clock24)
    private val dateFormat = SimpleDateFormat("EEEE, d MMMM", Locale("ru", "RU"))

    private fun formatter(use24: Boolean): SimpleDateFormat =
        SimpleDateFormat(if (use24) "HH:mm" else "h:mm", Locale.getDefault())

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            invalidate()
            handler.postDelayed(this, 1000L)
        }
    }

    private fun items(): List<Item> {
        val result = ArrayList<Item>()
        for (entry in apps.take(prefs.dockSlots.coerceIn(1, 8))) {
            result.add(Item(KIND_APP, entry, entry.label))
        }
        result.add(Item(KIND_SETTINGS, null, "Настройки"))
        result.add(Item(KIND_MORE, null, "Все приложения"))
        return result
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        handler.post(ticker)
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    fun resetSelection() {
        inActions = false
        dockIndex = 0
        invalidate()
    }

    override fun handleKey(keyCode: Int, event: KeyEvent): Boolean {
        val dock = items()
        if (inActions) {
            return when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (actionIndex > 0) actionIndex--
                    invalidate()
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (actionIndex < 2) actionIndex++
                    invalidate()
                    true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    inActions = false
                    invalidate()
                    true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    activateAction(actionIndex)
                    true
                }
                else -> false
            }
        }
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (dockIndex > 0) dockIndex--
                invalidate()
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (dockIndex < dock.size - 1) dockIndex++
                invalidate()
                true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                inActions = true
                invalidate()
                true
            }
            KeyEvent.KEYCODE_MENU -> {
                onControlPanel?.invoke()
                true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                activateDock(dock.getOrNull(dockIndex))
                true
            }
            else -> false
        }
    }

    private fun activateAction(index: Int) {
        when (index) {
            ACT_CONTROL -> onControlPanel?.invoke()
            ACT_APPS -> onAllApps?.invoke()
            else -> onSettings?.invoke()
        }
    }

    private fun activateDock(item: Item?) {
        when (item?.kind) {
            KIND_APP -> item.entry?.let { LauncherApps.launch(context, it) }
            KIND_SETTINGS -> onSettings?.invoke()
            KIND_MORE -> onAllApps?.invoke()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawBitmap(painter.bitmap(width, height, prefs.wallpaper), 0f, 0f, null)
        if (prefs.eveningDim) {
            fillPaint.color = 0x8C000000.toInt()
            canvas.drawRect(0f, 0f, w, h, fillPaint)
        }

        drawStatusPills(canvas, w, h)
        drawActions(canvas, w, h)
        drawClock(canvas, w, h)
        drawDock(canvas, w, h)
    }

    private fun drawStatusPills(canvas: Canvas, w: Float, h: Float) {
        val textSize = h * 0.026f
        pillText.textSize = textSize
        val padX = w * 0.045f
        val centerY = h * 0.075f
        var x = padX

        val wifiOn = isWifiConnected()
        val vpnOn = isVpnActive()

        x = drawPill(canvas, x, centerY, "Wi-Fi", wifiOn, h, false)
        drawPill(canvas, x + w * 0.012f, centerY, "VPN", vpnOn, h, true)
    }

    private fun drawPill(canvas: Canvas, left: Float, centerY: Float, label: String, active: Boolean, h: Float, vpn: Boolean): Float {
        val textSize = h * 0.026f
        pillText.textSize = textSize
        val iconSize = textSize * 1.15f
        val padding = textSize * 0.85f
        val width = padding + iconSize + textSize * 0.55f + pillText.measureText(label) + padding
        val height = TextHeight(textSize)
        val top = centerY - height / 2f
        val bg = if (active) 0x8C3E6FA8.toInt() else 0x66101418

        fillPaint.color = bg
        roundRect(canvas, left, top, left + width, top + height, height / 2f, fillPaint)
        strokePaint.color = if (active) 0x66FFFFFF else 0x33FFFFFF
        strokePaint.strokeWidth = dp(1f)
        roundRect(canvas, left, top, left + width, top + height, height / 2f, strokePaint)

        val iconCx = left + padding + iconSize / 2f
        val iconColor = if (active) COLOR_TEXT else 0x99E7EDF5.toInt()
        if (vpn) drawShieldGlyph(canvas, iconCx, centerY, iconSize, active) else drawWifiGlyph(canvas, iconCx, centerY, iconSize, iconColor)
        pillText.color = if (active) COLOR_TEXT else 0x99E7EDF5.toInt()
        canvas.drawText(label, left + padding + iconSize + textSize * 0.55f, centerY - (pillText.descent() + pillText.ascent()) / 2f, pillText)
        return left + width
    }

    private fun drawShieldGlyph(canvas: Canvas, cx: Float, cy: Float, size: Float, active: Boolean) {
        glyphPaint.color = if (active) COLOR_TEXT else 0x99E7EDF5.toInt()
        glyphPaint.style = Paint.Style.STROKE
        glyphPaint.strokeWidth = size * 0.10f
        val path = android.graphics.Path().apply {
            moveTo(cx, cy - size * 0.42f)
            lineTo(cx + size * 0.30f, cy - size * 0.26f)
            lineTo(cx + size * 0.30f, cy + size * 0.06f)
            quadTo(cx + size * 0.30f, cy + size * 0.34f, cx, cy + size * 0.44f)
            quadTo(cx - size * 0.30f, cy + size * 0.34f, cx - size * 0.30f, cy + size * 0.06f)
            lineTo(cx - size * 0.30f, cy - size * 0.26f)
            close()
        }
        canvas.drawPath(path, glyphPaint)
        glyphPaint.strokeWidth = dp(1.5f)
    }

    private fun TextHeight(size: Float): Float = size * 2.2f

    private fun drawWifiGlyph(canvas: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
        glyphPaint.color = color
        glyphPaint.style = Paint.Style.STROKE
        glyphPaint.strokeWidth = size * 0.12f
        val baseY = cy + size * 0.30f
        for (i in 0..2) {
            val r = size * (0.56f - i * 0.17f)
            canvas.drawArc(RectF(cx - r, baseY - r, cx + r, baseY + r), 225f, 90f, false, glyphPaint)
        }
        glyphPaint.style = Paint.Style.FILL
        canvas.drawCircle(cx, baseY, size * 0.075f, glyphPaint)
        glyphPaint.style = Paint.Style.STROKE
        glyphPaint.strokeWidth = dp(1.5f)
    }

    private fun drawActions(canvas: Canvas, w: Float, h: Float) {
        val radius = h * 0.032f
        val gap = w * 0.016f
        val top = h * 0.075f
        val accent = painter.accent(prefs.wallpaper)
        for (i in 0..2) {
            val cx = w - w * 0.045f - radius - (2 - i) * (radius * 2f + gap)
            val focused = inActions && actionIndex == i
            fillPaint.color = if (focused) 0xCC2B3B4E.toInt() else 0x4D14181C
            canvas.drawCircle(cx, top, radius, fillPaint)
            strokePaint.color = if (focused) accent else 0x33FFFFFF
            strokePaint.strokeWidth = if (focused) dp(2.2f) else dp(1f)
            canvas.drawCircle(cx, top, radius, strokePaint)

            glyphPaint.color = if (focused) COLOR_TEXT else 0xFFDCE6F0.toInt()
            when (i) {
                ACT_CONTROL -> drawSlidersGlyph(canvas, cx, top, radius)
                ACT_APPS -> drawGridGlyph(canvas, cx, top, radius)
                else -> drawGearGlyph(canvas, cx, top, radius)
            }
        }
    }

    private fun drawSlidersGlyph(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        glyphPaint.style = Paint.Style.STROKE
        glyphPaint.strokeWidth = r * 0.13f
        val half = r * 0.44f
        val rows = floatArrayOf(-0.42f, 0f, 0.42f)
        val knobs = floatArrayOf(0.35f, -0.3f, 0.2f)
        for (i in rows.indices) {
            val y = cy + rows[i] * r
            canvas.drawLine(cx - half, y, cx + half, y, glyphPaint)
            glyphPaint.style = Paint.Style.FILL
            canvas.drawCircle(cx + knobs[i] * r, y, r * 0.13f, glyphPaint)
            glyphPaint.style = Paint.Style.STROKE
        }
    }

    private fun drawGridGlyph(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        glyphPaint.style = Paint.Style.STROKE
        glyphPaint.strokeWidth = r * 0.14f
        val cell = r * 0.40f
        val gap = r * 0.12f
        for (row in 0..1) {
            for (col in 0..1) {
                val left = cx - cell - gap / 2f + col * (cell + gap)
                val top = cy - cell - gap / 2f + row * (cell + gap)
                canvas.drawRoundRect(RectF(left, top, left + cell, top + cell), cell * 0.28f, cell * 0.28f, glyphPaint)
            }
        }
    }

    private fun drawGearGlyph(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        glyphPaint.style = Paint.Style.STROKE
        glyphPaint.strokeWidth = r * 0.15f
        canvas.drawCircle(cx, cy, r * 0.34f, glyphPaint)
        for (i in 0 until 8) {
            val angle = Math.toRadians(i * 45.0)
            val x1 = cx + (r * 0.46f * kotlin.math.cos(angle)).toFloat()
            val y1 = cy + (r * 0.46f * kotlin.math.sin(angle)).toFloat()
            val x2 = cx + (r * 0.62f * kotlin.math.cos(angle)).toFloat()
            val y2 = cy + (r * 0.62f * kotlin.math.sin(angle)).toFloat()
            canvas.drawLine(x1, y1, x2, y2, glyphPaint)
        }
    }

    private fun drawClock(canvas: Canvas, w: Float, h: Float) {
        if (clock24 != prefs.clock24) {
            clock24 = prefs.clock24
            timeFormat = formatter(clock24)
        }
        val now = Date()
        val accent = painter.accent(prefs.wallpaper)

        greetingPaint.textSize = h * 0.040f
        greetingPaint.color = COLOR_TEXT
        canvas.drawText(greeting(now.hours), w / 2f, h * 0.20f, greetingPaint)

        clockPaint.textSize = minOf(h * 0.155f, w * 0.115f)
        var time = timeFormat.format(now)
        if (!prefs.clock24) time = time.lowercase(Locale.getDefault())
        canvas.drawText(time, w / 2f, h * 0.335f, clockPaint)

        var line = dateFormat.format(now).replaceFirstChar { it.titlecase(Locale("ru", "RU")) }
        if (prefs.city.isNotBlank()) line += "  ·  ${prefs.city}"
        if (prefs.temperature.isNotBlank()) line += " ${prefs.temperature}"
        infoPaint.textSize = h * 0.030f
        canvas.drawText(line, w / 2f, h * 0.385f, infoPaint)

        if (prefs.showSeconds) {
            infoPaint.textSize = h * 0.022f
            infoPaint.color = COLOR_TEXT_DIM
            canvas.drawText(SimpleDateFormat("ss", Locale.getDefault()).format(now), w / 2f, h * 0.415f, infoPaint)
            infoPaint.color = 0xFFE7EDF5.toInt()
        }
    }

    private fun greeting(hour: Int): String = when {
        hour in 5..11 -> "Доброе утро"
        hour in 12..17 -> "Добрый день"
        hour in 18..22 -> "Добрый вечер"
        else -> "Доброй ночи"
    }

    private fun drawDock(canvas: Canvas, w: Float, h: Float) {
        val dock = items()
        val size = minOf(h * 0.115f, w * 0.072f)
        val gap = size * 0.24f
        val padding = size * 0.42f
        val totalWidth = dock.size * size + (dock.size - 1) * gap + padding * 2f
        val panelLeft = (w - totalWidth) / 2f
        val panelTop = h - h * 0.075f - size - padding * 2f
        val panelBottom = panelTop + size + padding * 2f

        fillPaint.color = 0x66101418
        roundRect(canvas, panelLeft, panelTop, panelLeft + totalWidth, panelBottom, (panelBottom - panelTop) / 2.4f, fillPaint)
        strokePaint.color = 0x26FFFFFF
        strokePaint.strokeWidth = dp(1f)
        roundRect(canvas, panelLeft, panelTop, panelLeft + totalWidth, panelBottom, (panelBottom - panelTop) / 2.4f, strokePaint)

        val accent = painter.accent(prefs.wallpaper)
        val iconTop = panelTop + padding
        for (i in dock.indices) {
            val left = panelLeft + padding + i * (size + gap)
            val rect = RectF(left, iconTop, left + size, iconTop + size)
            val item = dock[i]
            val focused = !inActions && dockIndex == i

            when (item.kind) {
                KIND_APP -> {
                    val bitmap = item.entry?.let { icons.icon(it) }
                    if (bitmap != null) {
                        canvas.drawBitmap(bitmap, null, rect, null)
                    } else {
                        fillPaint.color = 0xFF243447.toInt()
                        roundRect(canvas, rect.left, rect.top, rect.right, rect.bottom, size * 0.26f, fillPaint)
                    }
                }
                KIND_SETTINGS -> {
                    fillPaint.color = 0xCC1B2836.toInt()
                    roundRect(canvas, rect.left, rect.top, rect.right, rect.bottom, size * 0.26f, fillPaint)
                    glyphPaint.color = COLOR_TEXT
                    drawGearGlyph(canvas, rect.centerX(), rect.centerY(), size * 0.5f)
                }
                else -> {
                    fillPaint.color = 0xCC1B2836.toInt()
                    roundRect(canvas, rect.left, rect.top, rect.right, rect.bottom, size * 0.26f, fillPaint)
                    fillPaint.color = COLOR_TEXT
                    val dot = size * 0.055f
                    for (k in -1..1) {
                        canvas.drawCircle(rect.centerX() + k * dot * 2.6f, rect.centerY(), dot, fillPaint)
                    }
                }
            }

            if (focused) {
                strokePaint.color = 0xFFFFFFFF.toInt()
                strokePaint.strokeWidth = dp(2.4f)
                roundRect(canvas, rect.left - dp(3f), rect.top - dp(3f), rect.right + dp(3f), rect.bottom + dp(3f), size * 0.30f, strokePaint)
                drawTooltip(canvas, item.label, rect.centerX(), rect.top - h * 0.045f, h)
            }
        }

        // keep the accent used for the greeting consistent with the current item
        if (dock.isEmpty()) {
            fillPaint.color = accent
        }
    }

    private fun drawTooltip(canvas: Canvas, label: String, cx: Float, centerY: Float, h: Float) {
        tooltipPaint.textSize = h * 0.026f
        val padding = tooltipPaint.textSize * 0.9f
        val width = tooltipPaint.measureText(label) + padding * 2f
        val height = tooltipPaint.textSize * 2.0f
        val left = cx - width / 2f
        fillPaint.color = 0xE01A2027.toInt()
        roundRect(canvas, left, centerY - height / 2f, left + width, centerY + height / 2f, height * 0.3f, fillPaint)
        strokePaint.color = 0x40FFFFFF
        strokePaint.strokeWidth = dp(1f)
        roundRect(canvas, left, centerY - height / 2f, left + width, centerY + height / 2f, height * 0.3f, strokePaint)
        canvas.drawText(label, cx, centerY - (tooltipPaint.descent() + tooltipPaint.ascent()) / 2f, tooltipPaint)
    }

    private fun isWifiConnected(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }.getOrDefault(false)

    private fun isVpnActive(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        cm.allNetworks.any { network ->
            cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }
    }.getOrDefault(false)
}
