package dev.tvhome

import android.content.Context
import android.graphics.Color
import org.json.JSONObject

/**
 * Theme bundled from the cleanyourtv theme format (MIT, © 2026 Gathin):
 * `themes/<id>/config.json` + `themes/<id>/wallpapers` JPEGs + `captions.txt`.
 */
data class Theme(
    val id: String,
    val title: String,
    val background: Int,
    val wallpapers: List<String>,
    val captions: Map<String, String>,
    val dim: Int,
    val rotationMinutes: Int,
    val shuffle: Boolean,
    val glass: Boolean,
    val dockOpacity: Int,
    val columns: Int,
    val dockApps: List<String>,
    val fillDock: Boolean,
    val showCaptions: Boolean,
) {
    fun captionFor(path: String): String? = captions[path.substringAfterLast('/')]
}

object ThemeStore {

    private var cache: List<Theme>? = null

    fun bundled(context: Context): List<Theme> {
        cache?.let { return it }
        val ids = runCatching { context.assets.list("themes")?.sorted() ?: emptyList() }
            .getOrDefault(emptyList())
        val themes = ids.mapNotNull { id -> load(context, id) }
        cache = themes
        return themes
    }

    fun byId(context: Context, id: String): Theme? = bundled(context).firstOrNull { it.id == id }

    private fun load(context: Context, id: String): Theme? = runCatching {
        val dir = "themes/$id"
        val config = JSONObject(
            context.assets.open("$dir/config.json").bufferedReader().use { it.readText() },
        )
        val wallpaperDir = "$dir/wallpapers"
        val files = context.assets.list(wallpaperDir)
            ?.filter { it.endsWith(".jpg", true) || it.endsWith(".png", true) }
            ?.sorted()
            ?: emptyList()

        val captions = HashMap<String, String>()
        runCatching {
            context.assets.open("$wallpaperDir/captions.txt").bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val parts = line.split('\t')
                    if (parts.size >= 2) captions[parts[0].trim()] = parts[1].trim()
                }
            }
        }

        Theme(
            id = id,
            title = id.replace('-', ' ').replaceFirstChar { it.uppercase() },
            background = parseColor(config.optString("background_color", "#05070C")),
            wallpapers = files.map { "$wallpaperDir/$it" },
            captions = captions,
            dim = config.optInt("wallpaper_dim", 0),
            rotationMinutes = config.optInt("wallpaper_rotation_minutes", 0),
            shuffle = config.optString("wallpaper_order", "sequential") == "shuffle",
            glass = config.optBoolean("dock_glass", true),
            dockOpacity = config.optInt("dock_opacity", 40),
            columns = config.optInt("columns", 6),
            dockApps = config.optJSONArray("dock_apps")?.let { array ->
                (0 until array.length()).map { array.getString(it) }
            } ?: emptyList(),
            fillDock = config.optBoolean("fill_dock", true),
            showCaptions = config.optBoolean("wallpaper_captions", false),
        )
    }.getOrNull()

    private fun parseColor(value: String): Int =
        runCatching { Color.parseColor(value) }.getOrDefault(0xFF05070C.toInt())
}
