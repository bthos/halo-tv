package dev.xgimitv.home.core.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** While Home is visible nothing moves, resizes or reorders; only a tile's status text and mark change in place (UX-R2). */
class HomeModelTest {
    private val on = TileStatus(TileState.ON, "включено")

    @Test
    fun aStatusUpdateChangesTheTileInPlaceAndNothingElse() {
        val m = model()
        val updated = m.withTileStatus("ha:r2", on)
        assertEquals(m.layoutSignature, updated.layoutSignature)
        assertEquals(on, (updated.room[1] as HaTileItem).status)
        assertEquals(m.room[0], updated.room[0])
        assertEquals(m.room[2], updated.room[2])
        assertEquals(m.content, updated.content)
        assertEquals(m.dock, updated.dock)
        assertEquals(m.tip, updated.tip)
    }

    @Test
    fun pendingAndStaleAreStatusChangesToo() {
        val m = model()
        val pending = m.withTileStatus("ha:r1", TileStatus(TileState.PENDING, "отправляю…"))
        val stale = pending.withTileStatus("ha:r1", TileStatus(TileState.STALE, "нет связи · 3 ч назад"))
        assertEquals(m.layoutSignature, stale.layoutSignature)
        assertEquals(TileState.STALE, (stale.room[0] as HaTileItem).status.state)
    }

    @Test
    fun anUnknownTileIdChangesNothing() {
        val m = model()
        assertEquals(m, m.withTileStatus("ha:nope", on))
    }

    @Test
    fun theStatusStripMayChangeLiveWithoutMovingAnyZone() {
        // UX-R9: a microphone that goes live is shown at once; it never changes what the zones hold.
        val m = model(strip = 0)
        assertEquals(m.layoutSignature, m.copy(strip = listOf(fakeChip(0))).layoutSignature)
    }

    @Test
    fun theLayoutSignatureSeesAddedRemovedAndReorderedItems() {
        val m = model()
        assertNotEquals(m.layoutSignature, m.copy(room = m.room + roomTile(9)).layoutSignature)
        assertNotEquals(m.layoutSignature, m.copy(dock = m.dock.dropLast(1)).layoutSignature)
        assertNotEquals(m.layoutSignature, m.copy(content = m.content.reversed()).layoutSignature)
        assertNotEquals(m.layoutSignature, m.copy(tip = null).layoutSignature)
    }

    @Test
    fun everyFocusPositionHasAnIdAndTheIdFindsItAgain() {
        val m = model()
        val all = listOf<Focus>(Focus.Tip) + Zone.entries.flatMap { z -> m.ids(z).indices.map { Focus.In(z, it) } }
        for (f in all) {
            assertEquals(f, m.focusOf(m.idOf(f)), "round trip $f")
        }
        assertEquals(all.size, all.map { m.idOf(it) }.toSet().size, "ids are unique")
    }

    @Test
    fun anIdThatIsNoLongerOnHomeFindsNothing() {
        assertNull(model().focusOf("app:uninstalled"))
    }

    // ---- subscreens: BACK restores focus to the item that opened them ----

    @Test
    fun backFromASubscreenRestoresTheOpeningItem() {
        val stack = NavStack.EMPTY.push(Screen.APPS, Spot(id = "dock:apps"))
        val pop = stack.pop()!!
        assertEquals("dock:apps", pop.below.id)
        assertEquals(NavStack.EMPTY, pop.stack)
    }

    @Test
    fun nestedScreensRestoreInReverseOrder() {
        val stack = NavStack.EMPTY.push(Screen.SETTINGS, Spot(id = "dock:settings")).push(Screen.SETTINGS_ABOUT_DATA, Spot(id = "row:shelf"))
        val first = stack.pop()!!
        assertEquals("row:shelf", first.below.id)
        assertEquals(Screen.SETTINGS, first.stack.top)
        assertEquals("dock:settings", first.stack.pop()!!.below.id)
    }

    @Test
    fun anEmptyStackIsHomeAndBackThereExitsNothing() {
        assertNull(NavStack.EMPTY.pop())
        assertNull(NavStack.EMPTY.top)
        assertTrue(NavStack.EMPTY.push(Screen.LOG, Spot()).top == Screen.LOG)
    }

    @Test
    fun popReturnsTheWholeSpotOfTheLevelBelow() {
        val below = Spot(
            id = "card:7", row = "series", rowIndex = 2, index = 6, first = 3, offset = 540, offsetX = 128,
            scrollX = mapOf("films" to 900), order = listOf("7", "3"), orderedAtMs = 5L, picked = 2,
        )
        assertEquals(below, NavStack.EMPTY.push(Screen.RTVE, below).pop()!!.below)
    }
}
