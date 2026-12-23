package dev.xgimitv.home.data

import android.content.ComponentName
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import dev.xgimitv.home.MediaAccessService
import dev.xgimitv.home.core.tip.PausedMedia

/** What other apps have paused, read from their media sessions; nothing without the notification-listener access. */
class Media(private val context: Context) {
    /** In the system's priority order. */
    fun paused(): List<PausedMedia> =
        pausedSessions().map { PausedMedia(it.packageName, it.metadata?.description?.title?.toString()) }

    /** Resumes the paused session of [packageName]; a session that has gone since is left alone. */
    fun play(packageName: String) {
        pausedSessions().firstOrNull { it.packageName == packageName }?.transportControls?.play()
    }

    private fun pausedSessions(): List<MediaController> = try {
        context.getSystemService(MediaSessionManager::class.java)
            .getActiveSessions(ComponentName(context, MediaAccessService::class.java))
            .filter { it.playbackState?.state == PlaybackState.STATE_PAUSED }
    } catch (e: SecurityException) {
        emptyList() // access not granted
    }
}
