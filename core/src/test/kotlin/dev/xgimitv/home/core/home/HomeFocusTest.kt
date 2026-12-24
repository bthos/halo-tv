package dev.xgimitv.home.core.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The Home cross is a star (D-2): from the Tip each direction enters a zone at its first item, the key opposite the
 * entry direction or BACK returns to the Tip, nothing wraps and nothing leaks into a neighbouring zone.
 */
class HomeFocusTest {
    private val tip = Focus.Tip
    private fun at(zone: Zone, i: Int) = Focus.In(zone, i)
    private fun move(m: HomeModel, from: Focus, vararg keys: Key): Focus = keys.fold(from) { f, k -> HomeFocus.move(m, f, k) }

    @Test
    fun fromTheTipEachDirectionEntersItsZoneAtTheFirstItem() {
        val m = model()
        assertEquals(at(Zone.STRIP, 0), move(m, tip, Key.UP))
        assertEquals(at(Zone.ROOM, 0), move(m, tip, Key.LEFT))
        assertEquals(at(Zone.CONTENT, 0), move(m, tip, Key.RIGHT))
        assertEquals(at(Zone.DOCK, 0), move(m, tip, Key.DOWN))
    }

    @Test
    fun theKeyOppositeTheEntryDirectionReturnsToTheTipFromAnyItem() {
        val m = model()
        val opposite = mapOf(Zone.STRIP to Key.DOWN, Zone.ROOM to Key.RIGHT, Zone.CONTENT to Key.LEFT, Zone.DOCK to Key.UP)
        for ((zone, key) in opposite) {
            for (i in 0 until m.ids(zone).size) {
                assertEquals(tip, move(m, at(zone, i), key), "$zone item $i")
            }
        }
    }

    @Test
    fun backReturnsToTheTipFromAnyItemInOneStep() {
        val m = model()
        for (zone in Zone.entries) {
            for (i in 0 until m.ids(zone).size) {
                assertEquals(BackResult.MoveTo(tip), HomeFocus.back(m, at(zone, i)), "$zone item $i")
            }
        }
    }

    @Test
    fun columnsMoveWithUpAndDownAndDoNotWrap() {
        val m = model()
        for (zone in listOf(Zone.ROOM, Zone.CONTENT)) {
            val last = m.ids(zone).size - 1
            assertEquals(at(zone, 1), move(m, at(zone, 0), Key.DOWN))
            assertEquals(at(zone, 0), move(m, at(zone, 1), Key.UP))
            assertEquals(at(zone, 0), move(m, at(zone, 0), Key.UP), "$zone top")
            assertEquals(at(zone, last), move(m, at(zone, last), Key.DOWN), "$zone bottom")
        }
    }

    @Test
    fun rowsMoveWithLeftAndRightAndDoNotWrap() {
        val m = model()
        for (zone in listOf(Zone.STRIP, Zone.DOCK)) {
            val last = m.ids(zone).size - 1
            assertEquals(at(zone, 1), move(m, at(zone, 0), Key.RIGHT))
            assertEquals(at(zone, 0), move(m, at(zone, 1), Key.LEFT))
            assertEquals(at(zone, 0), move(m, at(zone, 0), Key.LEFT), "$zone start")
            assertEquals(at(zone, last), move(m, at(zone, last), Key.RIGHT), "$zone end")
        }
    }

    @Test
    fun theKeyPointingOutwardDoesNothingAndNeverLeaksIntoAnotherZone() {
        val m = model()
        assertEquals(at(Zone.ROOM, 1), move(m, at(Zone.ROOM, 1), Key.LEFT))
        assertEquals(at(Zone.CONTENT, 1), move(m, at(Zone.CONTENT, 1), Key.RIGHT))
        assertEquals(at(Zone.STRIP, 1), move(m, at(Zone.STRIP, 1), Key.UP))
        assertEquals(at(Zone.DOCK, 1), move(m, at(Zone.DOCK, 1), Key.DOWN))
        // Across keys never switch zones either: no diagonal shortcuts between room and dock.
        assertEquals(at(Zone.ROOM, 2), move(m, at(Zone.ROOM, 2), Key.DOWN))
        assertEquals(at(Zone.DOCK, 5), move(m, at(Zone.DOCK, 5), Key.RIGHT))
    }

    @Test
    fun enteringAZoneAgainAlwaysLandsOnItsFirstItem() {
        val m = model()
        val deep = move(m, tip, Key.LEFT, Key.DOWN, Key.DOWN)
        assertEquals(at(Zone.ROOM, 2), deep)
        assertEquals(at(Zone.ROOM, 0), move(m, deep, Key.RIGHT, Key.LEFT))
    }

    @Test
    fun theLongestPathToAnItemIsItsIndexPlusOnePress() {
        val m = model()
        assertEquals(at(Zone.DOCK, 5), move(m, tip, Key.DOWN, Key.RIGHT, Key.RIGHT, Key.RIGHT, Key.RIGHT, Key.RIGHT))
        assertEquals(at(Zone.ROOM, 2), move(m, tip, Key.LEFT, Key.DOWN, Key.DOWN))
    }

