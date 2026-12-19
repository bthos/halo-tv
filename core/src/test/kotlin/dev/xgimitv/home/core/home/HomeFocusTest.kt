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
    fun focusLandsOnTheTipWhenThereIsOne() {
        assertEquals(tip, HomeFocus.initial(model()))
    }

    @Test
    fun aHiddenTipStillHoldsTheFocus() {
        assertEquals(tip, HomeFocus.initial(model(tipHidden = true)))
    }

    @Test
    fun withoutATipFocusLandsOnTheFirstPinnedApp() {
        assertEquals(at(Zone.DOCK, 0), HomeFocus.initial(model(tip = null)))
    }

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
            val start = HomeFocus.initial(m)
            val seen = mutableSetOf(start)
            val queue = ArrayDeque(listOf(start))
            while (queue.isNotEmpty()) {
                val f = queue.removeFirst()
                for (k in Key.entries) {
                    val next = HomeFocus.move(m, f, k)
                    if (seen.add(next)) queue.add(next)
                }
            }
            val items = Zone.entries.sumOf { m.ids(it).size } + (if (m.tip != null) 1 else 0)
            assertEquals(items, seen.size, "reachable focus positions")
            for (f in seen) {
                if (f == HomeFocus.hub(m)) continue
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

    @Test
    fun homeKeyPutsFocusOnTheTipWithoutReRanking() {
        assertEquals(tip, HomeFocus.hub(model()))
    }

    // ---- no Tip: the first pinned app is the hub (proposed rule, ux-design Q-12; confirm at UAT) ----

    private val noTip = model(tip = null)
    private val hub = at(Zone.DOCK, 0)

    @Test
    fun withoutATipTheHubItemEntersTheOtherZonesAndDownStepsAlongTheDock() {
        assertEquals(at(Zone.STRIP, 0), move(noTip, hub, Key.UP))
        assertEquals(at(Zone.ROOM, 0), move(noTip, hub, Key.LEFT))
        assertEquals(at(Zone.CONTENT, 0), move(noTip, hub, Key.RIGHT))
        assertEquals(at(Zone.DOCK, 1), move(noTip, hub, Key.DOWN))
    }

    @Test
    fun withoutATipEveryZoneReturnsToTheHubInOnePress() {
        assertEquals(hub, move(noTip, at(Zone.STRIP, 1), Key.DOWN))
        assertEquals(hub, move(noTip, at(Zone.ROOM, 2), Key.RIGHT))
        assertEquals(hub, move(noTip, at(Zone.CONTENT, 3), Key.LEFT))
        assertEquals(hub, move(noTip, at(Zone.DOCK, 4), Key.UP))
        assertEquals(BackResult.MoveTo(hub), HomeFocus.back(noTip, at(Zone.ROOM, 1)))
    }

    @Test
    fun withoutATipTheDockStillWalksWithLeftAndRightFromTheSecondItem() {
        assertEquals(at(Zone.DOCK, 2), move(noTip, at(Zone.DOCK, 1), Key.RIGHT))
        assertEquals(hub, move(noTip, at(Zone.DOCK, 1), Key.LEFT))
    }

    @Test
    fun aLauncherNeverExitsBackOnTheHubDoesNothing() {
        assertEquals(BackResult.Nothing, HomeFocus.back(noTip, hub))
    }

    @Test
    fun aDockOfOnlyEndcapsStillGivesFocusAHome() {
        val m = model(tip = null, dock = 2)
        assertEquals(at(Zone.DOCK, 0), HomeFocus.initial(m))
        assertEquals(at(Zone.DOCK, 1), move(m, hub, Key.DOWN))
    }
}
