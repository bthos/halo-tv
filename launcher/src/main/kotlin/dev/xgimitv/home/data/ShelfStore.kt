package dev.xgimitv.home.data

import android.content.Context
import android.util.Log
import dev.xgimitv.home.core.config.ConfigParser
import dev.xgimitv.home.core.config.ConfigResult
import dev.xgimitv.home.core.config.ShelfConfig
import dev.xgimitv.home.core.playlist.PlaylistSource
import dev.xgimitv.home.core.setup.Secret
import dev.xgimitv.home.core.shelf.ChannelHistory
import dev.xgimitv.home.core.shelf.ChannelLaunch
import dev.xgimitv.home.core.shelf.SavedTitle
import dev.xgimitv.home.core.shelf.SavedTitles
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * What the shelf keeps, all private to the app: the user's lists and feed states in preferences, cached responses as
 * files in `filesDir/shelf`, and what was entered on the TV in `filesDir/shelf.json`.
 */
class ShelfStore(context: Context) {
    private val prefs = context.getSharedPreferences("shelf", Context.MODE_PRIVATE)
    private val directory = File(context.filesDir, "shelf").apply { mkdirs() }
    private val privateFile = File(context.filesDir, "shelf.json")
    private var private: ShelfConfig? = null

    fun privateConfig(): ShelfConfig = private ?: run {
        val text = readFile(privateFile)
        val parsed = text?.let { ConfigParser.parse(it) as? ConfigResult.Valid }
        (parsed?.config?.shelf ?: ShelfConfig()).also { private = it }
    }

    /** Keeps what was saved before for the value that is null. */
    fun saveSecrets(token: Secret? = null, playlist: Secret? = null) {
        val before = privateConfig()
        val text = ShelfConfig.encodePrivate(token ?: before.token, playlist ?: before.playlist)
        commitFile(stageFile(privateFile, text.toByteArray()), privateFile)
        private = null
    }

    // ---- the user's own lists ----

    var watchlist: List<SavedTitle>
        get() = SavedTitles.decode(prefs.getString("watchlist", null) ?: "[]")
        set(value) = prefs.edit().putString("watchlist", SavedTitles.encode(value)).apply()

    var continued: List<SavedTitle>
        get() = SavedTitles.decode(prefs.getString("continue", null) ?: "[]")
        set(value) = prefs.edit().putString("continue", SavedTitles.encode(value)).apply()

    var channelLaunches: List<ChannelLaunch>
        get() = ChannelHistory.decode(prefs.getString("channel_launches", null) ?: "[]")
        set(value) = prefs.edit().putString("channel_launches", ChannelHistory.encode(value)).apply()

    /** BACKs on a leaving title; not pruned with the one-day dismissals. */
    var backCounts: Map<String, Int>
        get() {
            val json = JSONObject(prefs.getString("back_counts", null) ?: return emptyMap())
            return json.keys().asSequence().associateWith { json.getInt(it) }
        }
        set(value) = prefs.edit().putString("back_counts", JSONObject(value).toString()).apply()

    /** Keys of the titles in RTVE's «última oportunidad» row, so Home need not read the catalogue. */
    var expiringKeys: Set<String>
        get() = prefs.getStringSet("expiring", emptySet())!!.toSet()
        set(value) = prefs.edit().putStringSet("expiring", value).apply()

    /** A digest of the key TMDB rejected, so that another key is not taken for it; null while none was. */
    var rejectedKey: String?
        get() = prefs.getString("rejected_key", null)
        set(value) = prefs.edit().putString("rejected_key", value).apply()

    // ---- feeds ----

    fun attemptedAt(feed: String): Long? = time("$feed.attempt")

    fun refreshedAt(feed: String): Long? = time("$feed.ok")

    /** The failing route and answer for the debug line, or null while the feed works. */
    fun error(feed: String): String? = prefs.getString("$feed.error", null)

    fun attempted(feed: String, atMs: Long) = prefs.edit().putLong("$feed.attempt", atMs).apply()

    fun forgetAttempt(feed: String) = prefs.edit().remove("$feed.attempt").apply()

    fun succeeded(feed: String, atMs: Long) = prefs.edit().putLong("$feed.ok", atMs).remove("$feed.error").apply()

    fun failed(feed: String, error: String) = prefs.edit().putString("$feed.error", error).apply()

    fun forget(feed: String) = prefs.edit().remove("$feed.attempt").remove("$feed.ok").remove("$feed.error").apply()

    private fun time(key: String): Long? = prefs.getLong(key, 0).takeIf { it > 0 }

    // ---- playlist sources ----

    var enabledSources: Set<PlaylistSource>
        get() {
            val ids = prefs.getStringSet("sources", emptySet())!!
            return PlaylistSource.entries.filterTo(HashSet()) { it.id in ids }
        }
        set(value) = prefs.edit().putStringSet("sources", value.mapTo(HashSet()) { it.id }).apply()

    fun channelCount(source: PlaylistSource): Int = prefs.getInt("source.${source.id}.count", 0)

    fun setChannelCount(source: PlaylistSource, count: Int) = prefs.edit().putInt("source.${source.id}.count", count).apply()

    // ---- files ----

    fun file(name: String): File = File(directory, name)

    fun read(name: String): String? = readFile(file(name))

    /** Replaces the file in one step, so a reader never sees half of it and a power cut never leaves it empty. */
    fun write(name: String, bytes: ByteArray) = commit(stage(name, bytes), name)

    /** The slow half of [write], for a background thread: the new content beside [name], on disk. Null on failure. */
    fun stage(name: String, bytes: ByteArray): File? = stageFile(file(name), bytes)

    /** Puts what [stage] wrote in place. */
    fun commit(staged: File?, name: String) = commitFile(staged, file(name))

    fun delete(name: String) {
        file(name).delete()
    }

    // ---- backdrops of «Продолжить» ----

    private val backdrops = File(directory, "backdrops")

    fun backdrop(name: String): File = File(backdrops, name)

    fun backdropNames(): Set<String> = backdrops.list()?.toHashSet() ?: emptySet()

    /** Written outside the backdrop folder, so a sync that runs meanwhile does not take it for a stranger. */
    fun stageBackdrop(name: String, bytes: ByteArray): File? = stageFile(file("backdrop-$name"), bytes)

    fun commitBackdrop(staged: File, name: String) {
        backdrops.mkdirs()
        commitFile(staged, backdrop(name))
    }

    private fun readFile(file: File): String? = try {
        if (file.isFile) file.readText() else null
    } catch (e: IOException) {
        Log.w(TAG, "${file.name} cannot be read")
        null
    }

    private fun stageFile(file: File, bytes: ByteArray): File? {
        val next = File(file.path + ".${System.nanoTime()}.tmp")
        return try {
            FileOutputStream(next).use {
                it.write(bytes)
                // Without this a rename can reach the disk before the data does.
                it.fd.sync()
            }
            next
        } catch (e: IOException) {
            Log.w(TAG, "${file.name} cannot be written")
            next.delete()
            null
        }
    }

    private fun commitFile(staged: File?, file: File) {
        if (staged != null && !staged.renameTo(file)) {
            Log.w(TAG, "${file.name} cannot be replaced")
            staged.delete()
        }
    }

    private companion object {
        const val TAG = "HaloTV"
    }
}
