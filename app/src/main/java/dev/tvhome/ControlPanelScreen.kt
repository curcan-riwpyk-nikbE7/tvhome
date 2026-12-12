package dev.tvhome

import android.app.ActivityManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast

/** "Пункт управления": quick settings grid, opened from the home screen. */
class ControlPanelScreen(
    context: Context,
    private val prefs: Prefs,
    private val painter: WallpaperPainter,
) : Screen(context) {

    private companion object {
        const val TILE_WIFI = 0
        const val TILE_BLUETOOTH = 1
        const val TILE_MEMORY = 2
        const val TILE_EVENING = 3
        const val TILE_SOUND = 4
        const val TILE_UPDATE = 5
        const val TILE_HOME = 6
        const val TILE_TV = 7
        const val TILE_INPUTS = 8
        const val TILE_CHANNELS = 9
    }

    private val tiles = listOf(
        Tile(TILE_WIFI, "Wi-Fi"),
        Tile(TILE_BLUETOOTH, "Bluetooth"),
        Tile(TILE_MEMORY, "Память"),
        Tile(TILE_EVENING, "Вечерний фон"),
        Tile(TILE_SOUND, "Звук"),
        Tile(TILE_UPDATE, "Обновления"),
        Tile(TILE_HOME, "Главный экран"),
        Tile(TILE_TV, "Настройки ТВ"),
        Tile(TILE_INPUTS, "Входы ТВ"),
        Tile(TILE_CHANNELS, "ТВ-каналы"),
    )

    private class Tile(val kind: Int, val title: String)

    private var index = 0

    private val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.LEFT
    }
    private val tileTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val tileSubtitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private fun columns() = 2

    override fun handleKey(keyCode: Int, event: KeyEvent): Boolean {
        val cols = columns()
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (index % cols > 0) index--
                invalidate()
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (index % cols < cols - 1 && index + 1 < tiles.size) index++
                invalidate()
                true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (index - cols >= 0) index -= cols
                invalidate()
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (index + cols < tiles.size) index += cols
                invalidate()
                true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                activate(tiles[index].kind)
                true
            }
            else -> false
        }
    }

    private fun activate(kind: Int) {
        when (kind) {
            TILE_WIFI -> open(Settings.ACTION_WIFI_SETTINGS)
            TILE_BLUETOOTH -> open(Settings.ACTION_BLUETOOTH_SETTINGS)
            TILE_MEMORY -> Toast.makeText(context, memorySummary(), Toast.LENGTH_SHORT).show()
            TILE_EVENING -> {
                prefs.eveningDim = !prefs.eveningDim
                invalidate()
            }
            TILE_SOUND -> adjustVolume()
            TILE_UPDATE -> Toast.makeText(context, "Установлена версия ${version()}. Обновлений нет.", Toast.LENGTH_SHORT).show()
            TILE_HOME -> open(Settings.ACTION_HOME_SETTINGS)
            TILE_TV -> open(Settings.ACTION_SETTINGS)
            TILE_INPUTS -> open("android.settings.TV_INPUT_SETTINGS", Settings.ACTION_SETTINGS)
            TILE_CHANNELS -> Toast.makeText(context, "ТВ-каналы: системный tuner на этом устройстве недоступен", Toast.LENGTH_SHORT).show()
        }
    }

    private fun open(action: String, fallback: String? = null) {
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val ok = runCatching { context.startActivity(intent) }.isSuccess
        if (!ok && fallback != null) {
            runCatching {
                context.startActivity(Intent(fallback).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        if (!ok && fallback == null) {
            Toast.makeText(context, "Экран недоступен на этом устройстве", Toast.LENGTH_SHORT).show()
        }
    }

    private fun adjustVolume() {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
        invalidate()
    }

    private fun volumePercent(): Int {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max
    }

    private fun memorySummary(): String {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val totalMb = info.totalMem / (1024 * 1024)
        val availMb = info.availMem / (1024 * 1024)
        return "Занято $totalMb МБ всего, свободно $availMb МБ"
    }

    private fun memoryPercent(): Int {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        if (info.totalMem == 0L) return 0
        return ((info.totalMem - info.availMem) * 100 / info.totalMem).toInt()
    }

    private fun isWifiConnected(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }.getOrDefault(false)

    private fun isBluetoothOn(): Boolean = runCatching {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        manager.adapter?.isEnabled == true
    }.getOrDefault(false)

    private fun version(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.1.0"
    }.getOrDefault("0.1.0")

    private fun subtitle(kind: Int): String = when (kind) {
        TILE_WIFI -> if (isWifiConnected()) "Подключён" else "Не подключён"
        TILE_BLUETOOTH -> if (isBluetoothOn()) "Включён" else "Выключен"
        TILE_MEMORY -> "Занято ${memoryPercent()}%"
        TILE_EVENING -> if (prefs.eveningDim) "Включено" else "Выключено"
        TILE_SOUND -> "${volumePercent()}% · громкость"
        TILE_UPDATE -> "Проверить версию"
        TILE_HOME -> "Настройки лаунчера"
        TILE_TV -> "Системные параметры"
        TILE_INPUTS -> "Источники сигнала"
        else -> "Список каналов"
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawBitmap(painter.bitmap(width, height, prefs.wallpaper), 0f, 0f, null)
        fillPaint.color = 0x73101418
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        val panelW = minOf(w * 0.46f, dp(640f))
        val panelLeft = (w - panelW) / 2f
        val panelRight = panelLeft + panelW
        val panelTop = h * 0.06f
        val cols = columns()
        val tileH = h * 0.105f
        val gap = panelW * 0.025f
        val gridTop = panelTop + h * 0.085f
        val rows = (tiles.size + cols - 1) / cols
        val panelBottom = gridTop + rows * (tileH + gap * 0.7f) + h * 0.055f

        panelPaint.color = 0xF2DCE4EE.toInt()
        roundRect(canvas, panelLeft, panelTop, panelRight, panelBottom, panelW * 0.035f, panelPaint)
        panelPaint.style = Paint.Style.STROKE
        panelPaint.color = 0x33FFFFFF
        panelPaint.strokeWidth = dp(1f)
        roundRect(canvas, panelLeft, panelTop, panelRight, panelBottom, panelW * 0.035f, panelPaint)
        panelPaint.style = Paint.Style.FILL

        titlePaint.color = 0xFF1B2430.toInt()
        titlePaint.textSize = h * 0.034f
        canvas.drawText("Пункт управления", panelLeft + panelW * 0.055f, panelTop + h * 0.055f, titlePaint)

        val margin = panelW * 0.055f
        val tileW = (panelW - margin * 2f - gap) / cols
        val accent = 0xFF3E6FA8.toInt()

        tiles.forEachIndexed { i, tile ->
            val col = i % cols
            val row = i / cols
            val left = panelLeft + margin + col * (tileW + gap)
            val top = gridTop + row * (tileH + gap * 0.7f)
            val right = left + tileW
            val bottom = top + tileH
            val focused = i == index

            panelPaint.color = if (focused) 0xFFFFFFFF.toInt() else 0x66FFFFFF
            roundRect(canvas, left, top, right, bottom, tileH * 0.18f, panelPaint)
            if (focused) {
                panelPaint.style = Paint.Style.STROKE
                panelPaint.color = accent
                panelPaint.strokeWidth = dp(2f)
                roundRect(canvas, left, top, right, bottom, tileH * 0.18f, panelPaint)
                panelPaint.style = Paint.Style.FILL
            }

            val iconSize = tileH * 0.30f
            val iconCy = top + tileH * 0.32f
            drawTileIcon(canvas, tile.kind, left + tileW / 2f, iconCy, iconSize, accent)

            tileTitle.color = 0xFF1B2430.toInt()
            tileTitle.textSize = h * 0.024f
            canvas.drawText(tile.title, left + tileW / 2f, top + tileH * 0.66f, tileTitle)

            tileSubtitle.color = 0xFF5D6B7A.toInt()
            tileSubtitle.textSize = h * 0.019f
            canvas.drawText(subtitle(tile.kind), left + tileW / 2f, top + tileH * 0.86f, tileSubtitle)
        }

        hintPaint.color = 0xFF6B7887.toInt()
        hintPaint.textSize = h * 0.019f
        canvas.drawText(
            "OK — открыть   ·   Назад — закрыть",
            panelLeft + panelW / 2f,
            panelBottom - h * 0.022f,
            hintPaint,
        )
    }

    private fun drawTileIcon(canvas: Canvas, kind: Int, cx: Float, cy: Float, size: Float, color: Int) {
        glyph.color = color
        glyph.strokeWidth = size * 0.11f
        glyph.style = Paint.Style.STROKE
        when (kind) {
            TILE_WIFI -> {
                val baseY = cy + size * 0.30f
                for (i in 0..2) {
                    val r = size * (0.56f - i * 0.17f)
                    canvas.drawArc(RectF(cx - r, baseY - r, cx + r, baseY + r), 225f, 90f, false, glyph)
                }
                glyph.style = Paint.Style.FILL
                canvas.drawCircle(cx, baseY, size * 0.075f, glyph)
            }
            TILE_BLUETOOTH -> {
                val top = cy - size * 0.42f
                val bottom = cy + size * 0.42f
                canvas.drawLine(cx, top, cx, bottom, glyph)
                canvas.drawLine(cx, top, cx + size * 0.26f, cy - size * 0.16f, glyph)
                canvas.drawLine(cx + size * 0.26f, cy - size * 0.16f, cx - size * 0.20f, cy + size * 0.12f, glyph)
                canvas.drawLine(cx, bottom, cx + size * 0.26f, cy + size * 0.16f, glyph)
                canvas.drawLine(cx + size * 0.26f, cy + size * 0.16f, cx - size * 0.20f, cy - size * 0.12f, glyph)
            }
            TILE_MEMORY -> {
                canvas.drawRoundRect(
                    RectF(cx - size * 0.32f, cy - size * 0.32f, cx + size * 0.32f, cy + size * 0.32f),
                    size * 0.10f, size * 0.10f, glyph,
                )
                for (i in -1..1) {
                    canvas.drawLine(cx + i * size * 0.18f, cy - size * 0.46f, cx + i * size * 0.18f, cy - size * 0.32f, glyph)
                    canvas.drawLine(cx + i * size * 0.18f, cy + size * 0.32f, cx + i * size * 0.18f, cy + size * 0.46f, glyph)
                }
            }
            TILE_EVENING -> {
                glyph.style = Paint.Style.FILL
                canvas.drawCircle(cx, cy, size * 0.34f, glyph)
                glyph.color = 0xF2DCE4EE.toInt()
                canvas.drawCircle(cx + size * 0.20f, cy - size * 0.14f, size * 0.30f, glyph)
            }
            TILE_SOUND -> {
                glyph.style = Paint.Style.FILL
                val path = android.graphics.Path().apply {
                    moveTo(cx - size * 0.34f, cy - size * 0.14f)
                    lineTo(cx - size * 0.16f, cy - size * 0.14f)
                    lineTo(cx + size * 0.06f, cy - size * 0.36f)
                    lineTo(cx + size * 0.06f, cy + size * 0.36f)
                    lineTo(cx - size * 0.16f, cy + size * 0.14f)
                    lineTo(cx - size * 0.34f, cy + size * 0.14f)
                    close()
                }
                canvas.drawPath(path, glyph)
                glyph.style = Paint.Style.STROKE
                for (i in 0..1) {
                    val r = size * (0.22f + i * 0.16f)
                    canvas.drawArc(RectF(cx + size * 0.02f - r, cy - r, cx + size * 0.02f + r, cy + r), -50f, 100f, false, glyph)
                }
            }
            TILE_UPDATE -> {
                canvas.drawArc(
                    RectF(cx - size * 0.34f, cy - size * 0.34f, cx + size * 0.34f, cy + size * 0.34f),
                    -40f, 280f, false, glyph,
                )
                glyph.style = Paint.Style.FILL
                val arrow = android.graphics.Path().apply {
                    moveTo(cx + size * 0.46f, cy - size * 0.10f)
                    lineTo(cx + size * 0.22f, cy - size * 0.32f)
                    lineTo(cx + size * 0.46f, cy - size * 0.34f)
                    close()
                }
                canvas.drawPath(arrow, glyph)
            }
            TILE_HOME -> {
                val path = android.graphics.Path().apply {
                    moveTo(cx - size * 0.42f, cy)
                    lineTo(cx, cy - size * 0.38f)
                    lineTo(cx + size * 0.42f, cy)
                    lineTo(cx + size * 0.28f, cy)
                    lineTo(cx + size * 0.28f, cy + size * 0.36f)
                    lineTo(cx - size * 0.28f, cy + size * 0.36f)
                    lineTo(cx - size * 0.28f, cy)
                    close()
                }
                canvas.drawPath(path, glyph)
            }
            TILE_TV -> {
                canvas.drawCircle(cx, cy, size * 0.22f, glyph)
                for (i in 0 until 6) {
                    val a = Math.toRadians(i * 60.0)
                    canvas.drawLine(
                        cx + (size * 0.30f * kotlin.math.cos(a)).toFloat(),
                        cy + (size * 0.30f * kotlin.math.sin(a)).toFloat(),
                        cx + (size * 0.44f * kotlin.math.cos(a)).toFloat(),
                        cy + (size * 0.44f * kotlin.math.sin(a)).toFloat(),
                        glyph,
                    )
                }
            }
            TILE_INPUTS -> {
                canvas.drawRoundRect(
                    RectF(cx - size * 0.42f, cy - size * 0.30f, cx + size * 0.42f, cy + size * 0.22f),
                    size * 0.08f, size * 0.08f, glyph,
                )
                canvas.drawLine(cx, cy + size * 0.22f, cx, cy + size * 0.40f, glyph)
                canvas.drawLine(cx - size * 0.20f, cy + size * 0.40f, cx + size * 0.20f, cy + size * 0.40f, glyph)
            }
            else -> {
                canvas.drawRoundRect(
                    RectF(cx - size * 0.40f, cy - size * 0.28f, cx + size * 0.40f, cy + size * 0.30f),
                    size * 0.08f, size * 0.08f, glyph,
                )
                canvas.drawLine(cx - size * 0.18f, cy + size * 0.12f, cx + size * 0.18f, cy + size * 0.12f, glyph)
            }
        }
        glyph.style = Paint.Style.STROKE
    }
}
