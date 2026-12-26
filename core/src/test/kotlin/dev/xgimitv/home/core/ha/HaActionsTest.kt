package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.home.TileState
import dev.xgimitv.home.core.home.TileStatus
import dev.xgimitv.home.core.setup.Secret
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** home-assistant slice 6 (AC-6, AC-2): tiles act, nothing flips before HA answers; the board is written sparingly. */
class HaActionsTest {
    private val lamp = "light.floor_lamp"
    private val movie = "scene.movie"
    private val bell = "button.bell"
    private val temp = "sensor.temp"
    private val gone = "switch.removed"
    private val dead = "fan.dead"
    private val tiles = listOf(lamp, movie, bell, temp, gone, dead).map { HaTile(it, it) }
    private val board = TileBoard.decode(null)

    private fun state(value: String) = EntityState(value, null, null)

    private fun snapshot(atMs: Long = 0) = board.apply(
        EntityUpdate(
            asked = tiles.map { it.entityId },
            added = mapOf(
                lamp to state("off"),
                movie to state("2026-12-26T10:00:00+00:00"),
                bell to state("unknown"),
                temp to state("21"),
                dead to state("unavailable"),
            ),
            changed = emptyMap(),
            removed = emptyList(),
        ),
        atMs,
    )

    private fun change(id: String, value: String, atMs: Long = 0) = board.apply(
        EntityUpdate(null, emptyMap(), mapOf(id to EntityChange(value, null, null, emptyList())), emptyList()),
        atMs,
    )

    private fun status(id: String, atMs: Long = 0) = board.status(id, atMs)

    @Test
    fun eachKindCallsItsOneAction() {
        val cases = mapOf(
            "light.a" to "light.toggle",
            "switch.a" to "switch.toggle",
            "input_boolean.a" to "input_boolean.toggle",
            "fan.a" to "fan.toggle",
            "scene.a" to "scene.turn_on",
            "script.a" to "script.turn_on",
            "button.a" to "button.press",
        )
        for ((entityId, action) in cases) {
            val requests = mutableListOf<HaRequest>()
            assertEquals(HaCall.OK, HaFlows.call({ requests += it; ok("{}") }, storedLink(), entityId), entityId)
            val request = requests.single()
            assertEquals("$BASE/api/webhook/$OLD_HOOK", request.url)
            val body = Json.parseToJsonElement(request.body).jsonObject
            assertEquals("call_service", body.getValue("type").jsonPrimitive.content)
            val data = body.getValue("data").jsonObject
            val called = data.getValue("domain").jsonPrimitive.content + "." + data.getValue("service").jsonPrimitive.content
            assertEquals(action, called, entityId)
            assertEquals(entityId, data.getValue("service_data").jsonObject.getValue("entity_id").jsonPrimitive.content)
        }
    }

    @Test
    fun kindsWithoutAnActionSendNothing() {
        for (entityId in listOf(
            "sensor.a", "binary_sensor.a", "cover.a", "lock.a", "alarm_control_panel.a", "homeassistant",
            "valve.a", "siren.a", "climate.a", "vacuum.a", "group.a", "lock_x.a", "light",
        )) {
            val called = HaFlows.call({ error("sent for $entityId") }, storedLink(), entityId)
            assertEquals(HaCall.NOT_SENT, called, entityId)
        }
    }

    @Test
    fun aRefusalIsToldApartFromNoAnswer() {
        fun call(response: HaResponse) = HaFlows.call({ response }, storedLink(), lamp)
        // The empty 200 is what HA answers when the action raised, as for a lock that needs a code.
        for (response in listOf(ok(""), ok("", 410), ok("{}", 400), ok("{}", 500))) {
            assertEquals(HaCall.REFUSED, call(response), "${response.status}")
        }
        for (response in listOf(HaResponse.failed(HaReason.NO_ANSWER), ok("", 502), ok("", 504))) {
            assertEquals(HaCall.NO_ANSWER, call(response), "${response.status} ${response.failure}")
        }
    }

    @Test
    fun aCallThatMayHaveArrivedIsNotSentAgain() {
        val link = HaLink(BASE, CLIENT_ID, Secret(REFRESH), Secret(OLD_HOOK), Secret("https://hooks.example.com/x"))
        var sent = 0
        assertEquals(HaCall.NO_ANSWER, HaFlows.call({ sent++; HaResponse.failed(HaReason.NO_ANSWER) }, link, lamp))
        assertEquals(1, sent, "a second toggle would undo the first")
        for (reason in listOf(HaReason.NAME_NOT_FOUND, HaReason.CERTIFICATE)) {
            var tried = 0
            assertEquals(HaCall.OK, HaFlows.call({ if (tried++ == 0) HaResponse.failed(reason) else ok("{}") }, link, lamp), "$reason")
        }
    }

