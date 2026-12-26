package dev.xgimitv.home.core.status

import dev.xgimitv.home.core.TestTime.HOUR
import dev.xgimitv.home.core.TestTime.MIN
import kotlin.test.Test
import kotlin.test.assertEquals

/** UP strip: at most three chips by priority; a live microphone is always shown (UX-R9). */
class StatusChipsTest {
    private val now = 10 * HOUR

    private fun build(i: StatusInputs) = StatusChips.build(i, now)

    @Test
    fun whenNothingIsWrongThereAreNoChips() {
        assertEquals(emptyList(), build(StatusInputs()).chips)
    }

    @Test
    fun theMicrophoneChipSaysSoAndOpensNothing() {
        val c = build(StatusInputs(micLive = true)).chips.single()
        assertEquals(ChipId.MIC, c.id)
        assertEquals("Микрофон включён", c.text)
        assertEquals(ChipTone.WARN, c.tone)
        assertEquals(ChipTarget.NONE, c.target)
    }

    @Test
    fun haChipsCarryTheirTextAndTargetAndNeverShowWhileHealthy() {
        val relink = build(StatusInputs(haLink = HaLinkState.RELINK_NEEDED)).chips.single()
        assertEquals("Home Assistant: нужна повторная привязка", relink.text)
        assertEquals(ChipTarget.HA_STATUS, relink.target)

        val offline = build(StatusInputs(haLink = HaLinkState.UNREACHABLE, haOfflineSinceMs = now - 3 * HOUR - 5 * MIN)).chips.single()
        assertEquals("Home Assistant: нет связи · 3 ч", offline.text)
        assertEquals(ChipTarget.HA_STATUS, offline.target)

        assertEquals(emptyList(), build(StatusInputs(haLink = HaLinkState.LINKED)).chips)
        assertEquals(emptyList(), build(StatusInputs(haLink = HaLinkState.NOT_CONFIGURED)).chips)
        // Home Assistant sees the projector: said on its screen and in Settings, not on Home.
        assertEquals(emptyList(), build(StatusInputs(haLink = HaLinkState.NO_COMMANDS)).chips)
    }

    @Test
    fun anUncalibratedWallIsAChipThatOpensCalibration() {
        val c = build(StatusInputs(wallCalibrated = false)).chips.single()
        assertEquals("Стена не настроена", c.text)
        assertEquals(ChipTarget.CALIBRATION, c.target)
    }

    @Test
    fun theLogChipCountsEntriesAndIsAbsentAtZero() {
        val c = build(StatusInputs(logCount = 2)).chips.single()
        assertEquals("2 в журнале", c.text)
        assertEquals(ChipTone.NEUTRAL, c.tone)
        assertEquals(ChipTarget.LOG, c.target)
        assertEquals(emptyList(), build(StatusInputs(logCount = 0)).chips)
    }

    @Test
    fun theWarmChipNeedsAPowerSourceAndLastsFiveMinutesAfterScreenOn() {
        fun warm(sinceMs: Long?, power: Boolean = true) =
            build(StatusInputs(screenOnAtMs = sinceMs, powerSourceSeen = power)).chips.map { it.id }
        assertEquals(listOf(ChipId.WARM), warm(now - 4 * MIN))
        assertEquals(emptyList(), warm(now - 6 * MIN))
        assertEquals(emptyList(), warm(now - 4 * MIN, power = false))
        assertEquals(emptyList(), warm(null))
        assertEquals(ChipTone.OK, build(StatusInputs(screenOnAtMs = now - MIN, powerSourceSeen = true)).chips.single().tone)
    }

    @Test
    fun atMostThreeChipsAreShownInPriorityOrderAndTheRestAreCounted() {
        val all = StatusInputs(
            micLive = true,
            haLink = HaLinkState.RELINK_NEEDED,
            wallCalibrated = false,
            logCount = 2,
            screenOnAtMs = now - MIN,
            powerSourceSeen = true,
        )
        val row = build(all)
        assertEquals(listOf(ChipId.MIC, ChipId.HA_RELINK, ChipId.WALL), row.chips.map { it.id })
        assertEquals(2, row.overflow)
    }

    @Test
    fun theMicrophoneIsNeverDroppedByTheCap() {
        val row = build(StatusInputs(micLive = true, haLink = HaLinkState.UNREACHABLE, haOfflineSinceMs = now - HOUR, wallCalibrated = false, logCount = 9))
        assertEquals(ChipId.MIC, row.chips.first().id)
        assertEquals(3, row.chips.size)
    }
}
