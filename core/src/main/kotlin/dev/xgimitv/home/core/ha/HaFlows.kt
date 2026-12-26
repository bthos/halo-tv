package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.home.PendingRequest
import dev.xgimitv.home.core.setup.Secret

sealed interface LinkResult {
    data class Linked(val link: HaLink) : LinkResult

    data class Failed(val reason: HaReason) : LinkResult
}

enum class UnlinkResult {
    /** The old webhook id was seen dead and the token revoked. */
    KEY_CLOSED,

    /** The old webhook id is dead, but HA did not take the revocation: the token is still in the user's profile. */
    KEY_CLOSED_TOKEN_KEPT,

    /** Nothing proves the webhook id is dead: only deleting the device in HA does. */
    KEY_STILL_WORKS,
}

/** What one check of the sending side found. [sent] is the route that answered, [cleartext] whether it is `http://`. */
data class CheckOutcome(val state: LinkState, val sent: HaRoute?, val cleartext: Boolean, val error: HaReason?)

/** How a press on a tile went; [failure] is what the failure card says. */
enum class HaCall(val failure: String?) {
    OK(null),
    REFUSED("Home Assistant отклонил запрос"),
    NO_ANSWER(PendingRequest.FAILURE_MESSAGE),
    NOT_SENT("Запрос не отправлен"),
}

/** The sequences of calls. Blocking; every step's failure is a value. */
object HaFlows {
    private const val TOKEN = "/auth/token"
    private val GATEWAY_FAILURES = 502..504
    private const val REGISTRATIONS = "/api/mobile_app/registrations"

    /** Whether something that looks like Home Assistant answers at [base]; asked before the phone is sent there. */
    fun reach(http: HaHttp, base: String): Boolean {
        val response = http.call(HaRequest("GET", "$base/auth/providers"))
        return response.status == 200 && "\"type\"" in response.body
    }

    /** Code to tokens to registration. Nothing to store unless both worked. */
    fun link(http: HaHttp, base: String, clientId: String, code: Secret, device: DeviceFacts): LinkResult {
        val tokens = when (val answer = token(http, base, HaAuth.exchangeBody(code, clientId))) {
            is TokenAnswer.Failed -> return LinkResult.Failed(answer.reason)
            is TokenAnswer.Tokens -> answer
        }
        val refresh = tokens.refresh ?: return LinkResult.Failed(HaReason.SIGN_IN_REJECTED)
        return when (val registered = register(http, base, tokens.access, device, pushChannel = true)) {
            is Registration.Failed -> {
                // No token of a link that does not exist is left in the user's profile.
                revoke(http, listOf(base), refresh)
                LinkResult.Failed(registered.reason)
            }
            is Registration.Registered -> LinkResult.Linked(
                HaLink(base, clientId, refresh, registered.webhookId, registered.cloudhook, registered.remoteUi),
            )
        }
    }

    /**
     * Makes the old webhook id dead by registering again, looks that it is, revokes the token and calls [erase], which
     * happens whatever HA answers. The new id is never stored or used.
     *
     * [deviceDeleted]: the link is already marked as deleted in HA, so the old id has been seen dead. Registering again
     * would bring the device back (HA answers a deleted id with an empty 200, not 410): the token is only revoked.
     */
    fun unlink(
        http: HaHttp,
        link: HaLink,
        device: DeviceFacts,
        deviceDeleted: Boolean = false,
        erase: () -> Unit,
    ): UnlinkResult {
        val bases = HaAddress.socketBases(link.base, link.remoteUi)
        try {
            val closed = deviceDeleted || retireWebhook(http, link, bases, device)
            val revoked = revoke(http, bases, link.refreshToken)
            return when {
                !closed -> UnlinkResult.KEY_STILL_WORKS
                revoked -> UnlinkResult.KEY_CLOSED
                else -> UnlinkResult.KEY_CLOSED_TOKEN_KEPT
            }
        } finally {
            erase()
        }
    }

