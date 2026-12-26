package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.message.Message
import dev.xgimitv.home.core.setup.Secret
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** home-assistant slice 3 (AC-11, AC-14, D-14): the command channel as a pure reducer. */
class PushSessionTest {
    private val session = PushSession(Secret(OLD_HOOK))

    private fun receive(text: String, atMs: Long = 0) = session.received(text, Secret(ACCESS), atMs)

    private fun List<PushEffect>.sent(): List<JsonObject> =
        filterIsInstance<PushEffect.Send>().map { Json.parseToJsonElement(it.text.value).jsonObject }

    private fun JsonObject.string(name: String) = getValue(name).jsonPrimitive.content

    private fun List<PushEffect>.only(type: String) = sent().single { it.string("type") == type }

    private fun List<PushEffect>.down() = filterIsInstance<PushEffect.Down>().single()

    private fun result(id: String, success: Boolean = true, result: String = "null") =
        """{"id":$id,"type":"result","success":$success,"result":$result}"""

    private fun pong(id: String) = """{"id":$id,"type":"pong"}"""

    /** Signed in; returns what was sent on auth_ok. */
    private fun signIn(atMs: Long = 0): List<PushEffect> {
        session.connecting(atMs)
        receive("""{"type":"auth_required"}""", atMs)
        return receive("""{"type":"auth_ok"}""", atMs)
    }

    /** The channel is open; returns the subscription's id. */
    private fun open(atMs: Long = 0): String {
        val id = signIn(atMs).only("mobile_app/push_notification_channel").string("id")
        assertTrue(PushEffect.ChannelUp in receive(result(id), atMs))
        return id
    }

    private fun event(subscription: String, confirm: String = "c1", message: String = "Стирка закончилась") =
        """{"id":$subscription,"type":"event","event":{"message":"$message","data":{},"hass_confirm_id":"$confirm"}}"""

    @Test
    fun authThenChannelThenSubscribe() {
        session.connecting(0)
        val auth = receive("""{"type":"auth_required"}""")
        assertEquals("auth", auth.only("auth").string("type"))
        assertEquals(1, auth.size, "nothing else before HA accepts the token")
        val ready = receive("""{"type":"auth_ok"}""")
        val subscribe = ready.only("mobile_app/push_notification_channel")
        assertEquals(OLD_HOOK, subscribe.string("webhook_id"))
        assertEquals("true", subscribe.string("support_confirm"))
        val user = ready.only("auth/current_user")
        val ids = ready.sent().map { it.string("id").toInt() }
        assertEquals(ids.sorted().distinct(), ids, "HA wants growing ids")
        assertFalse(PushEffect.ChannelUp in ready, "not before HA says so")
        assertEquals(listOf<PushEffect>(PushEffect.ChannelUp), receive(result(subscribe.string("id"))))
        assertEquals(
            listOf<PushEffect>(PushEffect.SignedIn("admin", admin = true)),
            receive(result(user.string("id"), result = """{"name":"admin","is_admin":true}""")),
        )
    }

    @Test
    fun aRefusedSubscriptionIsSaidAndTriedAgain() {
        val id = signIn().only("mobile_app/push_notification_channel").string("id")
        val down = receive(result(id, success = false)).down()
        assertEquals(HaReason.CHANNEL_NOT_OPENED, down.reason)
        assertEquals(1_000L, down.retryAfterMs)
    }

    @Test
    fun aMessageIsConfirmedBeforeItIsHandled() {
        val subscription = open()
        val effects = receive(event(subscription))
        val confirm = assertIs<PushEffect.Send>(effects.first())
        val body = Json.parseToJsonElement(confirm.text.value).jsonObject
        assertEquals("mobile_app/push_notification_confirm", body.string("type"))
        assertEquals("c1", body.string("confirm_id"))
        assertEquals(OLD_HOOK, body.string("webhook_id"))
        assertEquals(
            Incoming.Text(Message("Home Assistant", "Стирка закончилась")),
            assertIs<PushEffect.Received>(effects[1]).incoming,
        )
        assertEquals(2, effects.size)
        assertFalse(OLD_HOOK in effects.toString(), "the webhook id does not print (AC-8)")
    }

    @Test
    fun theChannelIsSubscribedAgainOnReconnectAndHeartbeat() {
        var subscription = open()
        var again: JsonObject? = null
        var at = 0L
        // Five quiet minutes, answering every ping.
        while (again == null && at <= 300_000) {
            at = assertNotNull(session.wakeAtMs())
            val effects = session.tick(at)
            for (message in effects.sent()) {
                when (message.string("type")) {
                    "ping" -> receive(pong(message.string("id")), at)
                    "mobile_app/push_notification_channel" -> again = message
                }
            }
            assertTrue(effects.none { it is PushEffect.Down })
        }
        assertEquals(300_000L, at, "a channel HA dropped silently is back within 5 minutes")
        val renewed = assertNotNull(again).string("id")
        assertTrue(renewed.toInt() > subscription.toInt())
        receive(result(renewed), at)
        assertIs<PushEffect.Received>(receive(event(renewed, "c2"), at).last())
        session.closed(HaReason.NO_ANSWER, at)
        subscription = open(at + 1_000)
        assertNotNull(subscription)
    }

    @Test
    fun aMissingPongReconnects() {
        open()
        assertEquals(60_000L, session.wakeAtMs())
        assertEquals("ping", session.tick(60_000).only("ping").string("type"))
        assertEquals(70_000L, session.wakeAtMs())
        assertTrue(session.tick(69_999).isEmpty())
        val down = session.tick(70_000).down()
        assertEquals(HaReason.NO_ANSWER, down.reason)
        assertNotNull(down.retryAfterMs)
        assertNull(session.wakeAtMs())
    }

