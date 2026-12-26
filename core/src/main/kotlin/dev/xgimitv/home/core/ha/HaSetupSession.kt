package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.setup.PageRequest
import dev.xgimitv.home.core.setup.PageResponse
import dev.xgimitv.home.core.setup.PageSession
import dev.xgimitv.home.core.setup.PhonePage
import dev.xgimitv.home.core.setup.Secret
import dev.xgimitv.home.core.setup.SetupAction
import dev.xgimitv.home.core.setup.UrlText

enum class HaSetupPhase { WAITING, CHECKING, SIGNING_IN, LINKING, LINKED, CLOSED }

/**
 * One phone visit: the address, HA's sign-in, the result (AC-1). [handle] returns [SetupAction.Check] twice: with the
 * address, answered by [reached], and with the authorization code, answered by [linked]. [origin] is this TV's page,
 * which is also the OAuth client id. The server's threads and the UI share this.
 */
class HaSetupSession(
    val origin: String,
    found: String?,
    private val newCode: () -> String,
    private val newState: () -> String,
) : PageSession {
    /** A Home Assistant seen on the network, offered on the form; it may be found while the screen is already up. */
    @Volatile
    var found: String? = found

    var code: String = newCode()
        @Synchronized get
        private set

    var phase: HaSetupPhase = HaSetupPhase.WAITING
        @Synchronized get
        private set

    /** The accepted address. */
    var base: String? = null
        @Synchronized get
        private set

    /** True once any request has arrived: the phone reaches the TV. */
    var contacted: Boolean = false
        @Synchronized get
        private set

    private var state = ""

    /** The path HA's answer comes back to; fixed when the phone is sent there. */
    private var callback = ""

    @Synchronized
    override fun handle(request: PageRequest): SetupAction {
        contacted = true
        if (phase == HaSetupPhase.WAITING && request.path == "/$code") return address(request)
        if (phase == HaSetupPhase.SIGNING_IN && request.method == "GET" && request.path.substringBefore('?') == callback) {
            return signedIn(request.path)
        }
        return SetupAction.Reply(PhonePage.expired())
    }

    private fun address(request: PageRequest): SetupAction {
        val typed = if (request.method != "POST") {
            ""
        } else {
            request.body.split('&').firstOrNull { it.startsWith("v=") }
                ?.let { UrlText.decodeForm(it.substring(2)).trim() }
                .orEmpty()
        }
        if (typed.isEmpty()) return SetupAction.Reply(form())
        return when (val parsed = HaAddress.parse(typed)) {
            is AddressResult.Refused -> SetupAction.Reply(
                form(typed, if (parsed.reason == AddressRefusal.HTTPS_REQUIRED) HaPages.HTTPS_REQUIRED else HaPages.UNREACHABLE),
            )
            is AddressResult.Accepted -> {
                base = parsed.base
                phase = HaSetupPhase.CHECKING
                SetupAction.Check(Secret(parsed.base))
            }
        }
    }

    private fun signedIn(path: String): SetupAction = when (val answer = HaAuth.callback(path, state)) {
        is AuthCallback.Code -> {
            phase = HaSetupPhase.LINKING
            SetupAction.Check(answer.code)
        }
        AuthCallback.Cancelled -> SetupAction.Reply(failed("Вход отменён"))
        // The real answer can still arrive.
        AuthCallback.Refused -> SetupAction.Reply(PhonePage.expired())
    }

    /** Whether the address answered. */
    @Synchronized
    fun reached(ok: Boolean): PageResponse {
        if (phase != HaSetupPhase.CHECKING) return PhonePage.expired()
        val address = base!!
        if (!ok) {
            phase = HaSetupPhase.WAITING
            code = newCode()
            return form(address, HaPages.UNREACHABLE)
        }
        phase = HaSetupPhase.SIGNING_IN
        state = newState()
        callback = "/$code/cb"
        val url = HaAuth.authorizeUrl(address, origin, origin + callback, state)
        // Over http the warning is read first, then the owner goes on.
        return if (address.startsWith("http://")) HaPages.cleartext(url) else PageResponse(302, "", location = url)
    }

    /** The result of the exchange and registration; null is success. */
    @Synchronized
    fun linked(failure: HaReason?): PageResponse {
        if (phase != HaSetupPhase.LINKING) return PhonePage.expired()
        if (failure == null) {
            phase = HaSetupPhase.LINKED
            return HaPages.linked()
        }
        return failed(
            when (failure) {
                HaReason.MOBILE_APP_OFF -> "В Home Assistant выключен mobile_app"
                HaReason.SIGN_IN_REJECTED -> "Вход отклонён"
                HaReason.REMOTE_SIGN_IN_REFUSED -> failure.text
                else -> "Проектор не смог связаться с Home Assistant"
            },
        )
    }

    /** The screen is gone: the visit dies with it. */
    @Synchronized
    fun close() {
        phase = HaSetupPhase.CLOSED
    }

    private fun failed(text: String): PageResponse {
        phase = HaSetupPhase.WAITING
        code = newCode()
        return HaPages.failed(code, text)
    }

    private fun form(value: String = "", problem: String? = null): PageResponse {
        val offered = found?.let { HaAddress.parse(it) as? AddressResult.Accepted }
        return HaPages.form(code, value, offered, problem)
    }
}
