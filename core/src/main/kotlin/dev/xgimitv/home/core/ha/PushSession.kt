package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.setup.Secret
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** What the adapter does next, in this order. */
sealed interface PushEffect {
    data class Send(val text: Secret) : PushEffect

    /** Who the token belongs to. */
    data class SignedIn(val name: String, val admin: Boolean) : PushEffect

    data object ChannelUp : PushEffect

    data class Received(val incoming: Incoming) : PushEffect

    /** States of the chosen tiles. */
    data class Tiles(val update: EntityUpdate) : PushEffect

    /** Refresh the access token before the next attempt. */
    data object TokenRejected : PushEffect

    /** Close the socket; [retryAfterMs] null: there is no next attempt. */
    data class Down(val reason: HaReason, val retryAfterMs: Long?) : PushEffect
}

/**
 * The command channel as a pure reducer (AC-11, D-14). It lives across connections and owns its timers: a `ping` a
 * minute, a new subscription five minutes after the channel opened, ten seconds to open. Times are `elapsedRealtime`.
 * HA thread only.
 */
class PushSession(private val webhookId: Secret) {
    private enum class Phase { IDLE, SIGNING_IN, SUBSCRIBING, UP }

    private var phase = Phase.IDLE
    private var lastId = 0
    private var subscribeId = 0
    private var userId = 0

    /** The tile entities, the subscription to them and whether its snapshot is still to come. */
    private var entities: List<String> = emptyList()
    private var statesId: Int? = null
    private var snapshotDue = false
    private var pingId = 0
    private var openByMs: Long? = null
    private var pingAtMs: Long? = null
    private var pongByMs: Long? = null
    private var renewAtMs: Long? = null

    /** Counts the failed attempts, for the delay before the next. */
    private var backoff = LinkState()

    /** One access token was refused and none has been taken since. */
    private var tokenRefused = false

    /** A new attempt, before the token and TCP. */
    fun connecting(nowMs: Long, entities: List<String> = emptyList()) {
        idle()
        this.entities = entities
        phase = Phase.SIGNING_IN
        lastId = 0
        openByMs = nowMs + OPEN_MS
    }

    fun received(text: String, access: Secret, nowMs: Long): List<PushEffect> = when (phase) {
        Phase.IDLE -> emptyList()
        Phase.SIGNING_IN -> signIn(SocketAuth.step(text, access), nowMs)
        Phase.SUBSCRIBING, Phase.UP -> HaProtocol.objectOf(text)?.let { handle(it, nowMs) }.orEmpty()
    }

    fun closed(reason: HaReason, nowMs: Long): List<PushEffect> =
        if (phase == Phase.IDLE) emptyList() else listOf(down(reason))

    fun tick(nowMs: Long): List<PushEffect> {
        if (phase == Phase.IDLE) return emptyList()
        if (due(openByMs, nowMs)) {
            return listOf(down(if (phase == Phase.SIGNING_IN) HaReason.NO_ANSWER else HaReason.CHANNEL_NOT_OPENED))
        }
        if (due(pongByMs, nowMs)) return listOf(down(HaReason.NO_ANSWER))
        val effects = ArrayList<PushEffect>(2)
        if (due(pingAtMs, nowMs)) {
            pingId = ++lastId
            pongByMs = nowMs + PONG_MS
            pingAtMs = nowMs + PING_EVERY_MS
            effects += send(pingId, "ping")
        }
        if (due(renewAtMs, nowMs)) {
            renewAtMs = nowMs + RENEW_EVERY_MS
            effects += subscribe()
        }
        return effects
    }

    /** When [tick] has something to do; null: not by time. */
    fun wakeAtMs(): Long? {
        var next: Long? = null
        for (at in arrayOf(openByMs, pingAtMs, pongByMs, renewAtMs)) {
            if (at != null && (next == null || at < next)) next = at
        }
        return next
    }

    /** We closed it: the screen is off or the link is gone. */
    fun stop() = idle()

    fun resetBackoff() {
        backoff = LinkState()
    }

