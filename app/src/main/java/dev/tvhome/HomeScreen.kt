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
 * Wi-Fi/VPN pills on the left, PREMIUM pill and round actions on the right,
 * a dismissible hint card and a floating light dock with a tooltip.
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
    var onPremium: (() -> Unit)? = null

    private companion object {
        const val ACT_PREMIUM = 0
        const val ACT_CONTROL = 1
        const val ACT_APPS = 2
        const val ACT_SETTINGS = 3

        const val KIND_APP = 0
        const val KIND_SETTINGS = 1
        const val KIND_MORE = 2

        const val HINT_MS = 20000L
    }

    private class Item(val kind: Int, val entry: AppEntry?, val label: String)

    private var inActions = false
    private var dockIndex = 0
    private var actionIndex = 3
    private var hintVisible = !prefs.hintDismissed

    private val greetingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT
        typeface = UiFont.bold(context)
        textAlign = Paint.Align.CENTER
        isSubpixelText = false
        hinting = Paint.HINTING_ON
        setShadowLayer(10f, 0f, 2f, 0x8C000000.toInt())
    }
    private val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT
        typeface = UiFont.bold(context)
        textAlign = Paint.Align.CENTER
        isSubpixelText = false
        hinting = Paint.HINTING_ON
        // Soft shadow keeps the clock readable over bright parts of a photo.
        setShadowLayer(12f, 0f, 3f, 0x8C000000.toInt())
    }
    private val infoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT
        typeface = UiFont.medium(context)
        textAlign = Paint.Align.CENTER
        setShadowLayer(8f, 0f, 2f, 0x8C000000.toInt())
    }
    private val pillText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT
        typeface = UiFont.bold(context)
        textAlign = Paint.Align.LEFT
    }
    private val premiumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT
        typeface = UiFont.bold(context)
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.14f
    }
    private val tooltipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT
        typeface = UiFont.bold(context)
        textAlign = Paint.Align.CENTER
    }
    private val letterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT
        typeface = UiFont.bold(context)
        textAlign = Paint.Align.CENTER
    }
    private val hintTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF1B2430.toInt()
        typeface = UiFont.bold(context)
        textAlign = Paint.Align.CENTER
    }
    private val hintActionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF3E6FA8.toInt()
        typeface = UiFont.bold(context)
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
    private val hideHint = Runnable {
        if (hintVisible) {
            hintVisible = false
            prefs.hintDismissed = true
            invalidate()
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
        if (hintVisible) handler.postDelayed(hideHint, HINT_MS)
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(hideHint)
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
                    if (actionIndex < ACT_SETTINGS) actionIndex++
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
            ACT_PREMIUM -> onPremium?.invoke()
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
        drawHintCard(canvas, w, h)
    }

    // ---------------------------------------------------------------- pills

    private fun drawStatusPills(canvas: Canvas, w: Float, h: Float) {
        val padX = w * 0.038f
        val centerY = h * 0.075f
        val wifi = drawPill(canvas, padX, centerY, "Wi-Fi", isWifiConnected(), h, false)
        if (isVpnActive()) {
            drawPill(canvas, wifi + w * 0.010f, centerY, "VPN", true, h, true)
        }
    }

    private fun drawPill(
        canvas: Canvas,
        left: Float,
        centerY: Float,
        label: String,
        active: Boolean,
        h: Float,
        vpn: Boolean,
    ): Float {
        val textSize = h * 0.024f
        pillText.textSize = textSize
        val iconSize = textSize * 1.1f
        val padding = textSize * 0.9f
        val width = padding + iconSize + textSize * 0.5f + pillText.measureText(label) + padding
        val height = textSize * 2.2f
        val top = centerY - height / 2f
        val bg = if (active) 0x8C3E6FA8.toInt() else 0x59101418

        fillPaint.color = bg
        roundRect(canvas, left, top, left + width, top + height, height / 2f, fillPaint)
        strokePaint.color = if (active) 0x66FFFFFF else 0x33FFFFFF
        strokePaint.strokeWidth = dp(1f)
        roundRect(canvas, left, top, left + width, top + height, height / 2f, strokePaint)

        val iconCx = left + padding + iconSize / 2f
        val iconColor = if (active) COLOR_TEXT else 0xCCE7EDF5.toInt()
        if (vpn) drawShieldGlyph(canvas, iconCx, centerY, iconSize, iconColor)
        else drawWifiGlyph(canvas, iconCx, centerY, iconSize, iconColor)
        pillText.color = if (active) COLOR_TEXT else 0xE6E7EDF5.toInt()
        canvas.drawText(
            label,
            left + padding + iconSize + textSize * 0.5f,
            centerY - (pillText.descent() + pillText.ascent()) / 2f,
            pillText,
        )
        return left + width
    }

    private fun drawWifiGlyph(canvas: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
        glyphPaint.color = color
        glyphPaint.style = Paint.Style.STROKE
        glyphPaint.strokeWidth = size * 0.12f
        val baseY = cy + size * 0.30f
        for (i in 0..2) {
            val r = size * (0.58f - i * 0.18f)
            canvas.drawArc(RectF(cx - r, baseY - r, cx + r, baseY + r), 225f, 90f, false, glyphPaint)
        }
        glyphPaint.style = Paint.Style.FILL
        canvas.drawCircle(cx, baseY, size * 0.08f, glyphPaint)
        glyphPaint.style = Paint.Style.STROKE
    }

    private fun drawShieldGlyph(canvas: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
        glyphPaint.color = color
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
    }

    // -------------------------------------------------------------- actions

    private fun drawActions(canvas: Canvas, w: Float, h: Float) {
        val radius = h * 0.030f
        val gap = w * 0.013f
        val cy = h * 0.075f
        val accent = painter.accent(prefs.wallpaper)
        val rightEdge = w - w * 0.035f

        // premium pill sits left of the round buttons
        val pillHeight = radius * 1.55f
        premiumPaint.textSize = h * 0.020f
        val pillWidth = premiumPaint.measureText("PREMIUM") + h * 0.075f
        val pillRight = rightEdge - 3 * (2 * radius) - 2 * gap - gap * 1.4f
        val pillLeft = pillRight - pillWidth
        val pillTop = cy - pillHeight / 2f
        val premiumFocused = inActions && actionIndex == ACT_PREMIUM
        fillPaint.color = if (premiumFocused) 0xCC2B3B4E.toInt() else 0x33FFFFFF
        roundRect(canvas, pillLeft, pillTop, pillRight, pillTop + pillHeight, pillHeight / 2f, fillPaint)
        strokePaint.color = if (premiumFocused) accent else 0x40FFFFFF
        strokePaint.strokeWidth = if (premiumFocused) dp(2f) else dp(1f)
        roundRect(canvas, pillLeft, pillTop, pillRight, pillTop + pillHeight, pillHeight / 2f, strokePaint)
        canvas.drawText("PREMIUM", (pillLeft + pillRight) / 2f, cy - (premiumPaint.descent() + premiumPaint.ascent()) / 2f, premiumPaint)

        for (i in 0..2) {
            val act = i + 1
            val cx = rightEdge - radius - (2 - i) * (2 * radius + gap)
            val focused = inActions && actionIndex == act
            fillPaint.color = if (focused) 0xCC2B3B4E.toInt() else 0x4D14181C
            canvas.drawCircle(cx, cy, radius, fillPaint)
            strokePaint.color = if (focused) accent else 0x33FFFFFF
            strokePaint.strokeWidth = if (focused) dp(2.2f) else dp(1f)
            canvas.drawCircle(cx, cy, radius, strokePaint)

            glyphPaint.color = if (focused) COLOR_TEXT else 0xFFE3EBF3.toInt()
            when (act) {
                ACT_CONTROL -> drawSlidersGlyph(canvas, cx, cy, radius)
                ACT_APPS -> drawGridGlyph(canvas, cx, cy, radius)
                else -> drawGearGlyph(canvas, cx, cy, radius)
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

    // ---------------------------------------------------------------- clock

    private fun drawClock(canvas: Canvas, w: Float, h: Float) {
        if (clock24 != prefs.clock24) {
            clock24 = prefs.clock24
            timeFormat = formatter(clock24)
        }
        val now = Date()

        greetingPaint.textSize = h * 0.036f
        canvas.drawText(greeting(now.hours), w / 2f, h * 0.435f, greetingPaint)

        clockPaint.textSize = minOf(h * 0.150f, w * 0.110f)
        var time = timeFormat.format(now)
        if (!prefs.clock24) time = time.lowercase(Locale.getDefault())
        canvas.drawText(time, w / 2f, h * 0.560f, clockPaint)

        var line = dateFormat.format(now).replaceFirstChar { it.titlecase(Locale("ru", "RU")) }
        if (prefs.city.isNotBlank()) line += "  ·  ${prefs.city}"
        if (prefs.temperature.isNotBlank()) line += " ${prefs.temperature}"
        infoPaint.textSize = h * 0.028f
        canvas.drawText(line, w / 2f, h * 0.625f, infoPaint)

        if (prefs.showSeconds) {
            infoPaint.textSize = h * 0.020f
            infoPaint.color = COLOR_TEXT_DIM
            canvas.drawText(
                SimpleDateFormat("ss", Locale.getDefault()).format(now),
                w / 2f + clockPaint.measureText(time) * 0.5f + h * 0.03f,
                h * 0.560f,
                infoPaint,
            )
            infoPaint.color = COLOR_TEXT
        }
    }

    private fun greeting(hour: Int): String = when {
        hour in 5..11 -> "Доброе утро"
        hour in 12..17 -> "Добрый день"
        hour in 18..22 -> "Добрый вечер"
        else -> "Доброй ночи"
    }

    // ----------------------------------------------------------------- dock

    private fun drawDock(canvas: Canvas, w: Float, h: Float) {
        val dock = items()
        val size = minOf(h * 0.105f, w * 0.066f)
        val gap = size * 0.22f
        val padding = size * 0.30f
        val totalWidth = dock.size * size + (dock.size - 1) * gap + padding * 2f
        val panelLeft = (w - totalWidth) / 2f
        val panelTop = h - h * 0.070f - size - padding * 2f
        val panelBottom = panelTop + size + padding * 2f
        val radius = (panelBottom - panelTop) / 2.6f

        // The panel follows the wallpaper: dark glass on dark scenes, light glass on photos.
        val dark = painter.isDark(prefs.wallpaper)
        val accent = painter.accent(prefs.wallpaper)
        val panelColor = if (dark) 0xB30B1118.toInt() else 0xD9EFF2F6.toInt()
        val panelBorder = if (dark) 0x2EFFFFFF else 0x26000000
        val tileColor = if (dark) 0x33FFFFFF else 0xFFE4EAF1.toInt()
        val tileGlyph = if (dark) 0xFFE6EEF7.toInt() else 0xFF2A3138.toInt()
        val focusFill = if (dark) 0x59FFFFFF else 0xFFFFFFFF.toInt()

        fillPaint.color = panelColor
        roundRect(canvas, panelLeft, panelTop, panelLeft + totalWidth, panelBottom, radius, fillPaint)
        strokePaint.color = panelBorder
        strokePaint.strokeWidth = dp(1f)
        roundRect(canvas, panelLeft, panelTop, panelLeft + totalWidth, panelBottom, radius, strokePaint)

        val iconTop = panelTop + padding
        for (i in dock.indices) {
            val left = panelLeft + padding + i * (size + gap)
            val rect = RectF(left, iconTop, left + size, iconTop + size)
            val item = dock[i]
            val focused = !inActions && dockIndex == i

            if (focused) {
                val inset = gap * 0.55f
                fillPaint.color = focusFill
                roundRect(canvas, rect.left - inset, rect.top - inset, rect.right + inset, rect.bottom + inset, size * 0.32f, fillPaint)
                strokePaint.color = accent
                strokePaint.strokeWidth = dp(2.2f)
                roundRect(canvas, rect.left - inset, rect.top - inset, rect.right + inset, rect.bottom + inset, size * 0.32f, strokePaint)
            }

            when (item.kind) {
                KIND_APP -> {
                    val bitmap = item.entry?.let { icons.icon(it) }
                    if (bitmap != null) {
                        canvas.drawBitmap(bitmap, null, rect, null)
                    } else {
                        // Some TV apps ship a blank icon: show the first letter instead.
                        fillPaint.color = tileColor
                        roundRect(canvas, rect.left, rect.top, rect.right, rect.bottom, size * 0.26f, fillPaint)
                        letterPaint.color = tileGlyph
                        letterPaint.textSize = size * 0.46f
                        val title = item.entry?.label?.take(1)?.uppercase(Locale.getDefault()) ?: "?"
                        val baseline = rect.centerY() - (letterPaint.descent() + letterPaint.ascent()) / 2f
                        canvas.drawText(title, rect.centerX(), baseline, letterPaint)
                    }
                }
                KIND_SETTINGS -> {
                    fillPaint.color = tileColor
                    roundRect(canvas, rect.left, rect.top, rect.right, rect.bottom, size * 0.26f, fillPaint)
                    glyphPaint.color = tileGlyph
                    drawGearGlyph(canvas, rect.centerX(), rect.centerY(), size * 0.5f)
                }
                else -> {
                    fillPaint.color = tileColor
                    roundRect(canvas, rect.left, rect.top, rect.right, rect.bottom, size * 0.26f, fillPaint)
                    fillPaint.color = tileGlyph
                    val dot = size * 0.050f
                    for (k in -1..1) {
                        canvas.drawCircle(rect.centerX() + k * dot * 2.6f, rect.centerY(), dot, fillPaint)
                    }
                }
            }

            if (focused) {
                drawTooltip(canvas, item.label, rect.centerX(), rect.top - h * 0.055f, h, dark)
            }
        }
    }

    private fun drawTooltip(canvas: Canvas, label: String, cx: Float, centerY: Float, h: Float, dark: Boolean) {
        tooltipPaint.textSize = h * 0.025f
        tooltipPaint.color = if (dark) COLOR_TEXT else 0xFF1B2430.toInt()
        val padding = tooltipPaint.textSize * 0.9f
        val width = tooltipPaint.measureText(label) + padding * 2f
        val height = tooltipPaint.textSize * 2.0f
        val left = cx - width / 2f
        fillPaint.color = if (dark) 0xE01A2027.toInt() else 0xF2FFFFFF.toInt()
        roundRect(canvas, left, centerY - height / 2f, left + width, centerY + height / 2f, height * 0.3f, fillPaint)
        strokePaint.color = if (dark) 0x40FFFFFF else 0x33000000
        strokePaint.strokeWidth = dp(1f)
        roundRect(canvas, left, centerY - height / 2f, left + width, centerY + height / 2f, height * 0.3f, strokePaint)
        canvas.drawText(label, cx, centerY - (tooltipPaint.descent() + tooltipPaint.ascent()) / 2f, tooltipPaint)
    }

    private fun drawHintCard(canvas: Canvas, w: Float, h: Float) {
        if (!hintVisible) return
        val cardWidth = minOf(w * 0.22f, dp(420f))
        val cardHeight = h * 0.115f
        val right = w - w * 0.035f
        val left = right - cardWidth
        val bottom = h - h * 0.070f - minOf(h * 0.105f, w * 0.066f) * 1.6f - h * 0.09f
        val top = bottom - cardHeight

        fillPaint.color = 0xE5F4F6FA.toInt()
        roundRect(canvas, left, top, right, bottom, cardHeight * 0.22f, fillPaint)

        hintTitlePaint.textSize = h * 0.024f
        canvas.drawText("TV Home заменил старый экран?", (left + right) / 2f, top + cardHeight * 0.40f, hintTitlePaint)
        hintActionPaint.textSize = h * 0.024f
        canvas.drawText("Настроить как главный", (left + right) / 2f, top + cardHeight * 0.74f, hintActionPaint)
    }

    // ------------------------------------------------------------ system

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
