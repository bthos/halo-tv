package dev.xgimitv.home.core.screensaver

/** The keys that can mean something other than "wake". */
enum class SaverKey { OK, BACK, OTHER }

enum class KeyOutcome { WAKE, SCREEN_OFF, OPEN_POWER_MENU, DISMISS_PROMPT }

/**
 * One run's keys. The first key pressed decides, and it acts on its release, so no part of the press reaches the
 * screen underneath. After «dismiss the offer» the run goes on and the next key counts again.
 */
class WakeKeys {
    private var code: Int? = null
    private var decided = KeyOutcome.WAKE
    private var over = false

    /** [prompt] is the offer on the wall at this moment, null when there is none. Null: nothing to do. */
    fun onKey(code: Int, key: SaverKey, down: Boolean, prompt: PromptVariant?): KeyOutcome? {
        if (over) return null
        if (down) {
            if (this.code == null) {
                this.code = code
                decided = outcome(key, prompt)
            }
            return null
        }
        // The release of a key pressed before the run began is not a press.
        if (code != this.code) return null
        if (decided == KeyOutcome.DISMISS_PROMPT) this.code = null else over = true
        return decided
    }

    private fun outcome(key: SaverKey, prompt: PromptVariant?): KeyOutcome = when {
        prompt == null || prompt == PromptVariant.AUTO || key == SaverKey.OTHER -> KeyOutcome.WAKE
        key == SaverKey.BACK -> KeyOutcome.DISMISS_PROMPT
        prompt == PromptVariant.DIRECT -> KeyOutcome.SCREEN_OFF
        else -> KeyOutcome.OPEN_POWER_MENU
    }
}
