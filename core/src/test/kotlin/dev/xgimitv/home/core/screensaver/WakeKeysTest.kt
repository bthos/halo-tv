package dev.xgimitv.home.core.screensaver

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** AC-5 and AC-24b: what a remote key does while the screensaver is up. */
class WakeKeysTest {
    private val ok = 23
    private val back = 4
    private val left = 21

    /** Down, one repeat, up: the outcomes the host would see. */
    private fun WakeKeys.press(code: Int, key: SaverKey, prompt: PromptVariant? = null) = listOf(
        onKey(code, key, down = true, prompt = prompt),
        onKey(code, key, down = true, prompt = prompt),
        onKey(code, key, down = false, prompt = prompt),
    )

    @Test
    fun theFirstKeyOnlyWakesAndOnlyWhenItIsReleased() {
        for (key in SaverKey.entries) {
            assertEquals(listOf(null, null, KeyOutcome.WAKE), WakeKeys().press(ok, key), "$key")
        }
    }

    @Test
    fun keysAfterTheWakingKeyDoNothing() {
        val keys = WakeKeys()
        keys.onKey(left, SaverKey.OTHER, down = true, prompt = null)
        assertNull(keys.onKey(ok, SaverKey.OK, down = true, prompt = null))
        assertNull(keys.onKey(ok, SaverKey.OK, down = false, prompt = null))
        assertEquals(KeyOutcome.WAKE, keys.onKey(left, SaverKey.OTHER, down = false, prompt = null))
        assertEquals(listOf(null, null, null), keys.press(ok, SaverKey.OK))
    }

    @Test
    fun theReleaseOfAKeyPressedBeforeTheDreamIsIgnored() {
        // «Показать сейчас» is started by OK, whose release arrives in the preview.
        val keys = WakeKeys()
        assertNull(keys.onKey(ok, SaverKey.OK, down = false, prompt = null))
        assertEquals(listOf(null, null, KeyOutcome.WAKE), keys.press(ok, SaverKey.OK))
    }

    @Test
    fun whileTheOfferIsUpOkTurnsTheScreenOffAndBackKeepsTheDream() {
        assertEquals(KeyOutcome.SCREEN_OFF, WakeKeys().press(ok, SaverKey.OK, PromptVariant.DIRECT).last())
        assertEquals(KeyOutcome.OPEN_POWER_MENU, WakeKeys().press(ok, SaverKey.OK, PromptVariant.POWER_MENU).last())
        assertEquals(KeyOutcome.WAKE, WakeKeys().press(left, SaverKey.OTHER, PromptVariant.DIRECT).last())

        val keys = WakeKeys()
        assertEquals(KeyOutcome.DISMISS_PROMPT, keys.press(back, SaverKey.BACK, PromptVariant.POWER_MENU).last())
        assertEquals(KeyOutcome.WAKE, keys.press(ok, SaverKey.OK).last())
    }

    @Test
    fun anyKeyKeepsTheScreenWhenItWasAboutToSwitchOffByItself() {
        for (key in SaverKey.entries) {
            assertEquals(KeyOutcome.WAKE, WakeKeys().press(ok, key, PromptVariant.AUTO).last(), "$key")
        }
    }

    @Test
    fun aPromptThatExpiresMidPressStillDecidesByThePress() {
        val keys = WakeKeys()
        keys.onKey(ok, SaverKey.OK, down = true, prompt = PromptVariant.DIRECT)
        assertEquals(KeyOutcome.SCREEN_OFF, keys.onKey(ok, SaverKey.OK, down = false, prompt = null))
    }
}
