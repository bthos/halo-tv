package dev.xgimitv.home.core.rtve

import dev.xgimitv.home.core.shelf.ShelfTitle
import dev.xgimitv.home.core.shelf.TitleKind
import dev.xgimitv.home.core.shelf.TitleSource
import dev.xgimitv.home.core.shelf.array
import dev.xgimitv.home.core.shelf.int
import dev.xgimitv.home.core.shelf.isNumericId
import dev.xgimitv.home.core.shelf.obj
import dev.xgimitv.home.core.shelf.parseJson
import dev.xgimitv.home.core.shelf.string
import dev.xgimitv.home.core.shelf.text
import kotlinx.serialization.json.JsonElement

/**
 * RTVE publishes no API: these shapes are what its web app reads and can change without notice. A broken item is
 * skipped; a response that has nothing recognisable is null, which the screen shows as a source failure (AC-22).
 */
object RtveParser {
    private const val COLLECTION_PREFIX = "https://api.rtve.es/api/collection/"

    /** The channels named by [channels] (`schedAbbr`), in that order. */
    fun lives(json: String, channels: List<String>): List<LiveChannel>? {
        val items = parseJson(json).obj("page").array("items") ?: return null
        val found = LinkedHashMap<String, LiveChannel>()
        for (item in items) {
            // `peticion` items are special broadcasts without a channel of their own.
            if (item.string("tipo")?.contains("peticion") == true) continue
            val abbr = item.string("schedAbbr") ?: continue
            val name = item.string("canal") ?: continue
            val id = item.text("idAsset")?.takeIf(::isNumericId) ?: continue
            val logo = item.string("logo")?.takeIf { it.startsWith("https://") }
            found[abbr] = LiveChannel(abbr, name, logo, id, programme(item.obj("now")), programme(item.obj("next")))
        }
        if (found.isEmpty()) return null
        return channels.mapNotNull(found::get)
    }

    private fun programme(item: JsonElement?): Programme? {
        val title = item.string("titulo") ?: return null
        val start = item.string("inicio")?.let(RtveTime::parse) ?: return null
        val end = item.string("fin")?.let(RtveTime::parse) ?: return null
        return Programme(title, start, end)
    }

    /** The catalogue home: the rows that are collections. */
    fun home(json: String): List<CatalogueRow>? {
        val rows = parseJson(json).array("rows") ?: return null
        return rows.mapNotNull { row ->
            val title = row.string("title") ?: return@mapNotNull null
            val url = row.string("urlContent")?.takeIf { it.startsWith(COLLECTION_PREFIX) } ?: return@mapNotNull null
            CatalogueRow(title, url)
        }.ifEmpty { null }
    }

    /** One collection; its titles sit either in `page.items` or in their `collectionItems`. */
    fun collection(json: String, expiring: Boolean): List<ShelfTitle>? {
        val items = parseJson(json).obj("page").array("items") ?: return null
        return items.flatMap { it.array("collectionItems") ?: listOf(it) }.mapNotNull { title(it, expiring) }
    }

    fun search(json: String): SearchPage? {
        val root = parseJson(json)
        val programs = root.obj("programs").obj("page")
        val videos = root.obj("videos").obj("page")
        val programItems = programs.array("items")
        val videoItems = videos.array("items")
        if (programItems == null && videoItems == null) return null
        val titles = programItems.orEmpty().mapNotNull { title(it, expiring = false) } +
            videoItems.orEmpty().mapNotNull(::episode)
        return SearchPage(titles, more(programs) || more(videos))
    }

    private fun more(page: JsonElement?): Boolean = (page.int("number") ?: 0) < (page.int("totalPages") ?: 0)

    private fun title(item: JsonElement, expiring: Boolean): ShelfTitle? {
        val id = item.text("id")?.takeIf(::isNumericId) ?: return null
        val name = item.string("name") ?: item.string("title") ?: return null
        return ShelfTitle(
            source = TitleSource.RTVE,
            id = id,
            kind = kind(item.string("programType")),
            name = name,
            posterUrl = item.string("imgPoster")?.takeIf { it.startsWith("https://") },
            seasons = item.int("numSeasons")?.takeIf { it > 0 },
            ageLabel = age(item.string("ageRange")),
            genres = item.array("generos").orEmpty().mapNotNull { it.string("subGeneroInf") }.distinct(),
            expiring = expiring,
        )
    }

    private fun episode(item: JsonElement): ShelfTitle? {
        val id = item.text("id")?.takeIf(::isNumericId) ?: return null
        val name = item.string("title") ?: item.string("longTitle") ?: return null
        return ShelfTitle(
            source = TitleSource.RTVE,
            id = id,
            kind = TitleKind.EPISODE,
            name = name,
            posterUrl = item.string("thumbnail")?.takeIf { it.startsWith("https://") },
            ageLabel = age(item.obj("programInfo").string("ageRange")),
        )
    }

    private fun kind(programType: String?): TitleKind {
        val type = programType?.lowercase().orEmpty()
        return when {
            "serie" in type -> TitleKind.SERIES
            "película" in type || "pelicula" in type || "cine" in type || "film" in type -> TitleKind.FILM
            else -> TitleKind.PROGRAMME
        }
    }

    private val AGE = Regex("\\d{1,2}")

    /** `No recomendable para menores de 12 años` is `12+`; "for everybody" says nothing. */
    private fun age(range: String?): String? = range?.let { AGE.find(it) }?.let { "${it.value}+" }
}
