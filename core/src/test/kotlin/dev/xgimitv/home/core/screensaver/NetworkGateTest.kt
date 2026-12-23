package dev.xgimitv.home.core.screensaver

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** AC-16: every request goes through the gate, so with the master off none is made. */
class NetworkGateTest {
    private var switches = NetworkSwitches()
    private var calls = 0
    private val gate = NetworkGate { switches }

    private fun fetch(feature: NetFeature) = gate.run(feature) { ++calls }

    @Test
    fun withTheMasterOffNothingIsCalled() {
        switches = NetworkSwitches(master = false)
        NetFeature.entries.forEach { assertNull(fetch(it)) }
        assertEquals(0, calls)
    }

    @Test
    fun eachFeatureHasItsOwnSwitch() {
        switches = NetworkSwitches(sceneVideo = false)
        assertNull(fetch(NetFeature.SCENE_VIDEO))
        assertEquals(1, fetch(NetFeature.COVER_LINKS))
        switches = NetworkSwitches(coverLinks = false)
        assertNull(fetch(NetFeature.COVER_LINKS))
        assertEquals(2, fetch(NetFeature.SCENE_VIDEO))
    }

    @Test
    fun aSwitchTakesEffectWithoutARestart() {
        assertEquals(1, fetch(NetFeature.SCENE_VIDEO))
        switches = NetworkSwitches(master = false)
        assertNull(fetch(NetFeature.SCENE_VIDEO))
        assertEquals(1, calls)
    }
}

/** AC-16 (a): short connect and stall timeouts, and backoff between failed attempts. */
class NetworkRetryTest {
    private val now = 1_000_000L

    @Test
    fun connectAndStallTimeoutsAreAtMostFiveSeconds() {
        assertTrue(NetworkLimits.CONNECT_TIMEOUT_MS in 1..5_000)
        assertTrue(NetworkLimits.STALL_TIMEOUT_MS in 1..5_000)
    }

    @Test
    fun theFirstAttemptNeedsNoWait() {
        assertTrue(Retry().allowed(now))
    }

    @Test
    fun eachFailureDoublesTheWaitUpToFifteenMinutes() {
        var retry = Retry()
        var at = now
        for (wait in listOf(30_000L, 60_000, 120_000, 240_000, 480_000, 900_000, 900_000)) {
            retry = retry.failed(at)
            assertFalse(retry.allowed(at + wait - 1), "retried before $wait ms")
            assertTrue(retry.allowed(at + wait), "still waiting after $wait ms")
            at += wait
        }
    }

    @Test
    fun manyFailuresNeverOverflowIntoNoWait() {
        var retry = Retry()
        repeat(100) { retry = retry.failed(now) }
        assertFalse(retry.allowed(now + 899_999))
    }

    @Test
    fun aSuccessForgetsTheFailures() {
        val retry = Retry().failed(now).failed(now).succeeded()
        assertTrue(retry.allowed(now))
        assertTrue(retry.failed(now).allowed(now + 30_000))
    }
}
