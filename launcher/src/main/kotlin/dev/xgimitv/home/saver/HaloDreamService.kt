package dev.xgimitv.home.saver

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.service.dreams.DreamService
import android.view.KeyEvent
import dev.xgimitv.home.HaloApp

/**
 * The system screensaver (AC-1), in the launcher's process. The system stores this class name as the user's choice,
 * so it is never renamed.
 */
class HaloDreamService : DreamService() {
    private var engine: SaverEngine? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Interactive: the keys come here, and the dream ends only when it says so.
        isInteractive = true
        isFullscreen = true
        // Holds FLAG_KEEP_SCREEN_ON on the dream window: the projector does not go to sleep while we are up (AC-10).
        isScreenBright = true
        window?.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        val next = SaverEngine(this, application as HaloApp, object : SaverEngine.Host {
            override fun end() = finish()
        })
        engine = next
        setContentView(next.view)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        engine?.start()
    }

    override fun onDreamingStopped() {
        engine?.stop()
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        engine?.stop()
        engine = null
        super.onDetachedFromWindow()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        engine?.key(event) == true || super.dispatchKeyEvent(event)
}
