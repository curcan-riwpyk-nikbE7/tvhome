package dev.tvhome

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.widget.Toast
import java.text.Collator
import java.util.Locale

data class AppEntry(
    val label: String,
    val packageName: String,
    val component: ComponentName,
    val intent: Intent?,
)

/**
 * Loads every launchable app. Leanback launchers are preferred; a plain
 * LAUNCHER activity is used as a fallback so phone-only apps still show up.
 */
object LauncherApps {

    fun load(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val found = LinkedHashMap<String, AppEntry>()

        fun scan(category: String, leanback: Boolean) {
            val intent = Intent(Intent.ACTION_MAIN, null)
                .addCategory(category)
            val resolved = runCatching {
                pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            }.getOrDefault(emptyList())

            for (info in resolved) {
                val pkg = info.activityInfo?.packageName ?: continue
                if (pkg == context.packageName) continue
                if (found.containsKey(pkg)) continue
                val component = ComponentName(pkg, info.activityInfo.name)
                val launch = if (leanback) {
                    pm.getLeanbackLaunchIntentForPackage(pkg)
                        ?: pm.getLaunchIntentForPackage(pkg)
                } else {
                    pm.getLaunchIntentForPackage(pkg)
                } ?: Intent(Intent.ACTION_MAIN).apply {
                    addCategory(category)
                    setComponent(component)
                }
                found[pkg] = AppEntry(
                    label = info.loadLabel(pm).toString(),
                    packageName = pkg,
                    component = component,
                    intent = launch,
                )
            }
        }

        scan("android.intent.category.LEANBACK_LAUNCHER", true)
        scan("android.intent.category.LAUNCHER", false)

        val collator = Collator.getInstance(Locale("ru", "RU"))
        return found.values.sortedWith { a, b -> collator.compare(a.label, b.label) }
    }

    fun launch(context: Context, entry: AppEntry) {
        val intent = entry.intent?.let { Intent(it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        if (intent == null) {
            Toast.makeText(context, "Не удалось открыть ${entry.label}", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "Приложение недоступно", Toast.LENGTH_SHORT).show()
        }
    }

    fun openSystemSettings(context: Context) {
        val intent = Intent(android.provider.Settings.ACTION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }
}

/** Caches app icons as bitmaps so onDraw stays cheap. */
class IconCache(private val context: Context) {
    private val cache = HashMap<String, Bitmap?>()

    /** Returns null when the app has no icon or the launcher drew a blank one. */
    fun icon(entry: AppEntry): Bitmap? = cache.getOrPut(entry.packageName) {
        try {
            val bitmap = context.packageManager.getActivityIcon(entry.component).toBitmap(128, 128)
            if (isBlank(bitmap)) null else bitmap
        } catch (_: Exception) {
            null
        }
    }

    /** A fully transparent or fully white bitmap means the icon is useless. */
    private fun isBlank(bitmap: Bitmap): Boolean {
        var visible = 0
        var colored = 0
        var x = 0
        while (x < bitmap.width) {
            var y = 0
            while (y < bitmap.height) {
                val pixel = bitmap.getPixel(x, y)
                val alpha = (pixel ushr 24) and 0xFF
                if (alpha > 8) {
                    visible++
                    val r = (pixel shr 16) and 0xFF
                    val g = (pixel shr 8) and 0xFF
                    val b = pixel and 0xFF
                    if (r < 245 || g < 245 || b < 245) colored++
                }
                y += 8
            }
            x += 8
        }
        if (visible == 0) return true
        return colored * 100 / visible < 2
    }

    private fun Drawable.toBitmap(width: Int, height: Int): Bitmap {
        if (this is BitmapDrawable && bitmap != null) {
            return Bitmap.createScaledBitmap(bitmap, width, height, true)
        }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        setBounds(0, 0, width, height)
        draw(canvas)
        return bitmap
    }
}
