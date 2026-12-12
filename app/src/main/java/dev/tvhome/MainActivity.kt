package dev.tvhome

import android.app.Activity
import android.os.Bundle
import android.view.KeyEvent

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        painter = WallpaperPainter(this)
        icons = IconCache(this)
        apps = LauncherApps.load(this)
        showHome()
    }

    override fun onResume() {
        super.onResume()
        val fresh = LauncherApps.load(this)
        if (fresh.map { it.packageName } != apps.map { it.packageName }) {
            apps = fresh
            if (current === home) showHome()
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        showHome()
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
        show(SettingsScreen(this, prefs, painter) { showAllApps() })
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
}
