package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.confirm.ArmedConfirm
import dev.xgimitv.home.core.home.TileState
import dev.xgimitv.home.core.home.TileStatus
import dev.xgimitv.home.core.setup.Secret
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * home-assistant slice 7 (AC-6): covers and locks. A lock or a garage is never opened by one press, by a second press
 * that answers an older state, or by a request sent twice.
 */
class HaCoversLocksTest {
    private val door = "lock.front_door"
    private val garage = "cover.garage"
    private val curtain = "cover.curtain"
    private val plain = "cover.plain"

    /** Stored unmarked on purpose: the guard must not rest on the mark for a lock or a garage. */
    private val tiles = listOf(door, garage, curtain, plain).map { HaTile(it, it) }
    private val board = TileBoard.decode(null)

    private fun snapshot(lock: String = "locked", cover: String = "closed", atMs: Long = 0) = board.apply(
        EntityUpdate(
            asked = tiles.map { it.entityId },
            added = mapOf(
                door to EntityState(lock, null, null),
                garage to EntityState(cover, null, "garage"),
                curtain to EntityState(cover, null, "curtain"),
                plain to EntityState(cover, null, null),
            ),
            changed = emptyMap(),
            removed = emptyList(),
        ),
        atMs,
    )

    private fun change(id: String, value: String) = board.apply(
        EntityUpdate(null, emptyMap(), mapOf(id to EntityChange(value, null, null, emptyList())), emptyList()),
        0,
    )

    @Test
    fun theStateSaysWhichWayOkGoes() {
        val locks = mapOf("locked" to "unlock", "unlocked" to "lock", "open" to "lock")
        for ((state, action) in locks) {
            snapshot(lock = state)
            assertEquals(action, board.action(door), state)
        }
        val covers = mapOf("closed" to "open_cover", "open" to "close_cover")
        for ((state, action) in covers) {
            snapshot(cover = state)
            for (id in listOf(garage, curtain, plain)) assertEquals(action, board.action(id), "$id $state")
        }
    }

    @Test
    fun nothingIsSentInAStateThatDoesNotSayTheDirection() {
        for (state in listOf("locking", "unlocking", "opening", "jammed", "unknown", "unavailable", "")) {
            snapshot(lock = state)
            assertNull(board.action(door), state)
            assertFalse(board.canPress(door, tiles), state)
        }
        for (state in listOf("opening", "closing", "unknown", "unavailable", "")) {
            snapshot(cover = state)
            assertNull(board.action(garage), state)
            assertFalse(board.canPress(garage, tiles), state)
        }
    }

    @Test
    fun aStateNobodyListedHasNoAction() {
        for (state in listOf("none", "on", "off", "LOCKED", "Closed", "stopped")) {
            snapshot(lock = state, cover = state)
            for (id in listOf(door, garage, curtain)) {
                assertNull(board.action(id), "$id $state")
                assertFalse(board.canPress(id, tiles), "$id $state")
            }
        }
    }

    @Test
    fun aStateThatIsNotCurrentOpensNothing() {
        assertNull(board.action(door), "never received")
        assertFalse(board.press(door, tiles, 0, "unlock"))
        snapshot()
        board.lost(10)
        val restored = TileBoard.decode(board.encode())
        for (stale in listOf(board, restored)) {
            for ((id, asked) in listOf(door to "unlock", garage to "open_cover", curtain to "open_cover")) {
                assertNull(stale.action(id), id)
                assertFalse(stale.canPress(id, tiles), id)
                assertFalse(stale.press(id, tiles, 20, asked), id)
            }
        }
    }

    @Test
    fun aPressThatDoesNotNameTheActionSendsNothing() {
        snapshot()
        for (id in listOf(door, garage, curtain, plain)) assertFalse(board.press(id, tiles, 0), id)
        assertFalse(board.press(door, tiles, 0, "lock"), "the other direction")
        assertFalse(board.press(garage, tiles, 0, "toggle"))
        assertTrue(board.press(door, tiles, 0, "unlock"))
        assertFalse(board.press(door, tiles, 100, "unlock"), "one request at a time")
        assertFalse(board.press("lock.not_a_tile", tiles, 0, "unlock"))
    }

