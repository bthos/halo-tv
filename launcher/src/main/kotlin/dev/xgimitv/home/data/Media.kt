package dev.xgimitv.home.data

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import dev.xgimitv.home.MediaAccessService
import dev.xgimitv.home.core.screensaver.Playhead
import dev.xgimitv.home.core.screensaver.SessionTrack
import dev.xgimitv.home.core.system.Playback
import dev.xgimitv.home.core.system.ResumeStep
import dev.xgimitv.home.core.system.ResumeWait
import dev.xgimitv.home.core.system.SessionState
import dev.xgimitv.home.core.tip.PausedMedia

/** A media session as the screensaver shows it. */
class NowPlaying(val track: SessionTrack, val art: Bitmap?)

/** What other apps play or have paused, read from their media sessions; nothing without the notification-listener access. */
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

    /** Follows the sessions until [SessionWatch.close]. */
    fun watchSessions(): SessionWatch = SessionWatch()

    /** Kept up to date by callbacks, so a look once a second costs no calls into other processes. */
    inner class SessionWatch : MediaSessionManager.OnActiveSessionsChangedListener {
        private inner class Session(val controller: MediaController) : MediaController.Callback() {
            var metadata: MediaMetadata? = controller.metadata
            var playback: Playback = playback(controller)
            var shown: NowPlaying? = null

            override fun onMetadataChanged(metadata: MediaMetadata?) {
                this.metadata = metadata
                shown = null
            }

            override fun onPlaybackStateChanged(state: PlaybackState?) {
                playback = playback(controller)
                shown = null
            }

            /** On the `elapsedRealtime` clock; null when the player reports no position. */
            private fun playhead(): Playhead? = controller.playbackState
                ?.takeIf { it.position >= 0 && it.lastPositionUpdateTime > 0 }
                ?.let { Playhead(it.position, it.lastPositionUpdateTime, it.playbackSpeed) }

            fun now(): NowPlaying = shown ?: run {
                val data = metadata
                val art = data?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                    ?: data?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                    ?: data?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
                fun text(vararg keys: String) = keys.firstNotNullOfOrNull { data?.getString(it)?.takeIf(String::isNotBlank) }
                NowPlaying(
                    SessionTrack(
                        packageName = controller.packageName,
                        playback = playback,
                        title = text(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
                        artist = text(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                        album = text(MediaMetadata.METADATA_KEY_ALBUM),
                        hasArt = art != null,
                        artUri = text(
                            MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
                            MediaMetadata.METADATA_KEY_ART_URI,
                            MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI,
                        ),
                        durationMs = data?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 },
                        playhead = playhead(),
                    ),
                    art,
                ).also { shown = it }
            }
        }

        private var sessions: List<Session> = emptyList()

        init {
            try {
                manager.addOnActiveSessionsChangedListener(this, listener, main)
                onActiveSessionsChanged(manager.getActiveSessions(listener))
            } catch (e: SecurityException) {
                sessions = emptyList() // access not granted
            }
        }

        override fun onActiveSessionsChanged(controllers: MutableList<MediaController>?) {
            sessions.forEach { it.controller.unregisterCallback(it) }
            sessions = controllers.orEmpty().map { controller ->
                Session(controller).also { controller.registerCallback(it, main) }
            }
        }

        /** In the system's priority order. */
        fun current(): List<NowPlaying> = sessions.map { it.now() }

        fun close() {
            sessions.forEach { it.controller.unregisterCallback(it) }
            sessions = emptyList()
            manager.removeOnActiveSessionsChangedListener(this)
        }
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
