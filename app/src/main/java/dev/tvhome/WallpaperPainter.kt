package dev.tvhome

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Procedurally painted wallpapers. No bitmap assets: every theme is drawn with
 * gradients and simple geometry, so the APK stays small and there is nothing to
 * license.
 */
class WallpaperPainter(private val context: android.content.Context) {

    private var cached: Bitmap? = null
    private var cachedW = 0
    private var cachedH = 0
    private var cachedTheme = -1
    private var noise: Bitmap? = null
    private val darkCache = HashMap<Int, Boolean>()
    private var photo: Bitmap? = null
    private var photoLoaded = false

    fun count(): Int = 5

    fun name(index: Int): String = when (index % count()) {
        0 -> "Сумерки"
        1 -> "Аврора"
        2 -> "Геометрия"
        3 -> "Ночь"
        else -> "Фото"
    }

    fun accent(index: Int): Int = when (index % count()) {
        0 -> Color.rgb(0x7F, 0xD1, 0xFF)
        1 -> Color.rgb(0x6E, 0xE7, 0xC4)
        2 -> Color.rgb(0xFF, 0xB8, 0x6B)
        3 -> Color.rgb(0x9C, 0xB4, 0xFF)
        else -> Color.rgb(0xC9, 0xD8, 0xFF)
    }

