package dev.xgimitv.home.core.ha

/**
 * The access token, shared by the push channel and voice: kept until a minute before it dies, refreshed once however
 * many ask. A failure is not kept. [refresh] blocks.
 */
class HaTokens(private val nowMs: () -> Long, private val refresh: () -> TokenAnswer) {
    private var held: TokenAnswer.Tokens? = null
    private var expiresAtMs = 0L

    @Synchronized
    fun access(): TokenAnswer {
        held?.let { if (expiresAtMs - nowMs() >= SPARE_MS) return it }
        val asked = nowMs()
        val answer = refresh()
        held = answer as? TokenAnswer.Tokens
        held?.let { expiresAtMs = asked + it.expiresInSec * 1000L }
        return answer
    }

    /** HA refused the token. */
    @Synchronized
    fun invalidate() {
        held = null
    }

    private companion object {
        const val SPARE_MS = 60_000L
    }
}