    /** True only when the old id was seen dead. */
    private fun retireWebhook(http: HaHttp, link: HaLink, bases: List<String>, device: DeviceFacts): Boolean {
        val (base, answer) = refresh(http, bases, link)
        val access = (answer as? TokenAnswer.Tokens)?.access ?: return false
        val before = HaProtocol.answer(webhook(http, link, HaProtocol.GET_CONFIG).second)
        // Already dead: registering would only bring back the device the owner deleted.
        if (before == HaAnswer.GONE) return true
        if (register(http, base, access, device, pushChannel = false) !is Registration.Registered) return false
        return when (HaProtocol.answer(webhook(http, link, HaProtocol.GET_CONFIG).second)) {
            HaAnswer.GONE -> true
            // An id that was already empty before the rotation proves nothing.
            HaAnswer.EMPTY -> before == HaAnswer.OK
            else -> false
        }
    }

    /** A new access token for the socket, over the first address that answers. */
    fun access(http: HaHttp, link: HaLink): TokenAnswer =
        refresh(http, HaAddress.socketBases(link.base, link.remoteUi), link).second

    /** Both directions of the sending side: the token still works, and the webhook answers (AC-9, AC-14). */
    fun check(http: HaHttp, link: HaLink, state: LinkState, nowMs: Long): CheckOutcome {
        val (base, token) = refresh(http, HaAddress.socketBases(link.base, link.remoteUi), link)
        val tokenFailure = (token as? TokenAnswer.Failed)?.reason
        val (url, response) = webhook(http, link, HaProtocol.GET_CONFIG)
        val answer = HaProtocol.answer(response)
        val next = when {
            tokenFailure == HaReason.SIGN_IN_REJECTED -> state.onFailure(tokenFailure)
            response.failure != null -> state.onFailure(response.failure)
            response.status == 404 -> state.onFailure(HaReason.MOBILE_APP_OFF)
            else -> {
                val running = answer == HaAnswer.EMPTY && token is TokenAnswer.Tokens &&
                    HaProtocol.running(http.call(HaRequest("GET", "$base/api/config", bearer = token.access)))
                state.onWebhook(answer, nowMs, running)
            }
        }
        val sent = if (answer == HaAnswer.OK) route(url, link) else null
        val error = when {
            next.relinkNeeded -> next.reason
            answer != HaAnswer.OK -> next.reason ?: HaReason.NO_ANSWER
            else -> tokenFailure
        }
        return CheckOutcome(next, sent, url.startsWith("http://"), error)
    }

    /**
     * The sensors, then one event at a time; the first answer that is not good ends it, so HA being away costs one
     * call (AC-2). Sensors HA does not know are registered and sent once more.
     */
    fun report(http: HaHttp, link: HaLink, report: Report): Delivery {
        var route: HaRoute? = null
        var cleartext = false

        /** The body of a good answer, or null. */
        fun send(body: String): String? {
            val (url, response) = webhook(http, link, body)
            if (HaProtocol.answer(response) != HaAnswer.OK) return null
            route = route(url, link)
            cleartext = url.startsWith("http://")
            return response.body
        }

        var sensors = false
        var events = 0
        fun delivery() = if (sensors || events > 0) {
            Delivery(sensors, events, route, cleartext)
        } else {
            Delivery(false, 0, null, false)
        }

        report.sensors?.let { snapshot ->
            val update = HaProtocol.updateSensors(snapshot)
            var answer = send(update) ?: return delivery()
            val missing = HaProtocol.notRegistered(answer)
            if (missing.isNotEmpty()) {
                for (id in missing) send(HaProtocol.registerSensor(id, snapshot)) ?: return delivery()
                answer = send(update) ?: return delivery()
            }
            sensors = HaProtocol.allTaken(answer)
        }
        for (event in report.events) {
            send(HaProtocol.fireEvent(event)) ?: break
            events++
        }
        return delivery()
    }

