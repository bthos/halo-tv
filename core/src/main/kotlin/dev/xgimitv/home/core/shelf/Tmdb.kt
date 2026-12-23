package dev.xgimitv.home.core.shelf

import dev.xgimitv.home.core.setup.CheckResult
import dev.xgimitv.home.core.setup.Secret
import dev.xgimitv.home.core.setup.UrlText
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** A service that carries a title in the user's region; [launchable] when its app is installed. */
data class WatchProvider(val name: String, val packageName: String?, val launchable: Boolean)

object TmdbParser {
    const val POSTER_BASE = "https://image.tmdb.org/t/p/w342"
    const val BACKDROP_BASE = "https://image.tmdb.org/t/p/w1280"

    /**
     * The titles of a list response. Broken items and people are skipped. Null means the response is unusable and the
     * cache stays. [defaultKind] serves lists that do not say `media_type`.
     */
    fun titles(json: String, defaultKind: TitleKind? = null): List<ShelfTitle>? {
        val results = parseJson(json).array("results") ?: return null
        return results.mapNotNull { title(it, defaultKind) }
    }

    /** One title, as in a details response. */
    fun title(json: String, kind: TitleKind): ShelfTitle? = parseJson(json)?.let { title(it, kind) }

    private fun title(item: JsonElement, defaultKind: TitleKind?): ShelfTitle? {
        if (item !is JsonObject) return null
        val id = item.text("id")?.takeIf(::isNumericId) ?: return null
        val kind = when (item.string("media_type")) {
            "movie" -> TitleKind.FILM
            "tv" -> TitleKind.SERIES
            null -> defaultKind
            else -> null
        } ?: return null
        val name = item.string("title") ?: item.string("name") ?: return null
        val date = item.string("release_date") ?: item.string("first_air_date")
        return ShelfTitle(
            source = TitleSource.TMDB,
            id = id,
            kind = kind,
            name = name,
            year = date?.take(4)?.toIntOrNull(),
            posterUrl = item.string("poster_path")?.takeIf { it.startsWith("/") }?.let { POSTER_BASE + it },
            rating = item.double("vote_average")?.takeIf { it > 0 },
            backdropUrl = item.string("backdrop_path")?.takeIf { it.startsWith("/") }?.let { BACKDROP_BASE + it },
        )
    }

    private val VIDEO_KEY = Regex("[A-Za-z0-9_-]+")

    /** The YouTube video to play as the trailer: official trailers first, then trailers, then teasers. */
    fun trailerKey(json: String): String? =
        parseJson(json).array("results").orEmpty().mapNotNull { video ->
            val key = video.string("key")?.takeIf(VIDEO_KEY::matches) ?: return@mapNotNull null
            if (video.string("site") != "YouTube") return@mapNotNull null
            val type = when (video.string("type")) {
                "Trailer" -> 0
                "Teaser" -> 2
                else -> return@mapNotNull null
            }
            key to type + if (video.boolean("official") == true) 0 else 1
        }.minByOrNull { it.second }?.first

    private val OFFERS = listOf("flatrate", "free", "ads", "rent", "buy")

    /** The providers of [region], each once, subscription first. [map] names the app of a provider. */
    fun providers(json: String, region: String, map: Map<String, String>, installed: Set<String>): List<WatchProvider> {
        val offers = parseJson(json).obj("results").obj(region) ?: return emptyList()
        val names = LinkedHashSet<String>()
        for (offer in OFFERS) offers.array(offer).orEmpty().forEach { p -> p.string("provider_name")?.let(names::add) }
        val byName = map.mapKeys { it.key.lowercase() }
        return names.map { name ->
            val pkg = byName[name.lowercase()]
            WatchProvider(name, pkg, pkg != null && pkg in installed)
        }
    }
}

/** A request to send. It prints neither its query nor its headers: both can carry the key. */
data class ApiRequest(val url: String, val headers: Map<String, String> = emptyMap()) {
    override fun toString(): String = "ApiRequest(${url.substringBefore('?')})"
}

object TmdbRequests {
    private const val BASE = "https://api.themoviedb.org/3"

    /** A read access token is a JWT and goes in a header; a v3 key goes in the query. */
    private val READ_TOKEN = Regex("eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+")

    fun authCheck(key: Secret): ApiRequest = request(key, "/authentication")

    fun trending(key: Secret, language: String): ApiRequest = request(key, "/trending/all/week", language(language))

    fun popular(key: Secret, kind: TitleKind, language: String): ApiRequest =
        request(key, "/${path(kind)}/popular", language(language))

    fun details(key: Secret, title: ShelfTitle, language: String): ApiRequest =
        request(key, "/${path(title.kind)}/${title.id}", language(language))

    fun videos(key: Secret, title: ShelfTitle, language: String): ApiRequest = request(
        key,
        "/${path(title.kind)}/${title.id}/videos",
        language(language) + "&include_video_language=" + UrlText.encode("${language.substringBefore('-')},en,null"),
    )

    fun providers(key: Secret, title: ShelfTitle): ApiRequest = request(key, "/${path(title.kind)}/${title.id}/watch/providers")

    private fun path(kind: TitleKind): String = if (kind == TitleKind.SERIES) "tv" else "movie"

    private fun language(language: String): String = "language=" + UrlText.encode(language)

    private fun request(key: Secret, path: String, query: String = ""): ApiRequest {
        if (READ_TOKEN.matches(key.value)) {
            val url = BASE + path + if (query.isEmpty()) "" else "?$query"
            return ApiRequest(url, mapOf("Authorization" to "Bearer ${key.value}"))
        }
        val separator = if (query.isEmpty()) "" else "&"
        return ApiRequest("$BASE$path?$query${separator}api_key=${UrlText.encode(key.value)}")
    }
}

object TmdbKey {
    /** The key without the white space a paste brings, or null when nothing is left. */
    fun normalize(input: String): Secret? = input.filterNot { it.isWhitespace() }.takeIf { it.isNotEmpty() }?.let(::Secret)

    /** What `/authentication` answered; [httpStatus] is null when nothing came back. */
    fun result(httpStatus: Int?): CheckResult = when (httpStatus) {
        200 -> CheckResult.ACCEPTED
        401 -> CheckResult.REJECTED
        else -> CheckResult.UNCHECKED
    }
}
