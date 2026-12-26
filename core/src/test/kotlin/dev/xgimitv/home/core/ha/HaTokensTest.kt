package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.setup.Secret
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** home-assistant slice 3: one access token for the push channel and voice. */
class HaTokensTest {
    private val asked = AtomicInteger()
    private var now = 0L

    private fun fresh(): TokenAnswer = TokenAnswer.Tokens(Secret("access-${asked.incrementAndGet()}"), null, 1800)

    private fun tokens(refresh: () -> TokenAnswer = ::fresh) = HaTokens({ now }, refresh)

    private fun HaTokens.value() = assertIs<TokenAnswer.Tokens>(access()).access.value

    @Test
    fun anExpiredOrInvalidatedTokenIsRefreshed() {
        val tokens = tokens()
        assertEquals("access-1", tokens.value())
        now = 1_739_000
        assertEquals("access-1", tokens.value())
        // Under a minute left: a socket would be opened with a token about to die.
        now = 1_741_000
        assertEquals("access-2", tokens.value())
        tokens.invalidate()
        assertEquals("access-3", tokens.value())
    }

    @Test
    fun aFailedRefreshIsNotKept() {
        var down = true
        val tokens = tokens { if (down) TokenAnswer.Failed(HaReason.NO_ANSWER) else fresh() }
        assertEquals(HaReason.NO_ANSWER, assertIs<TokenAnswer.Failed>(tokens.access()).reason)
        down = false
        assertEquals("access-1", tokens.value())
    }

    @Test
    fun twoAskersShareOneRefresh() {
        val inside = CountDownLatch(1)
        val release = CountDownLatch(1)
        val tokens = tokens {
            inside.countDown()
            release.await(5, TimeUnit.SECONDS)
            fresh()
        }
        val seen = arrayOfNulls<String>(2)
        val first = thread { seen[0] = tokens.value() }
        inside.await(5, TimeUnit.SECONDS)
        val second = thread { seen[1] = tokens.value() }
        // Long enough for the second to reach the refresh if nothing holds it.
        second.join(200)
        release.countDown()
        first.join(5_000)
        second.join(5_000)
        assertEquals(1, asked.get())
        assertEquals(listOf("access-1", "access-1"), seen.toList())
    }
}
