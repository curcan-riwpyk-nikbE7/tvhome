package dev.tvhome

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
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
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT
        typeface = UiFont.medium(context)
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
            rotateWallpaperIfDue()
            invalidate()
            handler.postDelayed(this, 1000L)
        }
    }

    private var themeCache: Theme? = null
    private var themeCacheId: String? = null

    /** Bundled theme from assets (cleanyourtv format), resolved once per id. */
    private fun theme(): Theme? {
        val id = prefs.themeId
        if (id == "procedural") return null
        if (themeCacheId != id) {
            themeCacheId = id
            themeCache = ThemeStore.byId(context, id)
        }
        return themeCache
    }

    private fun currentWallpaperPath(): String? {
        val theme = theme() ?: return null
        if (theme.wallpapers.isEmpty()) return null
        return theme.wallpapers[Math.floorMod(prefs.wallpaperIndex, theme.wallpapers.size)]
    }

    /** Theme rotation: `wallpaper_rotation_minutes` decides how often the picture changes. */
    private fun rotateWallpaperIfDue() {
        val theme = theme() ?: return
        if (theme.wallpapers.size < 2 || theme.rotationMinutes <= 0) return
        val now = System.currentTimeMillis()
        val last = prefs.wallpaperAt
        if (last == 0L) {
            prefs.wallpaperAt = now
            return
        }
        if (now - last < theme.rotationMinutes * 60_000L) return
        val size = theme.wallpapers.size
        val next = if (theme.shuffle) {
            (prefs.wallpaperIndex + 1 + (Math.random() * (size - 1)).toInt()) % size
        } else {
            (prefs.wallpaperIndex + 1) % size
        }
        prefs.wallpaperIndex = next
        prefs.wallpaperAt = now
    }

    private fun items(): List<Item> {
        val theme = theme()
        val pinned = theme?.dockApps.orEmpty()
            .mapNotNull { packageName -> apps.firstOrNull { it.packageName == packageName } }
        val chosen = if (pinned.size >= 2) {
            pinned
        } else {
            apps.take(prefs.dockSlots.coerceIn(1, (theme?.columns ?: 6).coerceIn(3, 8)))
        }
        val result = ArrayList<Item>()
        for (entry in chosen) result.add(Item(KIND_APP, entry, entry.label))
        result.add(Item(KIND_SETTINGS, null, "Настройки"))
        result.add(Item(KIND_MORE, null, "Все приложения"))
        return result
    }
    private val hideHint = Runnable {
        if (hintVisible) {
            hintVisible = false
            prefs.hintDismissed = true
            invalidate()
        }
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

        val theme = theme()
        val wallpaperPath = currentWallpaperPath()
        val themed = wallpaperPath?.let {
            painter.themeWallpaper(context, width, height, it, maxOf(theme?.dim ?: 0, 16))
        }
        if (themed != null) {
            canvas.drawBitmap(themed, 0f, 0f, null)
        } else {
            canvas.drawBitmap(painter.bitmap(width, height, prefs.wallpaper), 0f, 0f, null)
        }
        // Soft scrims keep text and glass readable over bright wallpapers.
        val centerScrim = Paint(Paint.ANTI_ALIAS_FLAG)
        centerScrim.shader = android.graphics.RadialGradient(
            w / 2f, h * 0.48f, w * 0.42f,
            intArrayOf(0x7A000000, 0x38000000, 0x00000000),
            floatArrayOf(0f, 0.6f, 1f),
            android.graphics.Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h * 0.78f, centerScrim)

        val dockScrim = Paint(Paint.ANTI_ALIAS_FLAG)
        dockScrim.shader = android.graphics.LinearGradient(
            0f, h * 0.60f, 0f, h,
            intArrayOf(0x00000000, 0x4D000000, 0x8C000000.toInt()),
            null,
            android.graphics.Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, h * 0.60f, w, h, dockScrim)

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
        val theme = theme()
        val wallpaperPath = currentWallpaperPath()
        val dark = if (wallpaperPath != null) {
            painter.assetIsDark(context, wallpaperPath)
        } else {
            painter.isDark(prefs.wallpaper)
        }

        val count = dock.size
        val gap = w * 0.010f
        val tileW = minOf(h * 0.175f, (w * 0.94f - (count - 1) * gap) / count)
        val tileH = h * 0.150f
        val padding = h * 0.024f
        val panelW = count * tileW + (count - 1) * gap + padding * 2f
        val panelH = tileH + padding * 2f
        val panelLeft = (w - panelW) / 2f
        val panelTop = h - h * 0.055f - panelH
        val panelBottom = panelTop + panelH
        val radius = panelH * 0.26f

        // dock_glass / dock_opacity from the theme config
        val opacity = (theme?.dockOpacity ?: 40).coerceIn(12, 96)
        val alpha = opacity * 255 / 100
        val panelColor = if (dark) {
            Color.argb(alpha, 0x0B, 0x11, 0x18)
        } else {
            Color.argb(alpha, 0xEF, 0xF2, 0xF6)
        }
        val accent = painter.accent(prefs.wallpaper)

        fillPaint.color = panelColor
        roundRect(canvas, panelLeft, panelTop, panelLeft + panelW, panelBottom, radius, fillPaint)
        strokePaint.color = if (dark) 0x33FFFFFF else 0x26000000
        strokePaint.strokeWidth = dp(1.2f)
        roundRect(canvas, panelLeft, panelTop, panelLeft + panelW, panelBottom, radius, strokePaint)

        val tileTop = panelTop + padding
        for (i in dock.indices) {
            val left = panelLeft + padding + i * (tileW + gap)
            val tile = RectF(left, tileTop, left + tileW, tileTop + tileH)
            val item = dock[i]
            val focused = !inActions && dockIndex == i

            fillPaint.color = when {
                focused && dark -> 0x66FFFFFF
                focused -> 0xFFFFFFFF.toInt()
                dark -> 0x1FFFFFFF
                else -> 0x14000000
            }
            roundRect(canvas, tile.left, tile.top, tile.right, tile.bottom, tileW * 0.14f, fillPaint)
            if (focused) {
                strokePaint.color = accent
                strokePaint.strokeWidth = dp(2.4f)
                roundRect(canvas, tile.left, tile.top, tile.right, tile.bottom, tileW * 0.14f, strokePaint)
            }

            val iconSize = tileH * 0.50f
            val iconRect = RectF(
                tile.centerX() - iconSize / 2f,
                tile.top + tileH * 0.13f,
                tile.centerX() + iconSize / 2f,
                tile.top + tileH * 0.13f + iconSize,
            )
            val labelSize = minOf(h * 0.021f, tileW * 0.11f)
            labelPaint.textSize = labelSize
            labelPaint.color = if (dark) 0xFFFFFFFF.toInt() else 0xFF1B2430.toInt()

            when (item.kind) {
                KIND_APP -> {
                    val bitmap = item.entry?.let { icons.icon(it) }
                    if (bitmap != null) {
                        canvas.drawBitmap(bitmap, null, iconRect, null)
                    } else {
                        fillPaint.color = if (dark) 0x33FFFFFF else 0xFFDCE3EC.toInt()
                        roundRect(canvas, iconRect.left, iconRect.top, iconRect.right, iconRect.bottom, iconSize * 0.26f, fillPaint)
                        letterPaint.color = if (dark) 0xF2EDF3F8.toInt() else 0xFF2A3138.toInt()
                        letterPaint.textSize = iconSize * 0.46f
                        val title = item.entry?.label?.take(1)?.uppercase(Locale.getDefault()) ?: "?"
                        val baseline = iconRect.centerY() - (letterPaint.descent() + letterPaint.ascent()) / 2f
                        canvas.drawText(title, iconRect.centerX(), baseline, letterPaint)
                    }
                }
                KIND_SETTINGS -> {
                    fillPaint.color = if (dark) 0x26FFFFFF else 0xFFDCE3EC.toInt()
                    roundRect(canvas, iconRect.left, iconRect.top, iconRect.right, iconRect.bottom, iconSize * 0.26f, fillPaint)
                    glyphPaint.color = if (dark) 0xF2EDF3F8.toInt() else 0xFF2A3138.toInt()
                    drawGearGlyph(canvas, iconRect.centerX(), iconRect.centerY(), iconSize * 0.62f)
                }
                else -> {
                    fillPaint.color = if (dark) 0x26FFFFFF else 0xFFDCE3EC.toInt()
                    roundRect(canvas, iconRect.left, iconRect.top, iconRect.right, iconRect.bottom, iconSize * 0.26f, fillPaint)
                    fillPaint.color = if (dark) 0xF2EDF3F8.toInt() else 0xFF2A3138.toInt()
                    val dot = iconSize * 0.075f
                    for (k in -1..1) {
                        canvas.drawCircle(iconRect.centerX() + k * dot * 2.6f, iconRect.centerY(), dot, fillPaint)
                    }
                }
            }

            val text = trim(labelPaint, item.label, tileW * 0.92f)
            canvas.drawText(text, tile.centerX(), tile.top + tileH * 0.88f, labelPaint)
        }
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
