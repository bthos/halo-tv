package dev.xgimitv.home.saver

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import dev.xgimitv.home.core.screensaver.Clip
import dev.xgimitv.home.core.screensaver.ClipCheck
import dev.xgimitv.home.core.screensaver.ClipManifestParser
import dev.xgimitv.home.core.screensaver.ClipPlan
import dev.xgimitv.home.core.screensaver.ClipPlanner
import dev.xgimitv.home.core.screensaver.DecodeFailures
import dev.xgimitv.home.core.screensaver.NetFeature
import dev.xgimitv.home.core.screensaver.NetworkGate
import dev.xgimitv.home.core.screensaver.NetworkLimits
import dev.xgimitv.home.core.screensaver.Retry
import dev.xgimitv.home.core.screensaver.SceneId
import dev.xgimitv.home.data.Network
import dev.xgimitv.home.data.Web
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * The scene clips in `filesDir/saver/clips`, listed by `assets/saver/clips.json`. A download runs only between [fetch]
 * and [cancel], that is while a screensaver is on the screen; a file takes its name only after its size and hash
 * were checked.
 */
class ClipStore(private val context: Context, private val prefs: SharedPreferences, private val gate: NetworkGate) {
    val clips: List<Clip> =
        ClipManifestParser.parse(context.assets.open("saver/clips.json").bufferedReader().use { it.readText() }).clips

    private val directory = File(context.filesDir, "saver/clips")
    private val network = Network(context)
    private val main = Handler(Looper.getMainLooper())
    private val downloader = Executors.newSingleThreadExecutor()
    private val running = AtomicBoolean()

    /** Raised by [cancel]; a download started before stops. */
    private val generation = AtomicInteger()

    /** Touched by the download thread only. */
    private var retry = Retry()

    private val version: Int = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode.toInt()

    private var failures: DecodeFailures
        get() = DecodeFailures.decode(prefs.getString(FAILURES, null) ?: "")
        set(value) = prefs.edit().putString(FAILURES, value.encode()).apply()

    fun plan(): ClipPlan {
        directory.mkdirs()
        return ClipPlanner.plan(
            clips = clips,
            files = directory.listFiles().orEmpty().associate { it.name to it.length() },
            freeBytes = directory.usableSpace,
            allowed = gate.allows(NetFeature.SCENE_VIDEO),
            online = network.online(),
            failures = failures,
            appVersion = version,
        )
    }

    fun file(scene: SceneId): File? = clips.firstOrNull { it.scene == scene }?.let { File(directory, it.fileName) }

    /** The clip of [scene] did not decode: the file goes, to be fetched again once. */
    fun broken(scene: SceneId) {
        val clip = clips.firstOrNull { it.scene == scene } ?: return
        failures = failures.record(clip.sha256, version)
        File(directory, clip.fileName).delete()
    }

    /** Downloads what is missing, in the background; [onReady] comes on the main thread for each clip that arrives. */
    fun fetch(onReady: () -> Unit) {
        if (!running.compareAndSet(false, true)) return
        val asked = generation.get()
        downloader.execute {
            try {
                val cancelled = { asked != generation.get() }
                val plan = plan()
                plan.delete.forEach { File(directory, it).delete() }
                for (clip in plan.download) {
                    if (cancelled() || !retry.allowed(System.currentTimeMillis())) break
                    val arrived = gate.run(NetFeature.SCENE_VIDEO) { download(clip, cancelled) } ?: break
                    if (arrived) {
                        retry = retry.succeeded()
                        main.post(onReady)
                    } else if (!cancelled()) {
                        retry = retry.failed(System.currentTimeMillis())
                        Log.w(TAG, "the clip of ${clip.scene} did not arrive")
                    }
                }
            } finally {
                running.set(false)
            }
        }
    }

    fun cancel() {
        generation.incrementAndGet()
    }

    private fun download(clip: Clip, cancelled: () -> Boolean): Boolean {
        val url = clip.url ?: return false
        val part = File(directory, clip.partName)
        val sha256 = Web.download(
            url.value,
            part,
            clip.bytes,
            NetworkLimits.CONNECT_TIMEOUT_MS,
            NetworkLimits.STALL_TIMEOUT_MS,
            cancelled,
        )
        val whole = sha256 != null && ClipCheck.matches(clip, part.length(), sha256) &&
            part.renameTo(File(directory, clip.fileName))
        if (!whole) part.delete()
        return whole
    }

    private companion object {
        const val FAILURES = "decode_failures"
        const val TAG = "HaloTV"
    }
}