    @Test
    fun aTileDoesNotFlipBeforeHaSaysSo() {
        snapshot()
        assertEquals(TileStatus(TileState.OFF, "выключено"), status(lamp))
        assertTrue(board.press(lamp, tiles, 0))
        assertEquals(TileStatus(TileState.PENDING, "отправляю…"), status(lamp))
        assertFalse(board.press(lamp, tiles, 100), "one request at a time")
        board.answered(lamp, ok = true, 200)
        assertEquals(TileStatus(TileState.OFF, "выключено"), status(lamp, 200), "the answer carries no state")
        change(lamp, "on", 300)
        assertEquals(TileStatus(TileState.ON, "включено"), status(lamp, 300))
        assertTrue(board.press(lamp, tiles, 400))
        board.answered(lamp, ok = false, 3_400)
        assertEquals(TileStatus(TileState.ON, "включено"), status(lamp, 3_400))
    }

    @Test
    fun aStateThatArrivesWhileAPressWaitsIsShownAfterAFailure() {
        snapshot()
        assertTrue(board.press(lamp, tiles, 0))
        change(lamp, "on", 100)
        assertEquals("отправляю…", status(lamp, 100).text)
        assertFalse(board.press(lamp, tiles, 200))
        board.answered(lamp, ok = false, 300)
        assertEquals(TileStatus(TileState.ON, "включено"), status(lamp, 300))
    }

    @Test
    fun aLiveToggleInAnUnknownStateIsNotSent() {
        snapshot()
        change(lamp, "unknown")
        assertFalse(board.press(lamp, tiles, 0))
    }

    @Test
    fun scenesAndButtonsSayTheyWereSent() {
        snapshot()
        for (id in listOf(movie, bell)) {
            assertEquals(TileStatus(TileState.OFF, "запустить"), status(id), id)
            assertTrue(board.press(id, tiles, 0))
            assertEquals("отправляю…", status(id).text)
            board.answered(id, ok = true, 1_000)
            assertEquals("отправлено", status(id, 2_999).text)
            assertEquals("запустить", status(id, 3_000).text)
        }
        assertTrue(board.press(movie, tiles, 4_000))
        board.answered(movie, ok = false, 5_000)
        assertEquals("запустить", status(movie, 5_000).text)
    }

    @Test
    fun onlyAConfiguredTileThatCanActIsSent() {
        snapshot()
        assertFalse(board.press("light.not_a_tile", tiles, 0))
        for (id in listOf(temp, gone, dead)) {
            val before = status(id)
            assertFalse(board.press(id, tiles, 0), id)
            assertEquals(before, status(id), id)
        }
    }

    @Test
    fun aStaleTileCanStillBePressed() {
        assertTrue(board.press(lamp, tiles, 0), "nothing received yet: the webhook may still work")
        board.answered(lamp, ok = false, 0)
        snapshot()
        board.lost(10)
        assertTrue(board.press(dead, tiles, 20), "what was unavailable then says nothing now")
        assertEquals("отправляю…", status(dead, 20).text)
        board.answered(dead, ok = true, 30)
        assertEquals(TileState.STALE, status(dead, 30).state)
    }

    @Test
    fun aRequestInFlightIsNotStored() {
        snapshot()
        board.press(lamp, tiles, 0)
        assertEquals(TileState.STALE, TileBoard.decode(board.save(0)).status(lamp, 0).state)
    }

    @Test
    fun changingValuesAreWrittenAtMostEveryThirtySeconds() {
        assertNull(board.saveInMs(0), "nothing received")
        snapshot()
        assertEquals(0L, board.saveInMs(0))
        board.save(0)
        assertNull(board.saveInMs(100_000), "nothing changed")
        change(lamp, "on", 1_000)
        change(lamp, "off", 2_000)
        assertEquals(28_000L, board.saveInMs(2_000))
        assertEquals(0L, board.saveInMs(30_000))
        val stored = TileBoard.decode(board.save(30_000))
        assertTrue("выключено" !in stored.status(lamp, 30_000).text, "restored values are stale")
        assertNull(board.saveInMs(30_000))
    }

    @Test
    fun aLostChannelAndALaterAliveAreWritten() {
        snapshot()
        board.save(0)
        board.lost(1_000)
        assertEquals(0L, board.saveInMs(1_000), "the age must survive a process death")
        board.save(1_000)
        board.lost(2_000)
        assertNull(board.saveInMs(2_000))
        snapshot(100_000)
        board.save(100_000)
        assertTrue(board.alive(200_000))
        assertEquals(0L, board.saveInMs(200_000))
    }

    @Test
    fun theHintSpeaksOfTogglingOnlyWhenATileToggles() {
        val hint = assertNotNull(HaTiles.hint(listOf(HaTile(temp, "t"), HaTile(lamp, "l"))))
        assertEquals("Home Assistant · плитки добавлены", hint.source)
        assertEquals("OK на плитке слева включает и выключает", hint.text)
        assertNull(HaTiles.hint(listOf(HaTile(temp, "t"), HaTile(movie, "m"))))
        assertNull(HaTiles.hint(emptyList()))
    }
}