    @Test
    fun anAnswerThatArrivedLateDoesNotTurnIntoTheOppositeAction() {
        snapshot(lock = "unlocked", cover = "open")
        // Armed to lock and to close; someone else did it first.
        change(door, "locked")
        change(garage, "closed")
        assertFalse(board.press(door, tiles, 0, "lock"))
        assertFalse(board.press(garage, tiles, 0, "close_cover"))
    }

    @Test
    fun locksAndCoversConfirmByDefault() {
        snapshot()
        assertTrue(board.confirmRequired(door, tiles), "an unmarked lock")
        assertTrue(board.confirmRequired(garage, tiles), "an unmarked garage")
        assertTrue(board.confirmRequired(plain, tiles), "a cover of no class may be a garage")
        assertFalse(board.confirmRequired(curtain, tiles), "the owner took the mark off a curtain")
        assertTrue(board.confirmRequired(curtain, listOf(HaTile(curtain, "c", confirm = true))))
        assertEquals(
            listOf(true, true, false, true),
            HaTiles.specs(tiles, board, 0).map { it.confirm },
        )
    }

    @Test
    fun onlyKnownHarmlessCoversMayDoWithoutTheMark() {
        val classes = listOf("curtain", "blind", "shade", "shutter", "awning", "damper", "garage", "gate", "door", "window", "new_class", null)
        val ids = classes.indices.map { "cover.c$it" }
        board.apply(
            EntityUpdate(ids, ids.zip(classes).associate { (id, c) -> id to EntityState("closed", null, c) }, emptyMap(), emptyList()),
            0,
        )
        val unmarked = ids.map { HaTile(it, it) }
        assertEquals(classes.take(6), classes.filterIndexed { i, _ -> !board.confirmRequired(ids[i], unmarked) })
        assertTrue(board.confirmRequired("cover.never_received", listOf(HaTile("cover.never_received", "n"))))
    }

    @Test
    fun aMarkAloneDoesNotChangeOtherKinds() {
        val lamp = HaTile("light.lamp", "l")
        assertFalse(board.confirmRequired(lamp.entityId, listOf(lamp)))
        assertTrue(board.confirmRequired(lamp.entityId, listOf(lamp.copy(confirm = true))))
        assertFalse(board.confirmRequired("sensor.t", listOf(HaTile("sensor.t", "t", confirm = true))))
    }

    @Test
    fun eachActionIsCalledByItsOwnName() {
        val cases = mapOf(
            (door to "unlock") to "lock",
            (door to "lock") to "lock",
            (garage to "open_cover") to "cover",
            (garage to "close_cover") to "cover",
        )
        for ((press, domain) in cases) {
            val (id, action) = press
            val requests = mutableListOf<HaRequest>()
            assertEquals(HaCall.OK, HaFlows.call({ requests += it; ok("{}") }, storedLink(), id, action), action)
            val data = Json.parseToJsonElement(requests.single().body).jsonObject.getValue("data").jsonObject
            assertEquals(domain, data.getValue("domain").jsonPrimitive.content)
            assertEquals(action, data.getValue("service").jsonPrimitive.content)
            assertEquals(id, data.getValue("service_data").jsonObject.getValue("entity_id").jsonPrimitive.content)
        }
    }

    @Test
    fun anActionThatIsNotTheKindsOwnSendsNothing() {
        for ((id, action) in listOf(
            door to null, door to "open", door to "toggle", door to "open_cover",
            garage to null, garage to "toggle", garage to "unlock", garage to "set_cover_position",
            "light.a" to "turn_on", "sensor.a" to "unlock", "alarm_control_panel.a" to "unlock",
        )) {
            assertEquals(HaCall.NOT_SENT, HaFlows.call({ error("sent $action for $id") }, storedLink(), id, action), "$id $action")
        }
    }