    @Test
    fun anOpeningThatStaysSilentIsGivenUp() {
        session.connecting(0)
        assertEquals(10_000L, session.wakeAtMs())
        assertEquals(HaReason.NO_ANSWER, session.tick(10_000).down().reason)
        // Signed in, but the channel never opens.
        signIn(20_000)
        assertEquals(HaReason.CHANNEL_NOT_OPENED, session.tick(30_000).down().reason)
    }

    @Test
    fun retriesGrowAndStartOverAfterSuccessOrAReset() {
        fun fail(): Long? {
            session.connecting(0)
            return session.closed(HaReason.NO_ANSWER, 0).down().retryAfterMs
        }
        assertEquals(listOf<Long?>(1_000, 2_000, 4_000), List(3) { fail() })
        session.resetBackoff()
        assertEquals(1_000L, fail())
        open()
        assertEquals(1_000L, session.closed(HaReason.NO_ANSWER, 0).down().retryAfterMs)
    }

    @Test
    fun aClosedSocketIsReportedOnce() {
        open()
        assertEquals(HaReason.NO_ANSWER, session.closed(HaReason.NO_ANSWER, 0).down().reason)
        assertTrue(session.closed(HaReason.NO_ANSWER, 0).isEmpty())
        // We closed it ourselves: the screen went off (D-12).
        open()
        session.stop()
        assertNull(session.wakeAtMs())
        assertTrue(session.closed(HaReason.NO_ANSWER, 0).isEmpty())
        assertTrue(session.tick(1_000_000).isEmpty())
    }

    @Test
    fun authInvalidStopsAfterOneRefresh() {
        val refusal = """{"type":"auth_invalid","message":"Invalid access token or password"}"""
        session.connecting(0)
        receive("""{"type":"auth_required"}""")
        val first = receive(refusal)
        assertEquals(PushEffect.TokenRejected, first.first())
        assertTrue(first.down().reason != HaReason.SIGN_IN_REJECTED, "one stale token is not a lost link")
        assertNotNull(first.down().retryAfterMs)
        session.connecting(1_000)
        receive("""{"type":"auth_required"}""", 1_000)
        val second = receive(refusal, 1_000).down()
        assertEquals(HaReason.SIGN_IN_REJECTED, second.reason)
        assertNull(second.retryAfterMs)
    }

    @Test
    fun aRevokedRefreshTokenIsNotRetried() {
        session.connecting(0)
        val down = session.closed(HaReason.SIGN_IN_REJECTED, 0).down()
        assertNull(down.retryAfterMs)
    }

    private fun refuseToken(atMs: Long, message: String = "Invalid access token or password"): List<PushEffect> {
        session.connecting(atMs)
        receive("""{"type":"auth_required"}""", atMs)
        return receive("""{"type":"auth_invalid","message":"$message"}""", atMs)
    }

    @Test
    fun anAcceptedTokenForgetsAnEarlierRefusal() {
        refuseToken(0)
        open(1_000)
        session.closed(HaReason.NO_ANSWER, 2_000)
        // Much later the token is stale again: refreshed once more, not a lost link.
        val later = refuseToken(3_600_000)
        assertEquals(PushEffect.TokenRejected, later.first())
        assertNotNull(later.down().retryAfterMs)
    }

    @Test
    fun anIgnoredEventIsStillConfirmed() {
        val subscription = open()
        for ((n, message) in listOf("command_reboot", "").withIndex()) {
            val effects = receive(event(subscription, "c$n", message))
            assertEquals("c$n", effects.only("mobile_app/push_notification_confirm").string("confirm_id"))
            assertEquals(PushEffect.Received(Incoming.Ignored), effects.last())
        }
    }

    @Test
    fun aNewAttemptForgetsAnOldPongDeadline() {
        open()
        session.tick(60_000)
        open(60_001)
        assertTrue(session.tick(70_000).none { it is PushEffect.Down })
    }

    @Test
    fun aRemoteSignInRefusalIsTriedAgain() {
        for (attempt in 0L..1L) {
            val down = refuseToken(attempt * 1_000, "User cannot authenticate remotely").down()
            assertEquals(HaReason.REMOTE_SIGN_IN_REFUSED, down.reason)
            assertNotNull(down.retryAfterMs)
        }
    }

    @Test
    fun tileStatesShareTheSocketAndAreNotConfirmed() {
        session.connecting(0, listOf("sensor.a"))
        receive("""{"type":"auth_required"}""")
        val ready = receive("""{"type":"auth_ok"}""")
        val states = ready.only("subscribe_entities").string("id")
        val channel = ready.only("mobile_app/push_notification_channel").string("id")
        val ids = ready.sent().map { it.string("id").toInt() }
        assertEquals(ids.sorted().distinct(), ids, "HA wants growing ids")
        assertTrue(receive(result(states)).isEmpty(), "the channel is opened by its own answer only")
        assertTrue(PushEffect.ChannelUp in receive(result(channel)))
        val update = receive("""{"id":$states,"type":"event","event":{"a":{}}}""")
        assertIs<PushEffect.Tiles>(update.single())
        assertIs<PushEffect.Received>(receive(event(channel)).last(), "messages still arrive")
    }

    @Test
    fun noTilesNoStateSubscription() {
        assertTrue(signIn().sent().none { it.string("type") == "subscribe_entities" })
    }
}
