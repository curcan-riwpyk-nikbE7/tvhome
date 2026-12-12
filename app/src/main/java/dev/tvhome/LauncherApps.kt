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

    fun icon(entry: AppEntry): Bitmap? = cache.getOrPut(entry.packageName) {
        try {
            val drawable = context.packageManager.getActivityIcon(entry.component)
            drawable.toBitmap(128, 128)
        } catch (_: Exception) {
            null
        }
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
