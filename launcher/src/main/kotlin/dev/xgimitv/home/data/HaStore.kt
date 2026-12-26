package dev.xgimitv.home.data

import android.content.Context
import android.content.SharedPreferences
import dev.xgimitv.home.core.ha.Diagnosis
import dev.xgimitv.home.core.ha.HaTile
import dev.xgimitv.home.core.ha.HaTiles
import dev.xgimitv.home.core.status.HaLinkState

/**
 * What is kept about Home Assistant, apart from the preferences Home rewrites. Everything here is local and safe to
 * read on the Home path; the secrets are in [link], sealed by [HaVault].
 */
class HaStore(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("ha", Context.MODE_PRIVATE)

    val linked: Boolean get() = prefs.contains(LINK)

    /** The sealed link. */
    val link: String? get() = prefs.getString(LINK, null)

    /** The address as entered, for S4a. */
    val address: String get() = prefs.getString(ADDRESS, "")!!

    val linkedAtMs: Long get() = prefs.getLong(LINKED_AT, 0)

    var relinkNeeded: Boolean
        get() = prefs.getBoolean(RELINK, false)
        set(value) = prefs.edit().putBoolean(RELINK, value).apply()

    /** Since when the last checks have not got through; null while they do. */
    var offlineSinceMs: Long?
        get() = if (prefs.contains(OFFLINE)) prefs.getLong(OFFLINE, 0) else null
        set(value) = prefs.edit().apply { if (value == null) remove(OFFLINE) else putLong(OFFLINE, value) }.apply()

    var diagnosis: Diagnosis
        get() = Diagnosis.decode(prefs.getString(DIAGNOSIS, null))
        set(value) = prefs.edit().putString(DIAGNOSIS, value.encode()).apply()

    /** The tiles the owner chose, in order. */
    val tiles: List<HaTile> get() = HaTiles.decode(prefs.getString(TILES, null))

    /** False when they did not reach the disk. */
    fun saveTiles(tiles: List<HaTile>): Boolean = prefs.edit().putString(TILES, HaTiles.encode(tiles)).commit()

    /** The last states of the tiles, as `TileBoard` encodes them. */
    var board: String?
        get() = prefs.getString(BOARD, null)
        set(value) = prefs.edit().putString(BOARD, value).apply()

    /** The hint about the tiles has been said (R.29): once, until an unlink. */
    var hinted: Boolean
        get() = prefs.getBoolean(HINTED, false)
        set(value) = prefs.edit().putBoolean(HINTED, value).apply()

    /** The last unlink could not show that the webhook id is dead; said on S4a until the next link. */
    val keyLeftOpen: Boolean get() = prefs.getBoolean(KEY_OPEN, false)

    /** The cards of `command_suggest`, as `HaSuggestions` keeps them: kept on relink, erased by unlink. */
    var suggestions: String?
        get() = prefs.getString(SUGGESTIONS, null)
        set(value) = prefs.edit().putString(SUGGESTIONS, value).apply()

    val state: HaLinkState
        get() = if (linked) diagnosis.linkState(relinkNeeded, offlineSinceMs != null) else HaLinkState.NOT_CONFIGURED

    /** A new link replaces everything about the old one; the chosen tiles stay. */
    fun linked(sealed: String, address: String, atMs: Long, diagnosis: Diagnosis) {
        val tiles = prefs.getString(TILES, null)
        val board = board
        val hinted = hinted
        val suggestions = suggestions
        prefs.edit().clear()
            .putBoolean(HINTED, hinted)
            .putString(TILES, tiles)
            .putString(BOARD, board)
            .putString(SUGGESTIONS, suggestions)
            .putString(LINK, sealed)
            .putString(ADDRESS, address)
            .putLong(LINKED_AT, atMs)
            .putString(DIAGNOSIS, diagnosis.encode())
            .apply()
    }

    fun unlinked(keyLeftOpen: Boolean) {
        prefs.edit().clear().putBoolean(KEY_OPEN, keyLeftOpen).apply()
    }

    private companion object {
        const val LINK = "link"
        const val ADDRESS = "address"
        const val LINKED_AT = "linked_at"
        const val RELINK = "relink"
        const val OFFLINE = "offline_since"
        const val DIAGNOSIS = "diagnosis"
        const val KEY_OPEN = "key_open"
        const val TILES = "tiles"
        const val BOARD = "board"
        const val HINTED = "tiles_hinted"
        const val SUGGESTIONS = "suggestions"
    }
}
