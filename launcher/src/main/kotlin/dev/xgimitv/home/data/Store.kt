package dev.xgimitv.home.data

import android.content.Context
import android.content.SharedPreferences
import dev.xgimitv.home.core.home.AppOrder
import dev.xgimitv.home.core.message.LogEntry
import dev.xgimitv.home.core.message.NotificationLog
import dev.xgimitv.home.core.rank.LaunchEvent
import dev.xgimitv.home.core.theme.Theme
import dev.xgimitv.home.core.theme.WallSetting
import dev.xgimitv.home.core.tip.Dismissal
import dev.xgimitv.home.core.window.OwnView
import dev.xgimitv.home.core.window.WindowOwn
import org.json.JSONArray
import org.json.JSONObject

/**
 * Everything Home remembers, local only. The data is tiny (at most 50 log lines and 30 days of launches) and the first
 * frame reads it synchronously, so it lives in preferences rather than a database.
 */
class Store(private val context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("halo", Context.MODE_PRIVATE)

    var events: List<LaunchEvent>
        get() = list(EVENTS) { LaunchEvent(it.getString("p"), it.getLong("t")) }
        set(value) = put(EVENTS, value) { put("p", it.packageName).put("t", it.atMs) }

    var dismissals: List<Dismissal>
        get() = list(DISMISSALS) { Dismissal(it.getString("k"), it.getLong("t")) }
        set(value) = put(DISMISSALS, value) { put("k", it.key).put("t", it.atMs) }

    var log: NotificationLog
        get() = NotificationLog(list(LOG) { LogEntry(it.getLong("t"), it.getString("s"), it.getString("x")) })
        set(value) = put(LOG, value.entries) { put("t", it.atMs).put("s", it.source).put("x", it.text) }

    var wall: WallSetting
        get() = if (prefs.contains(WALL)) WallSetting(prefs.getInt(WALL, 0)) else WallSetting.UNSET
        set(value) {
            val square = value.square
            prefs.edit().apply { if (square == null) remove(WALL) else putInt(WALL, square) }.apply()
        }

    var theme: Theme
        get() = Theme.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: Theme.EMBER
        set(value) = prefs.edit().putString("theme", value.name).apply()

    var appOrder: AppOrder
        get() = AppOrder.entries.firstOrNull { it.name == prefs.getString("app_order", null) } ?: AppOrder.USAGE
        set(value) = prefs.edit().putString("app_order", value.name).apply()

    /** Whether a held OK on a dock app asks before it removes. */
    var confirmRemoval: Boolean
        get() = prefs.getBoolean("confirm_removal", true)
        set(value) = prefs.edit().putBoolean("confirm_removal", value).apply()

    var suggestions: Boolean
        get() = prefs.getBoolean("suggestions", true)
        set(value) = prefs.edit().putBoolean("suggestions", value).apply()

    var firstRunDone: Boolean
        get() = prefs.getBoolean("first_run_done", false)
        set(value) = prefs.edit().putBoolean("first_run_done", value).apply()

    /** The apps of the dock grown by use. Older versions stored a null for a freed place: those are skipped. */
    var grownDock: List<String>
        get() {
            val array = JSONArray(prefs.getString("grown_dock", null) ?: return emptyList())
            return (0 until array.length()).filterNot(array::isNull).map(array::getString)
        }
        set(value) = prefs.edit().putString("grown_dock", JSONArray(value).toString()).apply()

    /** Ids of `now` cards already shown or logged, so a card is announced once. */
    var seenCards: Set<String>
        get() = prefs.getStringSet("seen_cards", emptySet())!!.toSet()
        set(value) = prefs.edit().putStringSet("seen_cards", value).apply()

    /** The boot Halo TV last came up in, so `open_on_start` is launched once per boot. */
    var startBoot: Int
        get() = prefs.getInt("start_boot", -1)
        set(value) = prefs.edit().putInt("start_boot", value).apply()

    /** When the «Окно» list was last answered by its server, whatever the answer. */
    var windowCheckedAtMs: Long?
        get() = if (prefs.contains("window_checked")) prefs.getLong("window_checked", 0) else null
        set(value) = prefs.edit().apply { if (value == null) remove("window_checked") else putLong("window_checked", value) }.apply()

    /** The «Окно» views the user added, in the order added. */
    var windowOwn: List<OwnView>
        get() = WindowOwn.decodeOwn(prefs.getString("window_own", "")!!)
        set(value) = prefs.edit().putString("window_own", WindowOwn.encodeOwn(value)).apply()

    /** Keys of the published views the user hid. */
    var windowHidden: Set<String>
        get() = WindowOwn.decodeHidden(prefs.getString("window_hidden", "")!!)
        set(value) = prefs.edit().putString("window_hidden", WindowOwn.encodeHidden(value)).apply()

    /** What the search row of «Окно» looks for. */
    var windowQuery: String
        get() = prefs.getString("window_query", null)?.let(WindowOwn::query) ?: WindowOwn.DEFAULT_QUERY
        set(value) = prefs.edit().putString("window_query", value).apply()

    /** Kept apart from [prefs], which the Home path reads and every write rewrites whole. */
    private val position by lazy { context.getSharedPreferences("position", Context.MODE_PRIVATE) }

    fun savePosition(text: String) = position.edit().putString(POSITION, text).apply()

    /** Reads and removes: a record is applied once. */
    fun takePosition(): String? = position.getString(POSITION, null)?.also { position.edit().remove(POSITION).apply() }

    private fun <T> list(key: String, read: (JSONObject) -> T): List<T> {
        val array = JSONArray(prefs.getString(key, null) ?: return emptyList())
        return List(array.length()) { read(array.getJSONObject(it)) }
    }

    private fun <T> put(key: String, values: List<T>, write: JSONObject.(T) -> JSONObject) {
        val array = JSONArray()
        for (value in values) array.put(JSONObject().write(value))
        prefs.edit().putString(key, array.toString()).apply()
    }

    private companion object {
        const val EVENTS = "events"
        const val DISMISSALS = "dismissals"
        const val LOG = "log"
        const val WALL = "wall_square"
        const val POSITION = "position"
    }
}
