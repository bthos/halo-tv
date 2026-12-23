package dev.xgimitv.home.core.shelf

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray

/**
 * A title the user added or opened. [fetchedAtMs] is when its metadata came from the source: TMDB's terms limit how
 * long that may be kept.
 */
@kotlinx.serialization.Serializable
data class SavedTitle(
    val title: ShelfTitle,
    val atMs: Long,
    val openedWith: String? = null,
    val fetchedAtMs: Long = atMs,
)

object Watchlist {
    /** Newest first; a title already there keeps the time it was first added. */
    fun add(list: List<SavedTitle>, title: ShelfTitle, nowMs: Long): List<SavedTitle> =
        if (list.any { it.title.key == title.key }) list else listOf(SavedTitle(title, nowMs)) + list

    fun remove(list: List<SavedTitle>, key: String): List<SavedTitle> = list.filterNot { it.title.key == key }
}

/** «Продолжить»: the last opened titles, one entry per title. */
object ContinueList {
    const val MAX = 10

    fun record(list: List<SavedTitle>, title: ShelfTitle, packageName: String, nowMs: Long): List<SavedTitle> {
        val before = list.firstOrNull { it.title.key == title.key }
        // Opening a title from this list does not make its metadata any newer.
        val fetchedAt = if (before?.title == title) before.fetchedAtMs else nowMs
        return (listOf(SavedTitle(title, nowMs, packageName, fetchedAt)) + list.filterNot { it.title.key == title.key }).take(MAX)
    }
}

object SavedTitles {
    /** TMDB metadata is not kept longer than six months (DD-001). */
    const val TMDB_KEEP_MS = 183L * 24 * 60 * 60 * 1000

    fun encode(list: List<SavedTitle>): String = Json.encodeToString(list)

    /** Unreadable entries are dropped one by one; an unreadable file is an empty list. */
    fun decode(text: String): List<SavedTitle> {
        val array = parseJson(text) as? JsonArray ?: return emptyList()
        return array.mapNotNull {
            try {
                Json.decodeFromJsonElement(SavedTitle.serializer(), it)
            } catch (e: SerializationException) {
                null
            } catch (e: IllegalArgumentException) {
                null
            }
        }
    }

    /** Over-age TMDB entries stay, without name, poster, year and rating, until they can be fetched again. */
    fun purge(list: List<SavedTitle>, nowMs: Long): List<SavedTitle> = list.map { saved ->
        if (saved.title.source != TitleSource.TMDB || nowMs - saved.fetchedAtMs <= TMDB_KEEP_MS) {
            saved
        } else {
            saved.copy(title = ShelfTitle(TitleSource.TMDB, saved.title.id, saved.title.kind, name = ""))
        }
    }
}

/** A live channel the user opened; kept as long as app launches are, for the Tip's evidence. */
@kotlinx.serialization.Serializable
data class ChannelLaunch(val idAsset: String, val name: String, val atMs: Long)

object ChannelHistory {
    private const val RETENTION_MS = dev.xgimitv.home.core.history.UsageHistory.RETENTION_DAYS * 24L * 60 * 60 * 1000

    fun record(list: List<ChannelLaunch>, launch: ChannelLaunch, enabled: Boolean, nowMs: Long): List<ChannelLaunch> =
        if (enabled) (list + launch).filter { nowMs - it.atMs <= RETENTION_MS } else list

    fun encode(list: List<ChannelLaunch>): String = Json.encodeToString(list)

    fun decode(text: String): List<ChannelLaunch> = try {
        Json.decodeFromString(text)
    } catch (e: SerializationException) {
        emptyList()
    } catch (e: IllegalArgumentException) {
        emptyList()
    }
}

/** One row of a shelf screen as it is cached: parsed once at refresh, so opening the screen reads a small file. */
@kotlinx.serialization.Serializable
data class ShelfRow(val label: String, val titles: List<ShelfTitle>, val expiring: Boolean = false)

object ShelfRows {
    fun encode(rows: List<ShelfRow>): String = Json.encodeToString(rows)

    fun decode(text: String): List<ShelfRow> = try {
        Json.decodeFromString(text)
    } catch (e: SerializationException) {
        emptyList()
    } catch (e: IllegalArgumentException) {
        emptyList()
    }
}