    private fun signIn(step: AuthStep, nowMs: Long): List<PushEffect> = when (step) {
        is AuthStep.Send -> listOf(PushEffect.Send(step.text))
        AuthStep.Ok -> {
            tokenRefused = false
            phase = Phase.SUBSCRIBING
            pingAtMs = nowMs + PING_EVERY_MS
            val subscribe = subscribe()
            userId = ++lastId
            val user = send(userId, "auth/current_user")
            if (entities.isEmpty()) listOf(subscribe, user) else listOf(subscribe, user, subscribeStates())
        }
        is AuthStep.Invalid -> when {
            step.reason != HaReason.SIGN_IN_REJECTED || tokenRefused -> listOf(down(step.reason))
            else -> {
                // One stale token is not a lost link.
                tokenRefused = true
                listOf(PushEffect.TokenRejected, down(HaReason.CHANNEL_NOT_OPENED))
            }
        }
        AuthStep.Other -> emptyList()
    }

    private fun handle(json: JsonObject, nowMs: Long): List<PushEffect> {
        val id = HaProtocol.string(json, "id")?.toIntOrNull()
        return when (HaProtocol.string(json, "type")) {
            "result" -> result(id, json, nowMs)
            "event" -> (json["event"] as? JsonObject)?.let { if (id != null && id == statesId) states(it) else event(it) }.orEmpty()
            "pong" -> {
                if (id == pingId) pongByMs = null
                emptyList()
            }
            else -> emptyList()
        }
    }

    private fun result(id: Int?, json: JsonObject, nowMs: Long): List<PushEffect> {
        val success = HaProtocol.string(json, "success") == "true"
        return when (id) {
            subscribeId -> when {
                !success -> listOf(down(HaReason.CHANNEL_NOT_OPENED))
                phase == Phase.UP -> emptyList()
                else -> {
                    phase = Phase.UP
                    openByMs = null
                    renewAtMs = nowMs + RENEW_EVERY_MS
                    backoff = LinkState()
                    listOf(PushEffect.ChannelUp)
                }
            }
            userId -> {
                val user = json["result"] as? JsonObject
                val name = HaProtocol.string(user, "name")
                if (!success || name == null) {
                    emptyList()
                } else {
                    listOf(PushEffect.SignedIn(name, admin = HaProtocol.string(user, "is_admin") == "true"))
                }
            }
            else -> emptyList()
        }
    }

    /** Confirmed before anything is done with it, whatever it holds: an unconfirmed one costs the channel. */
    private fun event(event: JsonObject): List<PushEffect> {
        val received = PushEffect.Received(HaCommands.parse(event))
        val confirm = HaProtocol.string(event, "hass_confirm_id") ?: return listOf(received)
        val answer = send(++lastId, "mobile_app/push_notification_confirm") {
            put("webhook_id", webhookId.value)
            put("confirm_id", confirm)
        }
        return listOf(answer, received)
    }

    private fun subscribeStates(): PushEffect.Send {
        val id = ++lastId
        statesId = id
        snapshotDue = true
        return send(id, "subscribe_entities") {
            putJsonArray("entity_ids") { entities.forEach { add(it) } }
        }
    }

    private fun states(event: JsonObject): List<PushEffect> {
        val asked = entities.takeIf { snapshotDue }
        snapshotDue = false
        return listOf(PushEffect.Tiles(EntityUpdate.parse(event, asked)))
    }

    private fun subscribe(): PushEffect.Send {
        subscribeId = ++lastId
        return send(subscribeId, "mobile_app/push_notification_channel") {
            put("webhook_id", webhookId.value)
            put("support_confirm", true)
        }
    }

    private fun send(id: Int, type: String, content: JsonObjectBuilder.() -> Unit = {}) = PushEffect.Send(
        Secret(
            buildJsonObject {
                put("id", id)
                put("type", type)
                content()
            }.toString(),
        ),
    )

    private fun down(reason: HaReason): PushEffect.Down {
        idle()
        backoff = backoff.onFailure(reason)
        return PushEffect.Down(reason, backoff.retryDelayMs)
    }

    private fun idle() {
        phase = Phase.IDLE
        statesId = null
        openByMs = null
        pingAtMs = null
        pongByMs = null
        renewAtMs = null
    }

    private fun due(atMs: Long?, nowMs: Long) = atMs != null && nowMs >= atMs

    private companion object {
        const val OPEN_MS = 10_000L
        const val PING_EVERY_MS = 60_000L
        const val PONG_MS = 10_000L
        const val RENEW_EVERY_MS = 300_000L
    }
}
