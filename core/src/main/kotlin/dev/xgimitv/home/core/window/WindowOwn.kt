package dev.xgimitv.home.core.window

import dev.xgimitv.home.core.setup.UrlText
import dev.xgimitv.home.core.shelf.ShelfLink
import dev.xgimitv.home.core.shelf.ShelfLinks
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A view the user added from a YouTube link. Only the id of the link is kept. */
data class OwnView(val videoId: String, val name: String)

/** What the user adds to «Окно» and hides in it, the search row, and the stored form of all of it. */
object WindowOwn {
    const val MAX_OWN = 24
    const val MAX_NAME = 40
    const val MAX_QUERY = 100
    const val DEFAULT_QUERY = "4K window view"

    private val ADDRESS = Regex("(?i)https?://\\S+")

    /** A video address: no port, no user info, and an id of exactly eleven characters. */
    private val VIDEO = Regex(
        "^(?i:https?://)(?:(?i:(?:www\\.|m\\.)?youtube\\.com)/(?:watch\\?(?:[^#]*?&)?v=|live/)|(?i:youtu\\.be)/)" +
            "([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])",
    )

    sealed interface Checked {
        data class Added(val view: OwnView) : Checked

        data class Refused(val text: String) : Checked
    }

    /** The id of the first YouTube video address in [text], or null when there is none. */
    fun videoId(text: String): String? =
        ADDRESS.findAll(text).firstNotNullOfOrNull { VIDEO.find(it.value)?.groupValues?.get(1) }

    /** Whether [link] may be added under [name], or why not (AC-22). */
    fun check(link: String, name: String, published: List<WindowView>, hidden: Set<String>, own: List<OwnView>): Checked {
        val id = videoId(link) ?: return Checked.Refused("Это не ссылка на видео YouTube")
        val label = name(name) ?: return Checked.Refused("Напишите название, до $MAX_NAME знаков")
        val preset = published.firstOrNull { it.videoId == id }
        return when {
            preset != null && preset.key in hidden -> Checked.Refused("Этот вид скрыт. Верните все виды внизу списка")
            preset != null || own.any { it.videoId == id } -> Checked.Refused("Такой вид уже есть")
            own.size >= MAX_OWN -> Checked.Refused("Своих видов уже $MAX_OWN. Уберите лишний")
            else -> Checked.Added(OwnView(id, label))
        }
    }

    /** The search words as they are kept, or null when they may not be. */
    fun query(text: String): String? = line(text, MAX_QUERY)

    private fun name(text: String): String? = line(text, MAX_NAME)

    private fun line(text: String, max: Int): String? =
        text.trim().takeIf { it.length in 1..max && it.none(Char::isISOControl) }

    fun encodeOwn(views: List<OwnView>): String = buildJsonArray {
        for (view in views) {
            add(
                buildJsonObject {
                    put("v", view.videoId)
                    put("n", view.name)
                },
            )
        }
    }.toString()

    /** What can be read of [text]: a bad entry is dropped, and unreadable text is an empty list. */
    fun decodeOwn(text: String): List<OwnView> {
        if (text.isBlank()) return emptyList()
        val array = try {
            Json.parseToJsonElement(text) as? JsonArray
        } catch (e: SerializationException) {
            null
        } ?: return emptyList()
        val ids = HashSet<String>()
        val views = ArrayList<OwnView>()
        for (entry in array) {
            if (views.size == MAX_OWN) break
            if (entry !is JsonObject) continue
            val id = entry.string("v")?.takeIf(WindowViews.VIDEO_ID::matches) ?: continue
            val name = entry.string("n")?.let(::name) ?: continue
            if (ids.add(id)) views += OwnView(id, name)
        }
        return views
    }

    private fun JsonObject.string(field: String): String? = (this[field] as? JsonPrimitive)?.takeIf { it.isString }?.content

    fun encodeHidden(keys: Set<String>): String = keys.joinToString("\n")

    fun decodeHidden(text: String): Set<String> = text.lineSequence().filter(WindowViews.KEY::matches).toSet()

    /** An own view as the list shows it. A published key cannot hold `:`, so the two never meet. */
    fun view(own: OwnView): WindowView = WindowView("own:${own.videoId}", own.name, "Свой вид", "", null, own.videoId)

    /** YouTube's results for [query] in the TV app. The form of the address is not verified on the unit (spike S3). */
    fun results(query: String): ShelfLink =
        ShelfLink("https://www.youtube.com/results?search_query=${UrlText.encode(query)}", ShelfLinks.YOUTUBE_PACKAGE)
}
