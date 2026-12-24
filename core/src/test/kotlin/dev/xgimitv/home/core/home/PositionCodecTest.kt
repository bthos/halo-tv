package dev.xgimitv.home.core.home

import dev.xgimitv.home.core.shelf.SearchState
import dev.xgimitv.home.core.shelf.ShelfKind
import dev.xgimitv.home.core.shelf.ShelfTitle
import dev.xgimitv.home.core.shelf.TitleKind
import dev.xgimitv.home.core.shelf.TitleSource
import dev.xgimitv.home.core.system.AccessId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The record written at a Leave: what survives a killed process (AC-6), and what is thrown away instead (AC-7, AC-8). */
class PositionCodecTest {
    private val boot = 41
    private val build = 1_766_500_000_000L

    private val home = Spot(id = "content:rtve", row = "CONTENT", index = 3, first = 1)
    private val rtve = Spot(id = "search:3", row = "search", index = 3, offset = 412, offsetX = 96, scrollX = mapOf("series" to 640))
    private val title = ShelfTitle(TitleSource.RTVE, "77", TitleKind.PROGRAMME, "Cuéntame")

    private fun position(
        nav: NavStack = NavStack.EMPTY.push(Screen.APPS, home),
        top: Spot = Spot(id = "app:p3", offset = 200),
    ) = Position(boot = boot, build = build, nav = nav, top = top)

    private fun decode(position: Position) = PositionCodec.decode(PositionCodec.encode(position), boot, build)

    @Test
    fun aDeepPositionWithSearchAndOrderSurvivesEncoding() {
        val search = SearchState("cuéntame").apply {
            titles = listOf(title)
            shown = 5
            page = 2
            hasMore = true
            loading = false
        }
        val saved = Position(
            boot = boot,
            build = build,
            nav = NavStack.EMPTY.push(Screen.RTVE, home).push(Screen.MOVIE, rtve),
            top = Spot(id = "trailer", order = listOf("b", "a"), orderedAtMs = 123L, picked = 4),
            shelf = ShelfKind.WATCHLIST,
            card = title.key,
            search = search,
            accessOpened = AccessId.MEDIA,
        )
        val read = assertNotNull(decode(saved))
        assertEquals(saved.nav, read.nav)
        assertEquals(saved.top, read.top)
        assertEquals(ShelfKind.WATCHLIST, read.shelf)
        assertEquals(title.key, read.card)
        assertEquals(AccessId.MEDIA, read.accessOpened)
        val results = assertNotNull(read.search)
        assertEquals("cuéntame", results.query)
        assertEquals(listOf(title), results.titles)
        assertEquals(5, results.shown)
        assertEquals(2, results.page)
        assertEquals(true, results.hasMore)
        assertEquals(false, results.loading)
        assertEquals(false, results.failed)
    }

    @Test
    fun theLeftAppAndTitleSurviveEncoding() {
        val read = assertNotNull(decode(position().copy(closed = "com.plexapp.android", closedKey = "title:rtve:pr:77")))
        assertEquals("com.plexapp.android", read.closed)
        assertEquals("title:rtve:pr:77", read.closedKey)
    }

    @Test
    fun anotherBootGivesNothing() {
        val text = PositionCodec.encode(position())
        assertNotNull(PositionCodec.decode(text, boot, build))
        assertNull(PositionCodec.decode(text, boot + 1, build))
    }

    @Test
    fun anUnknownBootCountGivesNothing() {
        // -1 is what the system gives when it has no boot count: two of them say nothing about a reboot.
        val text = PositionCodec.encode(position().copy(boot = -1))
        assertNull(PositionCodec.decode(text, -1, build))
        assertNull(PositionCodec.decode(PositionCodec.encode(position()), -1, build))
    }

    @Test
    fun damagedTextGivesNothing() {
        val good = PositionCodec.encode(position())
        for (text in listOf(null, "", "   ", "not a record", "{}", "[]", "null", good.dropLast(5), good.replaceFirst("{", "{\"surprise\":1,"))) {
            assertNull(PositionCodec.decode(text, boot, build), "decoded: $text")
        }
    }

    @Test
    fun anotherFormatOrBuildGivesNothing() {
        assertNull(decode(position().copy(format = Position.FORMAT + 1)))
        assertNull(PositionCodec.decode(PositionCodec.encode(position()), boot, build + 1))
    }

    @Test
    fun anUnknownScreenGivesNothing() {
        val text = PositionCodec.encode(position())
        assertNull(PositionCodec.decode(text.replace("APPS", "NO_SUCH_SCREEN"), boot, build))
        // Screens that are never restored are as unusable as unknown ones.
        for (screen in listOf(Screen.SETUP, Screen.SETTINGS_HA)) {
            assertNull(decode(position(nav = NavStack.EMPTY.push(screen, home))), "$screen")
        }
    }

    @Test
    fun aShelfOrCardWithoutItsParameterGivesNothing() {
        val shelf = position(nav = NavStack.EMPTY.push(Screen.SHELF, home))
        val card = position(nav = NavStack.EMPTY.push(Screen.MOVIE, home))
        assertNull(decode(shelf))
        assertNull(decode(card))
        assertNotNull(decode(shelf.copy(shelf = ShelfKind.TRENDS)))
        assertNotNull(decode(card.copy(card = title.key)))
    }

    @Test
    fun aPhoneSetupScreenIsRecordedAsItsOpener() {
        val nav = NavStack.EMPTY.push(Screen.RTVE, home).push(Screen.SETUP, rtve)
        val saved = Position.capture(boot = boot, build = build, nav = nav, top = Spot(id = "field"))
        assertEquals(NavStack.EMPTY.push(Screen.RTVE, home), saved.nav)
        assertEquals(rtve, saved.top)

        val other = Position.capture(boot = boot, build = build, nav = NavStack.EMPTY.push(Screen.RTVE, home), top = rtve)
        assertEquals(NavStack.EMPTY.push(Screen.RTVE, home), other.nav)
        assertEquals(rtve, other.top)
    }

    @Test
    fun aCardThatCannotBeBuiltGivesTheLevelBelow() {
        val saved = position(nav = NavStack.EMPTY.push(Screen.RTVE, home).push(Screen.MOVIE, rtve), top = Spot(id = "open"))
            .copy(card = title.key)
        val without = saved.withCard(null)
        assertEquals(NavStack.EMPTY.push(Screen.RTVE, home), without.nav)
        assertEquals(rtve, without.top)
        assertNull(without.card)

        val built = saved.withCard(title)
        assertEquals(saved.nav, built.nav)
        assertEquals(saved.top, built.top)
    }

    @Test
    fun theWindowListAndTheScrolledColumnUnderItSurviveEncoding() {
        // virtual-window AC-5: the focused view, and Home's right column as it was scrolled.
        val tile = Spot(id = "content:window", row = "CONTENT", index = 5, contentFirst = 1)
        val saved = position(nav = NavStack.EMPTY.push(Screen.WINDOW, tile), top = Spot(id = "window:iss", index = 11))
        val read = assertNotNull(decode(saved))
        assertEquals(saved.nav, read.nav)
        assertEquals(saved.top, read.top)
    }
}
