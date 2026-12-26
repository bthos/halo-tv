package dev.xgimitv.home.saver

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import dev.xgimitv.home.HaloApp
import dev.xgimitv.home.core.screensaver.DayPart
import dev.xgimitv.home.core.screensaver.SettingsCodec

/**
 * The same scenes over Home: «Показать сейчас», and the screensaver where the system cannot select ours (AC-4). It
 * holds the screen on for as long as it is up (AC-10).
 */
class ScreensaverActivity : Activity() {
    private lateinit var engine: SaverEngine

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val scene = intent.getStringExtra(SCENE)
        val options = SaverEngine.Options(
            preview = intent.getBooleanExtra(PREVIEW, false),
            // A scene chosen for this look only, in the settings' own words.
            tweak = { settings -> if (scene == null) settings else SettingsCodec.decode("""{"scene":"$scene"}""", settings).settings },
            part = intent.getStringExtra(PART)?.let(DayPart::valueOf),
        )
        engine = SaverEngine(this, application as HaloApp, object : SaverEngine.Host {
            override fun end() = finish()
        }, options)
        setContentView(engine.view)
    }

    override fun onStart() {
        super.onStart()
        (application as HaloApp).saverInFront = true
        engine.start()
    }

    /** Covered by another screen: the run is over. */
    override fun onStop() {
        super.onStop()
        (application as HaloApp).saverInFront = false
        engine.stop()
        finish()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        @Suppress("DEPRECATION") // the insets controller replacement starts at API 30; minSdk is 28
        if (hasFocus) {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean = engine.key(event) || super.dispatchKeyEvent(event)

    companion object {
        private const val PREVIEW = "preview"
        private const val SCENE = "scene"
        private const val PART = "part"

        /** [scene] is a value of the `scene` setting; [part] shows the run as that day part. */
        fun intent(context: Context, preview: Boolean, scene: String? = null, part: DayPart? = null): Intent =
            Intent(context, ScreensaverActivity::class.java)
                .putExtra(PREVIEW, preview)
                .putExtra(SCENE, scene)
                .putExtra(PART, part?.name)
    }
}
