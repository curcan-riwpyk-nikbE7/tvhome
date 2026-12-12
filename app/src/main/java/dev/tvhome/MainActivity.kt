package dev.tvhome

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import java.util.concurrent.Executors

/**
 * Single-activity launcher host. Every screen is a custom drawn [Screen];
 * key events are dispatched manually so D-pad navigation stays under our control.
 */
class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var painter: WallpaperPainter
    private lateinit var icons: IconCache

    private var apps: List<AppEntry> = emptyList()
    private var current: Screen? = null
    private var home: HomeScreen? = null

    private val weatherExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        painter = WallpaperPainter(this)
        icons = IconCache(this)
        applyIntentExtras(intent)
        apps = LauncherApps.load(this)
        showHome()
    }

    /** PC tool / adb can switch the wallpaper: `am start ... --ei wallpaper 2`. */
    private fun applyIntentExtras(intent: android.content.Intent?) {
        val wallpaper = intent?.getIntExtra("wallpaper", -1) ?: -1
        if (wallpaper >= 0) {
            prefs.wallpaper = wallpaper % 5
        }
    }

    override fun onResume() {
        super.onResume()
        val fresh = LauncherApps.load(this)
        if (fresh.map { it.packageName } != apps.map { it.packageName }) {
            apps = fresh
            if (current === home) showHome()
        }
        refreshWeather(force = false)
    }

    private fun refreshWeather(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - prefs.weatherAt < WEATHER_TTL_MS) return
        val city = prefs.city.trim()
        if (city.isEmpty()) return
        weatherExecutor.execute {
            val report = runCatching { WeatherClient.fetch(city) }
                .onFailure { android.util.Log.w("TVHome", "weather failed for $city", it) }
                .getOrNull() ?: return@execute
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                prefs.temperature = WeatherClient.format(report.tempC)
                prefs.weatherAt = System.currentTimeMillis()
                current?.invalidate()
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        applyIntentExtras(intent)
        // The TV may re-deliver HOME with new extras: do not rebuild the screen
        // unless we are actually somewhere else.
        if (current !== home) showHome() else current?.invalidate()
    }

    private fun showHome() {
        val screen = HomeScreen(this, prefs, apps, icons, painter).apply {
            onAllApps = { showAllApps() }
            onSettings = {
                prefs.hintDismissed = true
                showSettings()
            }
            onControlPanel = { showControlPanel() }
            onPremium = { show(PremiumScreen(this@MainActivity, painter, prefs)) }
        }
        home = screen
        show(screen)
    }

    private fun showControlPanel() {
        show(ControlPanelScreen(this, prefs, painter))
    }

    private fun showAllApps() {
        show(AllAppsScreen(this, apps, icons, painter, prefs.wallpaper))
    }

    private fun showSettings() {
        show(
            SettingsScreen(
                this,
                prefs,
                painter,
                onOpenAllApps = { showAllApps() },
                onRefreshWeather = { refreshWeather(force = true) },
            ),
        )
    }

    private fun show(screen: Screen) {
        current?.onHidden()
        current = screen
        setContentView(screen)
        screen.onShown()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (current != null && current !== home) {
                showHome()
            }
            return true
        }
        val screen = current
        if (screen != null && screen.handleKey(keyCode, event)) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    @Deprecated("Kept for older API levels; back is handled in onKeyDown")
    override fun onBackPressed() {
        if (current != null && current !== home) showHome()
    }

    override fun onDestroy() {
        weatherExecutor.shutdownNow()
        super.onDestroy()
    }

    private companion object {
        const val WEATHER_TTL_MS = 30 * 60 * 1000L
    }
}
