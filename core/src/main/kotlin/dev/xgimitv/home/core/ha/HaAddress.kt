package dev.xgimitv.home.core.ha

enum class AddressRefusal { NOT_AN_ADDRESS, HTTPS_REQUIRED }

sealed interface AddressResult {
    /** [base] is scheme, host and port only; [cleartext] is an `http://` address. */
    data class Accepted(val base: String, val cleartext: Boolean) : AddressResult

    data class Refused(val reason: AddressRefusal) : AddressResult
}

/** Where the websocket of an address is: [authority] is what the `Host` header names. */
data class SocketRoute(val host: String, val port: Int, val tls: Boolean, val authority: String)

/** What may be typed as the address of Home Assistant, and which address each kind of traffic tries (AC-7). */
object HaAddress {
    const val CLEARTEXT_WARNING = "Адрес без защиты (http): в вашей сети Wi‑Fi можно подсмотреть доступ к дому."

    private val LOCAL_SUFFIXES = listOf(".local", ".lan", ".home.arpa")

    fun parse(text: String): AddressResult {
        val typed = text.trim()
        val mark = typed.indexOf("://")
        val scheme = if (mark < 0) "https" else typed.substring(0, mark).lowercase()
        if (scheme != "https" && scheme != "http") return NOT_AN_ADDRESS
        val authority = typed.substring(if (mark < 0) 0 else mark + 3)
            .takeWhile { it != '/' && it != '?' && it != '#' }
            .lowercase()
        // A login in front of the host is refused: it can make a public host look private.
        if (authority.isEmpty() || authority.any { it == '@' || it.isWhitespace() }) return NOT_AN_ADDRESS
        val bracket = authority.startsWith('[')
        val end = if (bracket) authority.indexOf(']') + 1 else authority.indexOf(':').let { if (it < 0) authority.length else it }
        if (bracket && end == 0) return NOT_AN_ADDRESS
        val host = authority.substring(0, end)
        val port = authority.substring(end)
        val digits = port.drop(1)
        if (port.isNotEmpty() && (port[0] != ':' || digits.any { it !in '0'..'9' } || digits.toIntOrNull() !in 1..65535)) {
            return NOT_AN_ADDRESS
        }
        val name = if (bracket) host.substring(1, host.length - 1) else host
        val valid = if (bracket) {
            ipv6Literal(name)
        } else {
            name.isNotEmpty() && !name.startsWith('.') && name.all { it.isLetterOrDigit() || it in "-._" }
        }
        if (!valid) return NOT_AN_ADDRESS
        val cleartext = scheme == "http"
        if (cleartext && !(if (bracket) privateIpv6(name) else privateName(name))) {
            return AddressResult.Refused(AddressRefusal.HTTPS_REQUIRED)
        }
        return AddressResult.Accepted("$scheme://$authority", cleartext)
    }

    private val NOT_AN_ADDRESS = AddressResult.Refused(AddressRefusal.NOT_AN_ADDRESS)

    /**
     * Eight groups of hex, one run of them shortened to `::`, the last two optionally written as IPv4. Anything else
     * no connection can be opened to. [address] is lower case.
     */
    private fun ipv6Literal(address: String): Boolean {
        val gap = address.indexOf("::")
        if (gap >= 0 && address.indexOf("::", gap + 1) >= 0) return false
        val groups = if (gap < 0) {
            address.split(':')
        } else {
            listOf(address.substring(0, gap), address.substring(gap + 2))
                .flatMap { if (it.isEmpty()) emptyList() else it.split(':') }
        }
        val last = groups.lastOrNull().orEmpty()
        val dotted = '.' in last && !address.endsWith("::")
        if (dotted && !ipv4Literal(last)) return false
        for (i in 0 until if (dotted) groups.lastIndex else groups.size) {
            val group = groups[i]
            if (group.length !in 1..4 || group.any { it !in "0123456789abcdef" }) return false
        }
        val count = groups.size + if (dotted) 1 else 0
        return if (gap < 0) count == 8 else count < 8
    }

    private fun ipv4Literal(text: String): Boolean {
        val parts = text.split('.')
        return parts.size == 4 &&
            parts.all { part -> part.length in 1..3 && part.all { it in '0'..'9' } && part.toInt() <= 255 }
    }

    private fun privateName(host: String): Boolean {
        val parts = host.split('.')
        val octets = parts.mapNotNull { part -> part.toIntOrNull()?.takeIf { it in 0..255 } }
        if (parts.size == 4 && octets.size == 4) {
            val (a, b) = octets
            return a == 10 || a == 127 || a == 192 && b == 168 || a == 172 && b in 16..31 || a == 169 && b == 254
        }
        // A bare number is an IPv4 address to some resolvers, so one label needs a letter and must not be hexadecimal.
        if (parts.size == 1) return host.any { it.isLetter() } && !host.startsWith("0x")
        return LOCAL_SUFFIXES.any(host::endsWith)
    }

    private fun privateIpv6(address: String): Boolean {
        if (address == "::1") return true
        val first = address.substringBefore(':').toIntOrNull(16) ?: return false
        return first in 0xfc00..0xfdff || first in 0xfe80..0xfebf
    }

    /** [base] is one [parse] accepted: the instance, or HA's remote UI address. */
    fun socket(base: String): SocketRoute {
        val tls = !base.startsWith("http://")
        val authority = base.substringAfter("://")
        val colon = authority.indexOf(':', if (authority.startsWith('[')) authority.indexOf(']') else 0)
        val host = (if (colon < 0) authority else authority.substring(0, colon)).removePrefix("[").removeSuffix("]")
        val port = if (colon < 0) if (tls) 443 else 80 else authority.substring(colon + 1).toInt()
        return SocketRoute(host, port, tls, authority)
    }

    /** Webhooks: cloudhook, then the remote UI, then the instance. */
    fun webhookRoutes(base: String, webhookId: String, cloudhook: String?, remoteUi: String?): List<String> =
        listOfNotNull(cloudhook, remoteUi?.let { "$it/api/webhook/$webhookId" }, "$base/api/webhook/$webhookId")

    /** Websocket and token refresh: the instance, then the remote UI. A cloudhook carries neither. */
    fun socketBases(base: String, remoteUi: String?): List<String> = listOfNotNull(base, remoteUi)
}
