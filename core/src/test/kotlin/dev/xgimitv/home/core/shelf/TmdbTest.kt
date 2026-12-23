package dev.xgimitv.home.core.shelf

import dev.xgimitv.home.core.setup.CheckResult
import dev.xgimitv.home.core.setup.Secret
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * media-shelf AC-2, AC-6, AC-7, AC-26. The JSON is written from TMDB's documented response shape; no key exists on the
 * build host, so nothing here was recorded from the live API.
 */
class TmdbTest {
    private val v3 = "0123456789abcdef0123456789abcdef"
    private val readToken = "eyJhbGciOiJIUzI1NiJ9.eyJhdWQiOiI3In0.c2ln"

    private val trending = """{"page":1,"results":[
        {"id":27205,"media_type":"movie","title":"Начало","release_date":"2010-07-15","poster_path":"/a.jpg","vote_average":8.4},
        {"id":1399,"media_type":"tv","name":"Игра престолов","first_air_date":"2011-04-17","poster_path":null,"vote_average":8.5},
        {"id":500,"media_type":"person","name":"Кто-то"},
        {"media_type":"movie","title":"без id"},
        {"id":7,"media_type":"movie"},
        "junk"
    ]}"""

    @Test
    fun trendingKeepsGoodItemsAndSkipsBrokenOnes() {
        val titles = assertNotNull(TmdbParser.titles(trending))
        assertEquals(listOf("tmdb:movie:27205", "tmdb:tv:1399"), titles.map { it.key })
        assertEquals(
            ShelfTitle(TitleSource.TMDB, "27205", TitleKind.FILM, "Начало", year = 2010, posterUrl = "https://image.tmdb.org/t/p/w342/a.jpg", rating = 8.4),
            titles[0],
        )
        assertEquals(TitleKind.SERIES, titles[1].kind)
        assertEquals(2011, titles[1].year)
        assertNull(titles[1].posterUrl)
    }

    @Test
    fun popularUsesTheDefaultKind() {
        val title = assertNotNull(TmdbParser.titles("""{"results":[{"id":1,"name":"Сериал"}]}""", TitleKind.SERIES)).single()
        assertEquals("tmdb:tv:1", title.key)
        assertNull(title.year)
        assertNull(title.rating)
    }

    @Test
    fun anUnusableResponseIsNotAnEmptyList() {
        assertNull(TmdbParser.titles("<html>502</html>"))
        assertNull(TmdbParser.titles("""{"status_code":7,"status_message":"Invalid API key"}"""))
        assertEquals(emptyList(), TmdbParser.titles("""{"results":[]}"""))
    }

    @Test
    fun requestsCarryLanguageAndKey() {
        val byKey = TmdbRequests.trending(Secret(v3), "ru-RU")
        assertTrue(byKey.url.startsWith("https://api.themoviedb.org/3/trending/all/week?"), byKey.url)
        assertTrue("language=ru-RU" in byKey.url)
        assertTrue("api_key=$v3" in byKey.url)
        assertEquals(emptyMap(), byKey.headers)

        val byToken = TmdbRequests.popular(Secret(readToken), TitleKind.FILM, "es-ES")
        assertTrue(byToken.url.startsWith("https://api.themoviedb.org/3/movie/popular?"), byToken.url)
        assertFalse(readToken in byToken.url)
        assertEquals("Bearer $readToken", byToken.headers["Authorization"])
        assertTrue("/3/tv/popular?" in TmdbRequests.popular(Secret(v3), TitleKind.SERIES, "ru-RU").url)

        val film = ShelfTitle(TitleSource.TMDB, "27205", TitleKind.FILM, "Начало")
        val series = ShelfTitle(TitleSource.TMDB, "1399", TitleKind.SERIES, "Игра престолов")
        val videos = TmdbRequests.videos(Secret(v3), film, "ru-RU").url
        assertTrue("/3/movie/27205/videos?" in videos && "include_video_language=" in videos, videos)
        assertTrue("/3/tv/1399/watch/providers" in TmdbRequests.providers(Secret(v3), series).url)

        assertFalse(v3 in byKey.toString(), "a request must not print the key")
        assertFalse(readToken in byToken.toString())
    }

    @Test
    fun keyShapeAndVerdict() {
        assertEquals(v3, TmdbKey.normalize("  $v3 \n")?.value)
        assertNull(TmdbKey.normalize(" \n "))
        assertTrue(TmdbRequests.authCheck(Secret(v3)).url.startsWith("https://api.themoviedb.org/3/authentication"))
        assertEquals(CheckResult.ACCEPTED, TmdbKey.result(200))
        assertEquals(CheckResult.REJECTED, TmdbKey.result(401))
        assertEquals(CheckResult.UNCHECKED, TmdbKey.result(429))
        assertEquals(CheckResult.UNCHECKED, TmdbKey.result(503))
        assertEquals(CheckResult.UNCHECKED, TmdbKey.result(null))
    }

    private fun video(key: String, type: String, official: Boolean, site: String = "YouTube") =
        """{"key":"$key","type":"$type","official":$official,"site":"$site"}"""

    private fun videos(vararg v: String) = """{"id":1,"results":[${v.joinToString(",")}]}"""

    @Test
    fun officialTrailerBeatsTeaser() {
        val all = videos(
            video("teaser", "Teaser", true),
            video("fan", "Trailer", false),
            video("vimeo", "Trailer", true, site = "Vimeo"),
            video("best", "Trailer", true),
        )
        assertEquals("best", TmdbParser.trailerKey(all))
        assertEquals("fan", TmdbParser.trailerKey(videos(video("teaser", "Teaser", true), video("fan", "Trailer", false))))
        assertEquals("teaser", TmdbParser.trailerKey(videos(video("teaser", "Teaser", true))))
    }

    @Test
    fun noYouTubeTrailerNoAction() {
        assertNull(TmdbParser.trailerKey(videos(video("f", "Featurette", true), video("v", "Trailer", true, site = "Vimeo"))))
        assertEquals(
            ShelfLink("https://www.youtube.com/watch?v=dQw4w9WgXcQ", "com.google.android.youtube.tv"),
            ShelfLinks.trailer("dQw4w9WgXcQ"),
        )
        assertNull(ShelfLinks.trailer("a&list=1"))
    }

    @Test
    fun providersOfTheRegionMapToInstalledApps() {
        val json = """{"id":1,"results":{
            "ES":{"link":"https://x","flatrate":[{"provider_id":8,"provider_name":"Netflix"},{"provider_id":2,"provider_name":"Plex"}],
                  "rent":[{"provider_id":2,"provider_name":"Plex"},{"provider_id":3,"provider_name":"Google Play Movies"}]},
            "US":{"flatrate":[{"provider_id":15,"provider_name":"Hulu"}]}}}"""
        val map = mapOf("netflix" to "com.netflix.ninja", "Plex" to "com.plexapp.android")

        assertEquals(
            listOf(
                WatchProvider("Netflix", "com.netflix.ninja", launchable = false),
                WatchProvider("Plex", "com.plexapp.android", launchable = true),
                WatchProvider("Google Play Movies", null, launchable = false),
            ),
            TmdbParser.providers(json, "ES", map, installed = setOf("com.plexapp.android")),
        )
        assertEquals(emptyList(), TmdbParser.providers(json, "FR", map, emptySet()))
    }
}
