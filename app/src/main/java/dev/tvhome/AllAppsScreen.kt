package dev.tvhome

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.KeyEvent
import java.util.Locale

/** Grid of every installed app with a paged D-pad focus model. */
class AllAppsScreen(
    context: Context,
    private val apps: List<AppEntry>,
    private val icons: IconCache,
    private val painter: WallpaperPainter,
    private val wallpaperIndex: Int,
) : Screen(context) {

    private var selected = 0

    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT_DIM
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x99A7B4C2.toInt()
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private var columns = 6
    private var rows = 3

    private fun pageSize() = columns * rows

    private fun pageCount() = ((apps.size + pageSize() - 1) / pageSize()).coerceAtLeast(1)

    private fun page() = if (apps.isEmpty()) 0 else selected / pageSize()

    override fun handleKey(keyCode: Int, event: KeyEvent): Boolean {
        if (apps.isEmpty()) return false
        val pos = selected % pageSize()
        val col = pos % columns
        val row = pos / columns
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> moveTo(selected - 1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> moveTo(selected + 1)
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (row > 0) moveTo(selected - columns)
                else moveTo(selected - pageSize() + columns * (rows - 1))
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (row < rows - 1) moveTo(selected + columns)
                else moveTo(selected + pageSize() - columns * (rows - 1))
                true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                apps.getOrNull(selected)?.let { LauncherApps.launch(context, it) }
                true
            }
            else -> false
        }
    }

    private fun moveTo(target: Int): Boolean {
        if (target in 0 until apps.size) {
            selected = target
            invalidate()
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawBitmap(painter.bitmap(width, height, wallpaperIndex), 0f, 0f, null)
        fillPaint.color = 0xC8070B10.toInt()
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        val marginX = w * 0.05f
        val accent = painter.accent(wallpaperIndex)

        titlePaint.textSize = h * 0.055f
        canvas.drawText("Все приложения", marginX, h * 0.075f, titlePaint)
        titlePaint.textSize = h * 0.028f
        titlePaint.color = COLOR_TEXT_DIM
        canvas.drawText(
            "${apps.size} · стр. ${page() + 1} из ${pageCount()}",
            w - marginX,
            h * 0.075f,
            titlePaint.also { it.textAlign = Paint.Align.RIGHT },
        )
        titlePaint.textAlign = Paint.Align.LEFT

        val areaTop = h * 0.13f
        val areaBottom = h * 0.86f
        columns = maxOf(4, ((w - marginX * 2f) / (h * 0.26f)).toInt())
        rows = 3
        val cellW = (w - marginX * 2f) / columns
        val cellH = (areaBottom - areaTop) / rows

        val first = page() * pageSize()
        for (i in 0 until pageSize()) {
            val itemIndex = first + i
            if (itemIndex >= apps.size) break
            val col = i % columns
            val row = i / columns
            val left = marginX + col * cellW
            val top = areaTop + row * cellH
            val entry = apps[itemIndex]
            val focused = itemIndex == selected

            if (focused) {
                fillPaint.color = COLOR_PANEL_LIGHT
                roundRect(
                    canvas,
                    left + cellW * 0.06f,
                    top + cellH * 0.04f,
                    left + cellW * 0.94f,
                    top + cellH * 0.96f,
                    cellH * 0.16f,
                    fillPaint,
                )
                strokePaint.color = accent
                strokePaint.strokeWidth = dp(2.2f)
                roundRect(
                    canvas,
                    left + cellW * 0.06f,
                    top + cellH * 0.04f,
                    left + cellW * 0.94f,
                    top + cellH * 0.96f,
                    cellH * 0.16f,
                    strokePaint,
                )
            }

            val iconSize = minOf(cellW * 0.44f, cellH * 0.52f)
            val cx = left + cellW / 2f
            val iconTop = top + cellH * 0.14f
            val iconRect = RectF(cx - iconSize / 2f, iconTop, cx + iconSize / 2f, iconTop + iconSize)
            val bitmap = icons.icon(entry)
            if (bitmap != null) {
                canvas.drawBitmap(bitmap, null, iconRect, null)
            } else {
                fillPaint.color = 0xFF243447.toInt()
                roundRect(canvas, iconRect.left, iconRect.top, iconRect.right, iconRect.bottom, iconSize * 0.24f, fillPaint)
                labelPaint.color = COLOR_TEXT
                labelPaint.textSize = iconSize * 0.48f
                val baseline = iconRect.centerY() - (labelPaint.descent() + labelPaint.ascent()) / 2f
                canvas.drawText(entry.label.take(1).uppercase(Locale.getDefault()), iconRect.centerX(), baseline, labelPaint)
            }

            labelPaint.color = if (focused) COLOR_TEXT else COLOR_TEXT_DIM
            labelPaint.textSize = minOf(cellW * 0.13f, cellH * 0.13f).coerceAtLeast(dp(9f))
            val text = trim(labelPaint, entry.label, cellW * 0.86f)
            canvas.drawText(text, cx, top + cellH * 0.90f, labelPaint)
        }

        hintPaint.textSize = h * 0.026f
        canvas.drawText("OK — открыть   ·   Назад — на главный экран", w / 2f, h * 0.955f, hintPaint)
    }
}
