package dev.xgimitv.home.core.ha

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

/** The sequences of calls. Blocking; every step's failure is a value. */
object HaFlows {
    private const val TOKEN = "/auth/token"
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
     */
    fun unlink(http: HaHttp, link: HaLink, device: DeviceFacts, erase: () -> Unit): UnlinkResult {
        val bases = HaAddress.socketBases(link.base, link.remoteUi)
        try {
            val closed = retireWebhook(http, link, bases, device)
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
        val before = HaProtocol.answer(webhook(http, link).second)
        // Already dead: registering would only bring back the device the owner deleted.
        if (before == HaAnswer.GONE) return true
        if (register(http, base, access, device, pushChannel = false) !is Registration.Registered) return false
        return when (HaProtocol.answer(webhook(http, link).second)) {
            HaAnswer.GONE -> true
            // An id that was already empty before the rotation proves nothing.
            HaAnswer.EMPTY -> before == HaAnswer.OK
            else -> false
        }
    }

    /** Both directions of the sending side: the token still works, and the webhook answers (AC-9, AC-14). */
    fun check(http: HaHttp, link: HaLink, state: LinkState, nowMs: Long): CheckOutcome {
        val (base, token) = refresh(http, HaAddress.socketBases(link.base, link.remoteUi), link)
        val tokenFailure = (token as? TokenAnswer.Failed)?.reason
        val (url, response) = webhook(http, link)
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
        val sent = if (answer != HaAnswer.OK) {
            null
        } else if (url == link.cloudhook?.value || link.remoteUi != null && url.startsWith(link.remoteUi)) {
            HaRoute.NABU_CASA
        } else {
            HaRoute.OWN_ADDRESS
        }
        val error = when {
            next.relinkNeeded -> next.reason
            answer != HaAnswer.OK -> next.reason ?: HaReason.NO_ANSWER
            else -> tokenFailure
        }
        return CheckOutcome(next, sent, url.startsWith("http://"), error)
    }

    private fun token(http: HaHttp, base: String, body: String): TokenAnswer =
        HaAuth.tokenAnswer(http.call(HaRequest("POST", base + TOKEN, body, FORM)))

    /** A new access token over the first of [bases] that answers. */
    private fun refresh(http: HaHttp, bases: List<String>, link: HaLink): Pair<String, TokenAnswer> {
        val body = HaAuth.refreshBody(link.refreshToken, link.clientId)
        val (url, response) = firstAnswering(bases.map { it + TOKEN }) { http.call(HaRequest("POST", it, body, FORM)) }
        return url.removeSuffix(TOKEN) to HaAuth.tokenAnswer(response)
    }

    private fun webhook(http: HaHttp, link: HaLink): Pair<String, HaResponse> {
        val routes = HaAddress.webhookRoutes(link.base, link.webhookId.value, link.cloudhook?.value, link.remoteUi)
        return firstAnswering(routes) { http.call(HaRequest("POST", it, HaProtocol.GET_CONFIG)) }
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
