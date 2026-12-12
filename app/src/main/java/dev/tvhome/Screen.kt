package dev.tvhome

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.KeyEvent
import android.view.View

abstract class Screen(context: Context) : View(context) {

    protected val density: Float get() = resources.displayMetrics.density

    protected fun dp(value: Float): Float = value * density

    protected val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
    }

    protected val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    protected val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    /** Returns true when the key was consumed. */
    abstract fun handleKey(keyCode: Int, event: KeyEvent): Boolean

    open fun onShown() {}

    open fun onHidden() {}

    protected fun roundRect(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, radius: Float, paint: Paint) {
        canvas.drawRoundRect(RectF(left, top, right, bottom), radius, radius, paint)
    }

    protected fun text(textPaint: Paint, canvas: Canvas, value: String, x: Float, baseline: Float, align: Paint.Align = Paint.Align.LEFT) {
        textPaint.textAlign = align
        canvas.drawText(value, x, baseline, textPaint)
    }

    protected fun trim(paint: Paint, value: String, maxWidth: Float): String {
        if (paint.measureText(value) <= maxWidth) return value
        var end = value.length
        while (end > 1 && paint.measureText(value.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return value.substring(0, end) + "…"
    }

    companion object {
        const val COLOR_TEXT = 0xFFF2F6FA.toInt()
        const val COLOR_TEXT_DIM = 0xFFA7B4C2.toInt()
        const val COLOR_PANEL = 0x99090F16.toInt()
        const val COLOR_PANEL_LIGHT = 0xCC182432.toInt()
    }
}
