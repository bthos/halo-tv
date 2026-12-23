package dev.xgimitv.home.data

import android.content.ComponentName
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import dev.xgimitv.home.MediaAccessService
import dev.xgimitv.home.core.system.Playback
import dev.xgimitv.home.core.system.ResumeStep
import dev.xgimitv.home.core.system.ResumeWait
import dev.xgimitv.home.core.system.SessionState
import dev.xgimitv.home.core.tip.PausedMedia

/** What other apps have paused, read from their media sessions; nothing without the notification-listener access. */
class Media(private val context: Context) {
    private val manager get() = context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(context, MediaAccessService::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var pending: Resume? = null

    /** In the system's priority order. */
    fun paused(): List<PausedMedia> = try {
        manager.getActiveSessions(listener)
            .filter { playback(it) == Playback.PAUSED }
            .map { PausedMedia(it.packageName, it.metadata?.description?.title?.toString()) }
    } catch (e: SecurityException) {
        emptyList() // access not granted
    }

    /**
     * Sends play to [packageName] once: at once if its paused session is still there, otherwise when the app, now being
     * opened, has a session again. Gives up after [ResumeWait.TIMEOUT_MS] or on [cancelResume].
     */
    fun resume(packageName: String) {
        cancelResume()
        val next = Resume(packageName)
        try {
            manager.addOnActiveSessionsChangedListener(next, listener, main)
            pending = next
            main.postDelayed(next.expire, ResumeWait.TIMEOUT_MS)
            next.onActiveSessionsChanged(manager.getActiveSessions(listener))
        } catch (e: SecurityException) {
            cancelResume() // access not granted
        }
    }

    fun cancelResume() {
        val current = pending ?: return
        pending = null
        main.removeCallbacks(current.expire)
        current.watch(emptyList())
        manager.removeOnActiveSessionsChangedListener(current)
    }

    private fun playback(controller: MediaController): Playback = when (controller.playbackState?.state) {
        PlaybackState.STATE_PLAYING -> Playback.PLAYING
        PlaybackState.STATE_PAUSED -> Playback.PAUSED
        else -> Playback.OTHER
    }

    /** One wait: the sessions of one app, and their state as it changes. */
    private inner class Resume(private val packageName: String) : MediaSessionManager.OnActiveSessionsChangedListener {
        private val wait = ResumeWait(packageName, SystemClock.elapsedRealtime())
        private var watched: List<MediaController> = emptyList()
        private val callback = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) = check()
        }
        val expire = Runnable { cancelResume() }

        override fun onActiveSessionsChanged(controllers: MutableList<MediaController>?) {
            if (pending !== this) return
            watch(controllers.orEmpty().filter { it.packageName == packageName })
            check()
        }

        fun watch(controllers: List<MediaController>) {
            watched.forEach { it.unregisterCallback(callback) }
            watched = controllers
            watched.forEach { it.registerCallback(callback, main) }
        }

        private fun check() {
            if (pending !== this) return
            val states = watched.map { SessionState(it.packageName, playback(it)) }
            when (wait.step(states, SystemClock.elapsedRealtime())) {
                ResumeStep.WAIT -> Unit
                ResumeStep.PLAY -> {
                    watched.first { playback(it) == Playback.PAUSED }.transportControls.play()
                    cancelResume()
                }
                ResumeStep.STOP -> cancelResume()
            }
        }
    }
}
