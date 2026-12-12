package dev.tvhome

import android.content.Context

/** Small typed wrapper over SharedPreferences. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("tvhome", Context.MODE_PRIVATE)

    /** Bundled theme id (see ThemeStore), or "procedural" for the drawn gradients. */
    var themeId: String
        get() = sp.getString(KEY_THEME, "ambient-glass") ?: "ambient-glass"
        set(value) = sp.edit().putString(KEY_THEME, value).apply()

    /** Index of the current wallpaper inside the theme. */
    var wallpaperIndex: Int
        get() = sp.getInt(KEY_WALL_INDEX, 0)
        set(value) = sp.edit().putInt(KEY_WALL_INDEX, value).apply()

    /** When the wallpaper was last rotated. */
    var wallpaperAt: Long
        get() = sp.getLong(KEY_WALL_AT, 0L)
        set(value) = sp.edit().putLong(KEY_WALL_AT, value).apply()

    /** Wallpaper of the procedural set (used when themeId == "procedural"). */
    var wallpaper: Int
        get() = sp.getInt(KEY_WALLPAPER, 4)
        set(value) = sp.edit().putInt(KEY_WALLPAPER, value).apply()

    var clock24: Boolean
        get() = sp.getBoolean(KEY_CLOCK24, true)
        set(value) = sp.edit().putBoolean(KEY_CLOCK24, value).apply()

    var showDate: Boolean
        get() = sp.getBoolean(KEY_DATE, true)
        set(value) = sp.edit().putBoolean(KEY_DATE, value).apply()

    /** Number of app slots in the dock, excluding "settings" and "all apps". */
    var dockSlots: Int
        get() = sp.getInt(KEY_DOCK, 6)
        set(value) = sp.edit().putInt(KEY_DOCK, value).apply()

    var showSeconds: Boolean
        get() = sp.getBoolean(KEY_SECONDS, false)
        set(value) = sp.edit().putBoolean(KEY_SECONDS, value).apply()

    /** Dims the wallpaper ("вечерний фон"). */
    var eveningDim: Boolean
        get() = sp.getBoolean(KEY_DIM, false)
        set(value) = sp.edit().putBoolean(KEY_DIM, value).apply()

    /** City for the weather line. */
    var city: String
        get() = sp.getString(KEY_CITY, "Ижевск") ?: "Ижевск"
        set(value) = sp.edit().putString(KEY_CITY, value).apply()

    /** Cached temperature string, e.g. "-5°". */
    var temperature: String
        get() = sp.getString(KEY_TEMP, "") ?: ""
        set(value) = sp.edit().putString(KEY_TEMP, value).apply()

    /** When the temperature was last fetched successfully. */
    var weatherAt: Long
        get() = sp.getLong(KEY_WEATHER_AT, 0L)
        set(value) = sp.edit().putLong(KEY_WEATHER_AT, value).apply()

    /** The "TV Home replaced your old home" card on the right side. */
    var hintDismissed: Boolean
        get() = sp.getBoolean(KEY_HINT, false)
        set(value) = sp.edit().putBoolean(KEY_HINT, value).apply()

    private companion object {
        const val KEY_WALLPAPER = "wallpaper"
        const val KEY_THEME = "theme"
        const val KEY_WALL_INDEX = "wallIndex"
        const val KEY_WALL_AT = "wallAt"
        const val KEY_CLOCK24 = "clock24"
        const val KEY_DATE = "date"
        const val KEY_DOCK = "dock"
        const val KEY_SECONDS = "seconds"
        const val KEY_DIM = "dim"
        const val KEY_CITY = "city"
        const val KEY_TEMP = "temp"
        const val KEY_WEATHER_AT = "weatherAt"
        const val KEY_HINT = "hint"
    }
}
