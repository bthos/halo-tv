package dev.xgimitv.home.core.setup

import dev.xgimitv.home.core.text.RuText

enum class SetupMode { KEY, PLAYLIST, SEARCH, PLACE, WINDOW_VIEW, WINDOW_SEARCH }

enum class SetupPhase { WAITING, CHECKING, ACCEPTED, REJECTED, UNCHECKED, CLOSED }

/** A visit to a page the TV serves. */
interface PageSession {
    fun handle(request: PageRequest): SetupAction
}

/** What the server does with a request: send [Reply], or check the value and answer with [SetupSession.finish]. */
sealed interface SetupAction {
    data class Reply(val response: PageResponse) : SetupAction

    data class Check(val value: Secret) : SetupAction
}

/**
 * One visit to the setup screen: the one-time code, what was submitted and what the check said. A code takes one
 * submission; after a rejected or unchecked value there is a new one. The server's threads and the UI share this.
 * [prefill] is what the fresh form already holds.
 */
class SetupSession(
    private val mode: SetupMode,
    private val openedAtMs: Long,
    private val prefill: String = "",
    private val newCode: () -> String,
) : PageSession {
    var code: String = newCode()
        @Synchronized get
        private set

    var phase: SetupPhase = SetupPhase.WAITING
        @Synchronized get
        private set

    /** The name sent with the value in [SetupMode.WINDOW_VIEW]; empty in every other mode. */
    var name: String = ""
        @Synchronized get
        private set

    /** The value being checked, kept after a check that could not run so it can be retried. */
    private var held: Secret? = null
    private var contacted = false

    private val accepting: Boolean
        get() = phase == SetupPhase.WAITING || phase == SetupPhase.REJECTED || phase == SetupPhase.UNCHECKED

    @Synchronized
    override fun handle(request: PageRequest): SetupAction {
        contacted = true
        if (!accepting || request.path != "/$code") return SetupAction.Reply(PhonePage.expired())
        if (request.method == "POST") {
            val value = field(request.body, "v")
            // An own view without a link is still answered: it is refused with the reason.
            if (value.isNotEmpty() || mode == SetupMode.WINDOW_VIEW) {
                name = field(request.body, "n")
                return SetupAction.Check(take(value))
            }
        }
        return SetupAction.Reply(PhonePage.form(mode, code, value = prefill))
    }

    /** The same rules for the fields on the TV; null when there is nothing to check now. */
    @Synchronized
    fun submitFromTv(text: String, name: String = ""): Secret? {
        val value = text.trim()
        if (!accepting || value.isEmpty() && mode != SetupMode.WINDOW_VIEW) return null
        this.name = name.trim()
        return take(value)
    }

    /** «Повторить»: the value that could not be checked, or null when none is held. */
    @Synchronized
    fun retry(): Secret? {
        val value = held?.takeIf { phase == SetupPhase.UNCHECKED } ?: return null
        phase = SetupPhase.CHECKING
        return value
    }

    /** The answer to a check; [channelCount] is shown for an accepted playlist. A closed screen stays closed. */
    @Synchronized
    fun finish(result: CheckResult, channelCount: Int = 0): PageResponse {
        if (phase != SetupPhase.CHECKING) return PhonePage.expired()
        val value = held?.value.orEmpty()
        when (result) {
            CheckResult.ACCEPTED -> {
                phase = SetupPhase.ACCEPTED
                held = null
                return PhonePage.accepted(
                    mode,
                    if (mode == SetupMode.PLAYLIST) RuText.count(channelCount, "канал", "канала", "каналов") else "",
                )
            }
            CheckResult.REJECTED -> {
                phase = SetupPhase.REJECTED
                held = null
            }
            CheckResult.UNCHECKED -> phase = SetupPhase.UNCHECKED
        }
        code = newCode()
        return PhonePage.form(mode, code, result, value)
    }

    /** A check on the projector said no and why: both values go back to the phone under a new code. */
    @Synchronized
    fun refuse(problem: String): PageResponse {
        if (phase != SetupPhase.CHECKING) return PhonePage.expired()
        val value = held?.value.orEmpty()
        held = null
        phase = SetupPhase.REJECTED
        code = newCode()
        return PhonePage.form(mode, code, value = value, name = name, problem = problem)
    }

    /** The screen is gone: the code dies and the held value with it. */
    @Synchronized
    fun close() {
        phase = SetupPhase.CLOSED
        held = null
    }

    /** True once a minute has passed without any request: the phone probably cannot reach the TV. */
    @Synchronized
    fun showHint(nowMs: Long): Boolean = phase == SetupPhase.WAITING && !contacted && nowMs - openedAtMs >= HINT_AFTER_MS

    /** What the screen prints and the QR code carries; null without a network. */
    @Synchronized
    fun address(ip: String?, port: Int): String? = ip?.let { "$it:$port/$code" }

    private fun take(value: String): Secret {
        phase = SetupPhase.CHECKING
        return Secret(value).also { held = it }
    }

    private fun field(body: String, key: String): String = body.split('&')
        .firstOrNull { it.startsWith("$key=") }
        ?.let { UrlText.decodeForm(it.substring(key.length + 1)).trim() }
        .orEmpty()

    private companion object {
        const val HINT_AFTER_MS = 60_000L
    }
}

object PlaylistCheck {
    private val ADDRESS = Regex("(?i)https?://[^\\s/?#]\\S*")

    /** The address to fetch, or null when the text is not an http(s) address. */
    fun address(text: String): String? = text.trim().takeIf { ADDRESS.matches(it) }

    /** [channels] is null when the source did not answer. */
    fun result(channels: Int?): CheckResult = when {
        channels == null -> CheckResult.UNCHECKED
        channels == 0 -> CheckResult.REJECTED
        else -> CheckResult.ACCEPTED
    }
}
