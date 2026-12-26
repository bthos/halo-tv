package dev.xgimitv.home.core.setup

import java.io.ByteArrayOutputStream
import java.io.InputStream

/** A request of the phone page. The body carries a key or a playlist address, so it does not print. */
data class PageRequest(val method: String, val path: String, val body: String = "") {
    override fun toString(): String = "PageRequest($method, ***)"
}

data class PageResponse(
    val status: Int,
    val body: String,
    val contentType: String = "text/html; charset=utf-8",
    /** Where a 302 sends the phone. */
    val location: String? = null,
) {
    /** The whole HTTP/1.1 answer; the connection is closed after it. */
    fun bytes(): ByteArray {
        val content = body.toByteArray(Charsets.UTF_8)
        val reason = when (status) {
            200 -> "OK"
            302 -> "Found"
            410 -> "Gone"
            else -> "Error"
        }
        val head = "HTTP/1.1 $status $reason\r\n" +
            location?.let { "Location: $it\r\n" }.orEmpty() +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${content.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Referrer-Policy: no-referrer\r\n" +
            "Connection: close\r\n\r\n"
        return head.toByteArray(Charsets.US_ASCII) + content
    }
}

/** Just enough HTTP for one form: a request line, `Content-Length` in bytes, a UTF-8 body. */
object HttpRequests {
    private const val MAX_HEAD = 8 * 1024
    private const val MAX_BODY = 8 * 1024

    /** Null for anything oversized, cut short or not HTTP. Pass a buffered stream: the head is read byte by byte. */
    fun read(input: InputStream): PageRequest? {
        val head = readHead(input) ?: return null
        val lines = head.split("\r\n")
        val request = lines.first().split(' ')
        if (request.size != 3 || !request[2].startsWith("HTTP/1.") || !request[1].startsWith("/")) return null
        var length = 0
        for (line in lines.drop(1)) {
            val colon = line.indexOf(':')
            if (colon > 0 && line.substring(0, colon).trim().equals("Content-Length", ignoreCase = true)) {
                length = line.substring(colon + 1).trim().toIntOrNull() ?: return null
            }
        }
        if (length !in 0..MAX_BODY) return null
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(body, read, length - read)
            if (n < 0) return null
            read += n
        }
        return PageRequest(request[0], request[1], String(body, Charsets.UTF_8))
    }

    /** The text before the empty line. */
    private fun readHead(input: InputStream): String? {
        val out = ByteArrayOutputStream(512)
        var ending = 0 // how much of "\r\n\r\n" has been seen
        while (out.size() < MAX_HEAD) {
            val b = input.read()
            if (b < 0) return null
            out.write(b)
            ending = when {
                b == '\r'.code -> if (ending == 2) 3 else 1
                b == '\n'.code && (ending == 1 || ending == 3) -> ending + 1
                else -> 0
            }
            if (ending == 4) return String(out.toByteArray(), 0, out.size() - 4, Charsets.UTF_8)
        }
        return null
    }
}