    @Test
    fun anOpeningThatMayHaveArrivedIsNotSentAgain() {
        val link = HaLink(BASE, CLIENT_ID, Secret(REFRESH), Secret(OLD_HOOK), Secret("https://hooks.example.com/x"))
        for (response in listOf(HaResponse.failed(HaReason.NO_ANSWER), ok("{}", 500), ok(""))) {
            var sent = 0
            assertTrue(HaFlows.call({ sent++; response }, link, door, "unlock") != HaCall.OK)
            assertEquals(1, sent, "${response.status} ${response.failure}")
        }
    }

    @Test
    fun coversAndLocksSayTheirState() {
        val locks = mapOf(
            "locked" to TileStatus(TileState.OFF, "заперто"),
            "unlocked" to TileStatus(TileState.ON, "открыто"),
            "open" to TileStatus(TileState.ON, "открыто"),
            "locking" to TileStatus(TileState.ON, "запирается…"),
            "unlocking" to TileStatus(TileState.ON, "открывается…"),
            "opening" to TileStatus(TileState.ON, "открывается…"),
            "jammed" to TileStatus(TileState.STALE, "заклинило"),
            "unknown" to TileStatus(TileState.STALE, "недоступно"),
        )
        for ((state, status) in locks) {
            snapshot(lock = state)
            assertEquals(status, board.status(door, 0), state)
        }
        val covers = mapOf(
            "closed" to TileStatus(TileState.OFF, "закрыто"),
            "open" to TileStatus(TileState.ON, "открыто"),
            "opening" to TileStatus(TileState.ON, "открывается…"),
            "closing" to TileStatus(TileState.ON, "закрывается…"),
        )
        for ((state, status) in covers) {
            snapshot(cover = state)
            assertEquals(status, board.status(garage, 0), state)
        }
    }

    @Test
    fun aLockDoesNotFlipBeforeHaSaysSo() {
        snapshot()
        assertTrue(board.press(door, tiles, 0, "unlock"))
        assertEquals("отправляю…", board.status(door, 0).text)
        board.answered(door, ok = true, 100)
        assertEquals("заперто", board.status(door, 100).text)
    }

    @Test
    fun theLockPictureNeverClaimsWhatHaHasNotSaid() {
        assertEquals(LockPicture.UNKNOWN, board.lockPicture(door), "never received")
        snapshot(lock = "unlocked")
        assertEquals(LockPicture.UNLOCKED, board.lockPicture(door))
        assertTrue(board.press(door, tiles, 0, "lock"))
        assertEquals(LockPicture.UNLOCKED, board.lockPicture(door), "pending keeps the old picture")
        change(door, "locked")
        assertEquals(LockPicture.LOCKED, board.lockPicture(door))
        for (state in listOf("jammed", "unavailable", "unknown")) {
            change(door, state)
            assertEquals(LockPicture.UNKNOWN, board.lockPicture(door), state)
        }
        snapshot()
        board.lost(10)
        assertEquals(LockPicture.UNKNOWN, board.lockPicture(door), "stale")
    }

    @Test
    fun theHintAboutSwitchingIsNotSaidForCoversAndLocks() {
        assertNull(HaTiles.hint(tiles))
    }

    @Test
    fun theArmedTileSaysWhichWayItWillGo() {
        for (action in listOf("unlock", "open_cover")) assertEquals("открыть? OK ещё раз", HaTiles.armedText(action), action)
        for (action in listOf("lock", "close_cover")) assertEquals("закрыть? OK ещё раз", HaTiles.armedText(action), action)
        for (action in listOf("toggle", "turn_on", "press", null)) assertEquals(ArmedConfirm.LABEL, HaTiles.armedText(action))
        assertNotEquals(HaTiles.armedText("unlock"), HaTiles.armedText("lock"))
    }
}
