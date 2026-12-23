package dev.xgimitv.home.core.rtve

import dev.xgimitv.home.core.shelf.ShelfLink
import dev.xgimitv.home.core.shelf.ShelfTitle
import dev.xgimitv.home.core.shelf.TitleKind
import dev.xgimitv.home.core.shelf.TitleSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** media-shelf AC-18, AC-19, AC-22. Link forms verified on the XK03H on 2026-12-20 (spec, device finding). */
class RtveLinksTest {
    private val app = "rtve.tablet.android"

    private fun link(path: String) = ShelfLink("https://play.rtve.es/$path", app, "rtve.tablet.android.MainActivity")

    private fun title(kind: TitleKind, source: TitleSource = TitleSource.RTVE) = ShelfTitle(source, "49552", kind, "Isabel")

    @Test
    fun linksUseIdsOnTheNewApp() {
        assertEquals(link("d/1688877"), RtveLinks.channel("1688877"))
        assertEquals(link("pr/49552"), RtveLinks.programme("49552"))
        assertEquals(link("v/17350373"), RtveLinks.episode("17350373"))
        for (kind in listOf(TitleKind.FILM, TitleKind.SERIES, TitleKind.PROGRAMME)) {
            assertEquals(link("pr/49552"), RtveLinks.of(title(kind)), "$kind")
        }
        assertEquals(link("v/49552"), RtveLinks.of(title(TitleKind.EPISODE)))
        assertNull(RtveLinks.of(title(TitleKind.FILM, TitleSource.TMDB)))
        assertNull(RtveLinks.channel("../x"), "ids come from a remote response")
        assertNull(RtveLinks.programme(""))
    }

    @Test
    fun withoutTheAppTheStoreOpens() {
        val channel = assertNotNull(RtveLinks.channel("1688877"))
        assertEquals(channel, RtveLinks.resolve(channel, setOf(app)))
        assertEquals(RtveLinks.STORE, RtveLinks.resolve(channel, setOf("com.rtve.androidtv")))
        assertEquals("market://details?id=rtve.tablet.android", RtveLinks.STORE.uri)
    }

    @Test
    fun searchAsksForFiveByPage() {
        val base = "https://api.rtve.es/api/search/results?search="
        val tail = "&context=tve&tipology=video&type=completo&size=5&page="
        assertEquals("${base}Isabel%20la%20Cat%C3%B3lica${tail}1", RtveRoutes.search("Isabel la Católica"))
        assertEquals("${base}a%26size%3D99${tail}2", RtveRoutes.search("a&size=99", page = 2))
        assertNull(RtveRoutes.search("   "))
    }

    @Test
    fun debugLineDropsTheQuery() {
        assertEquals("api.rtve.es/api/search/results", RtveRoutes.debugName(RtveRoutes.search("секрет")!!))
        assertTrue(RtveRoutes.debugName(RtveRoutes.LIVES).endsWith("/api/lives/agr-directos/1/directos.json"))
        assertEquals("www.rtve.es/play/index_apps.json", RtveRoutes.debugName(RtveRoutes.HOME))
    }
}
