package dev.tvhome

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.KeyEvent

/** Premium placeholder: what the paid tier is planned to include. */
class PremiumScreen(
    context: Context,
    private val painter: WallpaperPainter,
    private val prefs: Prefs,
) : Screen(context) {

    private val rows = listOf(
        "Видеообои и свои фото" to "слайдшоу, импорт из галереи",
        "Эффект глубины" to "разбор фото на слои на самом ТВ",
        "Профили и расписания" to "свои часы, обои и приложения",
        "Виджеты" to "погода, календарь, состояние ТВ",
        "Дополнительные часы" to "новые циферблаты и раскладки",
    )

    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFC9D8E6.toInt()
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val rowTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val rowSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF9FB0C0.toInt()
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x99A7B4C2.toInt()
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }

    override fun handleKey(keyCode: Int, event: KeyEvent): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_BACK,
        -> true
        else -> false
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawBitmap(painter.bitmap(width, height, prefs.wallpaper), 0f, 0f, null)
        fillPaint.color = 0xD9070B10.toInt()
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        val accent = painter.accent(prefs.wallpaper)
        val left = w * 0.08f

        titlePaint.textSize = h * 0.070f
        canvas.drawText("Premium", left, h * 0.13f, titlePaint)

        subPaint.textSize = h * 0.028f
        canvas.drawText("Пока всё бесплатно: это план платных возможностей", left, h * 0.175f, subPaint)

        var y = h * 0.27f
        for ((title, sub) in rows) {
            fillPaint.color = 0x73070B10
            roundRect(canvas, left - dp(12f), y - h * 0.045f, w - left + dp(12f), y + h * 0.055f, h * 0.02f, fillPaint)
            fillPaint.color = accent
            roundRect(canvas, left - dp(12f), y - h * 0.020f, left - dp(8f), y + h * 0.030f, dp(2f), fillPaint)

            rowTitle.textSize = h * 0.032f
            canvas.drawText(title, left + dp(8f), y + h * 0.002f, rowTitle)
            rowSub.textSize = h * 0.024f
            canvas.drawText(sub, left + dp(8f), y + h * 0.040f, rowSub)
            y += h * 0.115f
        }

        hintPaint.textSize = h * 0.024f
        canvas.drawText("Назад — закрыть", w / 2f, h * 0.955f, hintPaint)
    }
}