    @Test
    fun anEmptyZoneIsNotEntered() {
        val m = model(strip = 0, room = 0)
        assertEquals(tip, move(m, tip, Key.UP))
        assertEquals(tip, move(m, tip, Key.LEFT))
    }

    @Test
    fun everyItemIsReachableAndEveryItemCanLeaveInOnePress() {
        // No traps (a11y): breadth-first over the four keys from the initial focus.
        for (m in listOf(model(), model(strip = 0, room = 1, content = 1, dock = 2), model(tip = null), model(tip = null, strip = 0, dock = 2))) {
            val start = HomeFocus.hub
            val seen = mutableSetOf(start)
            val queue = ArrayDeque(listOf(start))
            while (queue.isNotEmpty()) {
                val f = queue.removeFirst()
                for (k in Key.entries) {
                    val next = HomeFocus.move(m, f, k)
                    if (seen.add(next)) queue.add(next)
                }
            }
            val items = Zone.entries.sumOf { m.ids(it).size } + 1
            assertEquals(items, seen.size, "reachable focus positions")
            for (f in seen) {
                if (f == HomeFocus.hub) continue
                assertTrue(HomeFocus.back(m, f) is BackResult.MoveTo, "BACK must leave $f")
            }
        }
    }

    @Test
    fun backOnAnUnhiddenTipDismissesItAsNotNow() {
        assertEquals(BackResult.DismissTip, HomeFocus.back(model(), tip))
    }

    @Test
    fun backOnAnAlreadyHiddenTipDoesNothing() {
        assertEquals(BackResult.Nothing, HomeFocus.back(model(tipHidden = true), tip))
    }

    // ---- no Tip: the clock card in the centre stays the hub (D-A6) ----

    private val noTip = model(tip = null)

    @Test
    fun withoutATipInitialFocusIsTheCentre() {
        assertEquals(tip, HomeFocus.hub)
        assertEquals(tip, noTip.focusOf(HomeModel.TIP_ID))
        assertEquals(HomeModel.TIP_ID, noTip.idOf(HomeFocus.hub))
    }

    @Test
    fun withoutATipEachDirectionEntersItsZoneAtTheFirstItem() {
        assertEquals(at(Zone.STRIP, 0), move(noTip, tip, Key.UP))
        assertEquals(at(Zone.ROOM, 0), move(noTip, tip, Key.LEFT))
        assertEquals(at(Zone.CONTENT, 0), move(noTip, tip, Key.RIGHT))
        assertEquals(at(Zone.DOCK, 0), move(noTip, tip, Key.DOWN))
    }

    @Test
    fun withoutATipBackFromAnyItemReturnsToTheCentre() {
        for (zone in Zone.entries) {
            for (i in 0 until noTip.ids(zone).size) {
                assertEquals(BackResult.MoveTo(tip), HomeFocus.back(noTip, at(zone, i)), "$zone item $i")
            }
        }
    }

    @Test
    fun aLauncherNeverExitsBackOnTheClockCardDoesNothing() {
        assertEquals(BackResult.Nothing, HomeFocus.back(noTip, tip))
    }

    // ---- a return (return-to-position) ----

    private fun spot(zone: Zone, id: String, index: Int) = Spot(id = id, row = zone.name, index = index)

    @Test
    fun restoreFindsTheItemInAnyZone() {
        val m = model()
        assertEquals(at(Zone.STRIP, 1), HomeFocus.restore(m, spot(Zone.STRIP, m.ids(Zone.STRIP)[1], 1)))
        assertEquals(at(Zone.ROOM, 2), HomeFocus.restore(m, spot(Zone.ROOM, "ha:r3", 0)))
        assertEquals(at(Zone.DOCK, 4), HomeFocus.restore(m, spot(Zone.DOCK, "app:p5", 4)))
        assertEquals(at(Zone.CONTENT, 1), HomeFocus.restore(m, spot(Zone.DOCK, "content:c2", 5)), "found outside its old zone")
    }

    @Test
    fun aGoneDockAppGivesItsNeighbour() {
        val m = model()
        assertEquals(at(Zone.DOCK, 2), HomeFocus.restore(m, spot(Zone.DOCK, "app:gone", 2)))
        assertEquals(at(Zone.DOCK, 5), HomeFocus.restore(m, spot(Zone.DOCK, "app:gone", 6)))
    }

    @Test
    fun aClearedChipWithNoNeighbourGivesTheTip() {
        // The other zones are full: a neighbour is only ever taken from the zone the item was in.
        assertEquals(tip, HomeFocus.restore(model(strip = 0), spot(Zone.STRIP, "chip:LOG", 0)))
    }

    @Test
    fun aReturnFromTheTipStaysOnTheTipWhateverItShows() {
        val left = Spot(id = HomeModel.TIP_ID)
        assertEquals(tip, HomeFocus.restore(model(), left))
        assertEquals(tip, HomeFocus.restore(model(tip = null), left))
        assertEquals(tip, HomeFocus.restore(model(), Spot()), "nothing recorded")
    }
}