    /**
     * Does what OK on the tile of [entityId] does (AC-6) and says how it went. [action] is what the person
     * confirmed; null is the kind's one service. A kind without that action sends nothing, and a cover or a lock sends
     * nothing without one. The next route is tried only when this one cannot have got the request: after no answer it may have, and
     * a second toggle would undo the first. Which entity may be pressed is `TileBoard.press`'s to say.
     */
    fun call(http: HaHttp, link: HaLink, entityId: String, action: String? = null): HaCall {
        val kind = HaKind.of(entityId) ?: return HaCall.NOT_SENT
        val service = (if (action == null) kind.service else action.takeIf(kind::calls)) ?: return HaCall.NOT_SENT
        val body = HaProtocol.callService(kind.domain, service, entityId)
        for (url in HaAddress.webhookRoutes(link.base, link.webhookId.value, link.cloudhook?.value, link.remoteUi)) {
            val response = http.call(HaRequest("POST", url, body))
            if (response.failure == HaReason.NAME_NOT_FOUND || response.failure == HaReason.CERTIFICATE) continue
            return when {
                // A proxy in front of HA says that HA did not answer it.
                response.failure != null || response.status in GATEWAY_FAILURES -> HaCall.NO_ANSWER
                // An empty 200 is also how HA's webhook reports an action that raised: a lock that needs a code.
                HaProtocol.answer(response) == HaAnswer.OK -> HaCall.OK
                else -> HaCall.REFUSED
            }
        }
        return HaCall.NO_ANSWER
    }

    /** What the picker can offer; null when the list did not arrive. */
    fun entities(http: HaHttp, link: HaLink): List<HaEntity>? {
        val (_, response) = webhook(http, link, HaProtocol.listEntities())
        return if (HaProtocol.answer(response) == HaAnswer.OK) HaProtocol.entities(response.body) else null
    }

    private fun route(url: String, link: HaLink): HaRoute =
        if (url == link.cloudhook?.value || link.remoteUi != null && url.startsWith(link.remoteUi)) {
            HaRoute.NABU_CASA
        } else {
            HaRoute.OWN_ADDRESS
        }

    private fun token(http: HaHttp, base: String, body: String): TokenAnswer =
        HaAuth.tokenAnswer(http.call(HaRequest("POST", base + TOKEN, body, FORM)))

    /** A new access token over the first of [bases] that answers. */
    private fun refresh(http: HaHttp, bases: List<String>, link: HaLink): Pair<String, TokenAnswer> {
        val body = HaAuth.refreshBody(link.refreshToken, link.clientId)
        val (url, response) = firstAnswering(bases.map { it + TOKEN }) { http.call(HaRequest("POST", it, body, FORM)) }
        return url.removeSuffix(TOKEN) to HaAuth.tokenAnswer(response)
    }

    private fun webhook(http: HaHttp, link: HaLink, body: String): Pair<String, HaResponse> {
        val routes = HaAddress.webhookRoutes(link.base, link.webhookId.value, link.cloudhook?.value, link.remoteUi)
        return firstAnswering(routes) { http.call(HaRequest("POST", it, body)) }
    }

    private fun register(http: HaHttp, base: String, access: Secret, device: DeviceFacts, pushChannel: Boolean): Registration {
        val body = HaProtocol.registrationBody(device, pushChannel)
        return HaProtocol.registration(http.call(HaRequest("POST", base + REGISTRATIONS, body, bearer = access)))
    }

    /** True when HA took the revocation. */
    fun revoke(http: HaHttp, bases: List<String>, refresh: Secret): Boolean {
        val body = HaAuth.revokeBody(refresh)
        val (_, response) = firstAnswering(bases.map { "$it/auth/revoke" }) { http.call(HaRequest("POST", it, body, FORM)) }
        return response.status == 200
    }

    /** The answer of the first address that has one; otherwise the last failure. */
    private fun firstAnswering(urls: List<String>, call: (String) -> HaResponse): Pair<String, HaResponse> {
        for (i in 0 until urls.lastIndex) {
            val response = call(urls[i])
            if (response.failure == null) return urls[i] to response
        }
        return urls.last() to call(urls.last())
    }

    private const val FORM = "application/x-www-form-urlencoded"
}
