package dev.xgimitv.home.core.rtve

import dev.xgimitv.home.core.TestTime
import dev.xgimitv.home.core.shelf.TitleKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * media-shelf AC-12, AC-13, AC-15, AC-16, AC-17, AC-19, AC-22. The `shelf/rtve-*.json` resources are RTVE responses
 * recorded on 2026-12-23 and trimmed; the routes are undocumented, so a shape change must read as a failure.
 */
class RtveParserTest {
    private fun fixture(name: String): String =
        assertNotNull(javaClass.getResource("/shelf/$name"), "missing fixture $name").readText()

    private val defaultChannels = listOf("tv1", "la2", "24h", "dep", "clan")

    @Test
    fun livesBecomeChannelsInConfigOrder() {
        val two = assertNotNull(RtveParser.lives(fixture("rtve-lives.json"), listOf("la2", "tv1", "gone")))
        assertEquals(listOf("la2", "tv1"), two.map { it.abbr })

        val la1 = two[1]
        assertEquals("La 1", la1.name)
        assertEquals("1688877", la1.idAsset)
        assertEquals("https://css.rtve.es/css/rtve.directos/logos_cadenas/tv-la1_nac.png", la1.logoUrl)
        assertEquals(Programme("ESPECIAL INFORMATIVO", TestTime.utc(2026, 12, 23, 8, 55), TestTime.utc(2026, 12, 23, 12, 0)), la1.now)
        assertEquals("MAÑANEROS 360", la1.next?.title)

        val five = assertNotNull(RtveParser.lives(fixture("rtve-lives.json"), defaultChannels))
        assertEquals(defaultChannels, five.map { it.abbr }, "themed channels and `peticion` items stay out")
    }

    @Test
    fun aBrokenOrNextlessItemDoesNotHideTheRest() {
        val json = """{"page":{"items":[
            {"tipo":"broadcast","schedAbbr":"tv1","canal":"La 1"},
            {"tipo":"broadcast","schedAbbr":"la2","canal":"La 2","idAsset":"2",
             "now":{"titulo":"Ahora","inicio":"23-12-2026 10:00:00","fin":"23-12-2026 11:00:00"},"next":null},
            {"tipo":"broadcast","schedAbbr":"24h","canal":"24 Horas","idAsset":"3","now":{"titulo":"X","inicio":"soon","fin":""}},
            "junk"
        ]}}"""
        val channels = assertNotNull(RtveParser.lives(json, defaultChannels))
        assertEquals(listOf("la2", "24h"), channels.map { it.abbr })
        assertEquals("Ahora", channels[0].now?.title)
        assertNull(channels[0].next)
        assertNull(channels[1].now)
    }

    @Test
    fun aChangedRouteIsAFailureNotEmpty() {
        assertNull(RtveParser.lives("<html>404</html>", defaultChannels))
        assertNull(RtveParser.lives("""{"error":"gone"}""", defaultChannels))
        assertNull(RtveParser.lives("""{"page":{"items":[{"renamed":1}]}}""", defaultChannels))
        assertNull(RtveParser.home("{}"))
        assertNull(RtveParser.collection("[]", expiring = false))
        assertNull(RtveParser.search("nope"))
        // A channel list in config that matches nothing is the user's choice, not a broken route.
        assertEquals(emptyList(), RtveParser.lives(fixture("rtve-lives.json"), listOf("zzz")))
    }

    private fun url(id: Int) = "https://api.rtve.es/api/collection/$id.json"

    @Test
    fun rowsArePickedByWholeWords() {
        val rows = assertNotNull(RtveParser.home(fixture("rtve-home.json")))
        assertTrue(rows.all { it.url.startsWith("https://api.rtve.es/api/collection/") }, "only collection rows")

        val picks = RtveRows.pick(rows, RtveRows.DEFAULT_PATTERNS)
        assertEquals(listOf("Последняя возможность", "Кино", "Сериалы"), picks.map { it.label })
        assertEquals(listOf(true, false, false), picks.map { it.expiring })
        assertEquals(listOf(url(2198)), picks[0].urls)
        assertEquals(listOf(url(1968), url(301)), picks[1].urls, "at most two rows per pattern, in RTVE's order")
        assertEquals(listOf(url(214), url(891)), picks[2].urls)

        assertEquals(emptyList(), RtveRows.pick(listOf(CatalogueRow("Próximamente en cines", url(1533))), listOf("cine")))
    }