    /** Theme wallpaper from assets, center-cropped, dimmed and grained. Two bitmaps are kept. */
    private val themeCache = object : LinkedHashMap<String, Bitmap>(2, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>): Boolean = size > 2
    }

    fun themeWallpaper(context: android.content.Context, width: Int, height: Int, assetPath: String, dimPercent: Int): Bitmap? {
        val key = "$assetPath@${width}x$height@$dimPercent"
        themeCache[key]?.let { return it }
        val image = runCatching {
            context.assets.open(assetPath).use { BitmapFactory.decodeStream(it) }
        }.getOrNull() ?: return null

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.BLACK)
        val scale = maxOf(width.toFloat() / image.width, height.toFloat() / image.height)
        val dw = image.width * scale
        val dh = image.height * scale
        canvas.drawBitmap(
            image,
            null,
            RectF((width - dw) / 2f, (height - dh) / 2f, (width + dw) / 2f, (height + dh) / 2f),
            Paint(Paint.FILTER_BITMAP_FLAG),
        )
        if (dimPercent > 0) {
            val paint = Paint()
            paint.color = Color.argb(dimPercent * 255 / 100, 0, 0, 0)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        }
        grain(canvas, width, height)
        themeCache[key] = bitmap
        return bitmap
    }

    /** True when a bundled wallpaper is dark, so the dock can pick glass or ink. */
    private val assetDarkCache = HashMap<String, Boolean>()

    fun assetIsDark(context: android.content.Context, assetPath: String): Boolean {
        assetDarkCache[assetPath]?.let { return it }
        val image = runCatching {
            context.assets.open(assetPath).use { BitmapFactory.decodeStream(it) }
        }.getOrNull() ?: return true
        val sample = Bitmap.createBitmap(24, 14, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sample)
        val scale = maxOf(sample.width / image.width.toFloat(), sample.height / image.height.toFloat())
        val dw = image.width * scale
        val dh = image.height * scale
        canvas.drawBitmap(
            image,
            null,
            RectF((sample.width - dw) / 2f, (sample.height - dh) / 2f, (sample.width + dw) / 2f, (sample.height + dh) / 2f),
            Paint(Paint.FILTER_BITMAP_FLAG),
        )
        var total = 0.0
        var counted = 0
        val from = (sample.height * 0.6f).toInt()
        for (x in 0 until sample.width) {
            for (y in from until sample.height) {
                val pixel = sample.getPixel(x, y)
                total += 0.2126 * ((pixel shr 16) and 0xFF) + 0.7152 * ((pixel shr 8) and 0xFF) + 0.0722 * (pixel and 0xFF)
                counted++
            }
        }
        sample.recycle()
        val dark = total / counted.coerceAtLeast(1) < 120
        assetDarkCache[assetPath] = dark
        return dark
    }

    /** True when the wallpaper is mostly dark: the dock then uses a dark panel. */
    fun isDark(theme: Int): Boolean {
        val t = theme % count()
        darkCache[t]?.let { return it }
        val dark = if (t != 4) {
            true
        } else {
            val image = photoBitmap() ?: return true
            val sample = Bitmap.createBitmap(24, 14, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(sample)
            val scale = maxOf(sample.width / image.width.toFloat(), sample.height / image.height.toFloat())
            val dw = image.width * scale
            val dh = image.height * scale
            canvas.drawBitmap(
                image,
                null,
                RectF((sample.width - dw) / 2f, (sample.height - dh) / 2f, (sample.width + dw) / 2f, (sample.height + dh) / 2f),
                Paint(Paint.FILTER_BITMAP_FLAG),
            )
            var total = 0.0
            var count = 0
            for (x in 0 until sample.width) {
                for (y in 0 until sample.height) {
                    val pixel = sample.getPixel(x, y)
                    val r = (pixel shr 16) and 0xFF
                    val g = (pixel shr 8) and 0xFF
                    val b = pixel and 0xFF
                    total += 0.2126 * r + 0.7152 * g + 0.0722 * b
                    count++
                }
            }
            sample.recycle()
            total / count.coerceAtLeast(1) < 110
        }
        darkCache[t] = dark
        return dark
    }

    /** Optional photo wallpaper shipped in assets/wallpapers/photo.jpg. */
    private fun photoBitmap(): Bitmap? {
        if (photoLoaded) return photo
        photoLoaded = true
        photo = runCatching {
            context.assets.open("wallpapers/photo.jpg").use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
        return photo
    }

    fun bitmap(width: Int, height: Int, theme: Int): Bitmap {
        val t = theme % count()
        val current = cached
        if (current != null && cachedW == width && cachedH == height && cachedTheme == t) {
            return current
        }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        when (t) {
            0 -> dusk(canvas, width, height)
            1 -> aurora(canvas, width, height)
            2 -> geometry(canvas, width, height)
            3 -> night(canvas, width, height)
            else -> {
                val image = photoBitmap()
                if (image != null) drawPhoto(canvas, width, height, image) else dusk(canvas, width, height)
            }
        }
        grain(canvas, width, height)
        vignette(canvas, width, height)
        cached = bitmap
        cachedW = width
        cachedH = height
        cachedTheme = t
        return bitmap
    }

    private fun drawPhoto(canvas: Canvas, w: Int, h: Int, image: Bitmap) {
        val scale = maxOf(w.toFloat() / image.width, h.toFloat() / image.height)
        val dw = image.width * scale
        val dh = image.height * scale
        val left = (w - dw) / 2f
        val top = (h - dh) / 2f
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { isFilterBitmap = true }
        canvas.drawBitmap(image, null, RectF(left, top, left + dw, top + dh), paint)

        val scrim = Paint(Paint.ANTI_ALIAS_FLAG)
        scrim.shader = LinearGradient(
            0f, 0f, 0f, h * 0.55f,
            intArrayOf(0x4D000000, 0x1A000000, 0x00000000),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h * 0.55f, scrim)
    }

    private fun Paint.fill(color: Int): Paint = apply {
        style = Paint.Style.FILL
        this.color = color
        shader = null
    }

    private fun gradientPaint(): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isDither = true
    }

    private fun dusk(canvas: Canvas, w: Int, h: Int) {
        val paint = gradientPaint()
        paint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(
                Color.rgb(0x0A, 0x10, 0x18),
                Color.rgb(0x10, 0x1B, 0x27),
                Color.rgb(0x18, 0x2A, 0x3A),
                Color.rgb(0x2E, 0x47, 0x5C),
            ),
            floatArrayOf(0f, 0.35f, 0.72f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        // low sun glow
        paint.shader = RadialGradient(
            w * 0.72f, h * 0.94f, w * 0.55f,
            intArrayOf(0x55FFB36B, 0x1CFF8A4C, 0x00000000),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        val horizon = h * 0.78f
        val sunX = w * 0.78f
        val sunY = horizon - h * 0.165f

        // sun glow
        paint.shader = RadialGradient(
            sunX, sunY, w * 0.34f,
            intArrayOf(0x66FFC98A, 0x22FF9F5A, 0x00000000),
            floatArrayOf(0f, 0.35f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null
        paint.color = 0xFFFFE6C2.toInt()
        canvas.drawCircle(sunX, sunY, h * 0.020f, paint)

        // far ridge
        val farRidge = Path().apply {
            moveTo(-w * 0.05f, horizon)
            quadTo(w * 0.12f, horizon - h * 0.085f, w * 0.27f, horizon - h * 0.028f)
            quadTo(w * 0.42f, horizon - h * 0.004f, w * 0.56f, horizon - h * 0.055f)
            quadTo(w * 0.72f, horizon - h * 0.115f, w * 0.90f, horizon - h * 0.035f)
            quadTo(w * 1.00f, horizon - h * 0.006f, w * 1.05f, horizon)
            lineTo(w * 1.05f, h.toFloat())
            lineTo(-w * 0.05f, h.toFloat())
            close()
        }
        paint.shader = LinearGradient(
            0f, horizon - h * 0.12f, 0f, h.toFloat(),
            intArrayOf(0xFF12202C.toInt(), 0xFF0B141C.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(farRidge, paint)

        // near ridge, darker and flatter
        val nearRidge = Path().apply {
            moveTo(-w * 0.05f, horizon + h * 0.055f)
            quadTo(w * 0.22f, horizon - h * 0.010f, w * 0.46f, horizon + h * 0.050f)
            quadTo(w * 0.70f, horizon + h * 0.100f, w * 1.05f, horizon + h * 0.035f)
            lineTo(w * 1.05f, h.toFloat())
            lineTo(-w * 0.05f, h.toFloat())
            close()
        }
        paint.shader = LinearGradient(
            0f, horizon, 0f, h.toFloat(),
            intArrayOf(0xFF070C12.toInt(), 0xFF03060A.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(nearRidge, paint)

        // haze just above the ridge
        paint.shader = LinearGradient(
            0f, horizon - h * 0.12f, 0f, horizon + h * 0.05f,
            intArrayOf(0x00000000, 0x1EFFB07A, 0x00000000),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, horizon - h * 0.12f, w.toFloat(), horizon + h * 0.05f, paint)
    }

    private fun aurora(canvas: Canvas, w: Int, h: Int) {
        val paint = gradientPaint()
        paint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(Color.rgb(0x03, 0x06, 0x0B), Color.rgb(0x07, 0x10, 0x19), Color.rgb(0x0A, 0x16, 0x1C)),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        stars(canvas, w, h, 140, 0x88FFFFFF.toInt())

        val ribbons = arrayOf(
            Triple(0x666EE7C4.toInt(), 0.24f, 0.032f),
            Triple(0x5A7FD1FF.toInt(), 0.15f, 0.024f),
            Triple(0x4C8A7CFF, 0.33f, 0.028f),
        )
        for ((color, y, height) in ribbons) {
            val path = Path()
            val steps = 48
            val top = FloatArray(steps + 1)
            val bottom = FloatArray(steps + 1)
            for (i in 0..steps) {
                val t = i / steps.toFloat()
                val x = -w * 0.1f + t * w * 1.2f
                val wave = sin(t * 5.2f + y * 17f) * 0.5f + sin(t * 1.9f + y * 6f) * 0.5f
                top[i] = h * (y + 0.10f * wave)
                bottom[i] = top[i] + h * height
            }
            path.moveTo(-w * 0.1f, top[0])
            for (i in 1..steps) path.lineTo(-w * 0.1f + (i / steps.toFloat()) * w * 1.2f, top[i])
            for (i in steps downTo 0) path.lineTo(-w * 0.1f + (i / steps.toFloat()) * w * 1.2f, bottom[i])
            path.close()
            paint.shader = LinearGradient(
                0f, h * (y - 0.06f), 0f, h * (y + 0.12f),
                intArrayOf(0x00000000, color, color, 0x00000000),
                floatArrayOf(0f, 0.42f, 0.58f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawPath(path, paint)
        }

        paint.shader = LinearGradient(
            0f, h * 0.80f, 0f, h.toFloat(),
            intArrayOf(0x00000000, 0xFF05090D.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, h * 0.80f, w.toFloat(), h.toFloat(), paint)
    }

    private fun geometry(canvas: Canvas, w: Int, h: Int) {
        val paint = gradientPaint()
        paint.color = Color.rgb(0x0C, 0x10, 0x16)
        paint.shader = null
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        paint.shader = LinearGradient(
            w * 0.1f, h * 0.1f, w * 0.8f, h * 0.9f,
            intArrayOf(0xFF1B2A3A.toInt(), 0xFF0F1720.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.save()
        canvas.rotate(-18f, w * 0.5f, h * 0.5f)
        canvas.drawRect(w * -0.1f, h * 0.16f, w * 1.1f, h * 0.34f, paint)
        paint.shader = LinearGradient(
            0f, h * 0.42f, w.toFloat(), h * 0.62f,
            intArrayOf(0x55FFB86B, 0x11FFB86B),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(w * -0.1f, h * 0.44f, w * 1.1f, h * 0.56f, paint)
        paint.shader = LinearGradient(
            0f, h * 0.66f, w.toFloat(), h * 0.9f,
            intArrayOf(0xFF16222E.toInt(), 0xFF0A1016.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(w * -0.1f, h * 0.64f, w * 1.1f, h * 1.1f, paint)
        canvas.restore()

        paint.shader = RadialGradient(
            w * 0.2f, h * 0.15f, w * 0.6f,
            intArrayOf(0x33101820, 0x00000000),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    }

    private fun night(canvas: Canvas, w: Int, h: Int) {
        val paint = gradientPaint()
        paint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(Color.rgb(0x03, 0x05, 0x09), Color.rgb(0x08, 0x0E, 0x1A), Color.rgb(0x0B, 0x14, 0x22)),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        stars(canvas, w, h, 220, 0x99FFFFFF.toInt())

        paint.shader = RadialGradient(
            w * 0.78f, h * 0.22f, w * 0.22f,
            intArrayOf(0x88AFC6FF.toInt(), 0x22AFC6FF, 0x00000000),
            floatArrayOf(0f, 0.3f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = RadialGradient(
            w * 0.78f, h * 0.22f, w * 0.035f,
            intArrayOf(0xFFF2F6FF.toInt(), 0xCCE4ECFF.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(w * 0.78f, h * 0.22f, w * 0.035f, paint)

        // water
        paint.shader = LinearGradient(
            0f, h * 0.72f, 0f, h.toFloat(),
            intArrayOf(0x00101A26, 0x9905090E.toInt(), 0xEE04070B.toInt()),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, h * 0.72f, w.toFloat(), h.toFloat(), paint)

        // moonlight shimmering on the water surface
        paint.shader = null
        val random = Random(29)
        for (i in 0 until 40) {
            val t = i / 40f
            val y = h * (0.73f + t * 0.26f)
            val width = w * (0.03f + 0.11f * t) * (0.5f + random.nextFloat())
            val centerX = w * 0.78f + (random.nextFloat() - 0.5f) * w * 0.10f * (0.4f + t)
            val alpha = (70 * (1f - t) * (0.4f + random.nextFloat() * 0.6f)).toInt()
            paint.color = Color.argb(alpha, 0xAF, 0xC6, 0xFF)
            val thickness = h * (0.0015f + 0.002f * (1f - t))
            canvas.drawRoundRect(
                centerX - width / 2f, y, centerX + width / 2f, y + thickness,
                thickness / 2f, thickness / 2f, paint,
            )
        }
    }

    private fun stars(canvas: Canvas, w: Int, h: Int, count: Int, color: Int) {
        val paint = gradientPaint().apply {
            this.color = color
            style = Paint.Style.FILL
        }
        val random = Random(42)
        repeat(count) {
            val x = random.nextFloat() * w
            val y = random.nextFloat() * h * 0.85f
            val radius = (random.nextFloat() * 1.6f + 0.5f) * (w / 1920f).coerceAtLeast(0.6f)
            paint.alpha = (60 + random.nextInt(160))
            canvas.drawCircle(x, y, radius, paint)
        }
    }

    /** Fine grain breaks up 8-bit banding in the dark gradients. */
    private fun grain(canvas: Canvas, w: Int, h: Int) {
        val texture = noise ?: createNoise().also { noise = it }
        val paint = Paint().apply {
            shader = BitmapShader(texture, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            alpha = 12
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    }

    private fun createNoise(): Bitmap {
        val size = 96
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val random = Random(1931)
        val pixels = IntArray(size * size)
        for (i in pixels.indices) {
            val v = random.nextInt(256)
            pixels[i] = Color.argb(255, v, v, v)
        }
        bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
        return bitmap
    }

    private fun vignette(canvas: Canvas, w: Int, h: Int) {
        val paint = gradientPaint()
        paint.shader = RadialGradient(
            w * 0.5f, h * 0.45f, (w * 0.78f).coerceAtLeast(h * 0.9f),
            intArrayOf(0x00000000, 0x00000000, 0x99000000.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        val rect = RectF(0f, 0f, w.toFloat(), h.toFloat())
        canvas.drawRect(rect, paint)
    }
}