    @Test
    fun aVanishedRowIsDropped() {
        val rows = listOf(CatalogueRow("Novedades en cine", url(35)), CatalogueRow("Documentales que tienes que ver", url(1139)))
        assertEquals(listOf("Кино"), RtveRows.pick(rows, RtveRows.DEFAULT_PATTERNS).map { it.label })
        assertEquals(listOf("Documentales que tienes que ver"), RtveRows.pick(rows, listOf("documentales")).map { it.label })
    }

    @Test
    fun collectionItemsBecomeTitles() {
        val cine = assertNotNull(RtveParser.collection(fixture("rtve-collection-cine.json"), expiring = false))
        assertEquals(3, cine.size)
        val first = cine[0]
        assertEquals("rtve:pr:136150", first.key)
        assertEquals("Cine de siempre", first.name)
        assertEquals(TitleKind.FILM, first.kind)
        assertEquals("12+", first.ageLabel)
        assertEquals(listOf("Drama"), first.genres)
        assertNull(first.seasons, "zero seasons is no seasons")
        assertEquals("https://img.rtve.es/imagenes/cine-de-siempre/1618225510084.jpg", first.posterUrl)
        assertFalse(first.expiring)

        val series = assertNotNull(RtveParser.collection(fixture("rtve-collection-series.json"), expiring = false))
        assertEquals(listOf(TitleKind.SERIES, TitleKind.SERIES, TitleKind.PROGRAMME), series.map { it.kind })
    }

    @Test
    fun anUnknownTypeIsAProgramme() {
        val json = """{"page":{"items":[
            {"id":"1","name":"Утро","programType":"Magazine"},
            {"id":"2","name":"Без типа"},
            {"id":"../x","name":"плохой id"},
            {"id":"3"}
        ]}}"""
        val titles = assertNotNull(RtveParser.collection(json, expiring = false))
        assertEquals(listOf("rtve:pr:1", "rtve:pr:2"), titles.map { it.key })
        assertEquals(listOf(TitleKind.PROGRAMME, TitleKind.PROGRAMME), titles.map { it.kind })
    }

    @Test
    fun expiringItemsAreMarked() {
        val titles = assertNotNull(RtveParser.collection(fixture("rtve-collection-cine.json"), expiring = true))
        assertTrue(titles.isNotEmpty() && titles.all { it.expiring })
    }

    @Test
    fun searchKeepsEveryResultOfAPage() {
        val page = assertNotNull(RtveParser.search(fixture("rtve-search.json")))
        assertEquals(listOf("rtve:pr:49552", "rtve:v:17350373"), page.titles.take(2).map { it.key })
        assertEquals(TitleKind.SERIES, page.titles[0].kind)
        assertEquals(3, page.titles[0].seasons)
        assertEquals(TitleKind.EPISODE, page.titles[1].kind)
        assertTrue(page.hasMore)

        // size=5 bounds programmes and videos each, so one response holds up to ten; «Ещё» asks for the next server
        // page, so anything dropped here could never be reached.
        fun items(from: Int) = (from until from + 5).joinToString(",") { """{"id":"$it","name":"n$it","title":"n$it"}""" }
        fun response(programPages: Int, videoPages: Int) = assertNotNull(
            RtveParser.search(
                """{"programs":{"page":{"items":[${items(1)}],"number":1,"totalPages":$programPages}},
                    "videos":{"page":{"items":[${items(10)}],"number":1,"totalPages":$videoPages}}}""",
            ),
        )
        val last = response(programPages = 1, videoPages = 1)
        assertEquals((1..5).map { "rtve:pr:$it" } + (10..14).map { "rtve:v:$it" }, last.titles.map { it.key })
        assertFalse(last.hasMore)
        assertTrue(response(programPages = 2, videoPages = 1).hasMore)
        assertTrue(response(programPages = 1, videoPages = 2).hasMore)
    }
}
