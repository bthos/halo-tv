package dev.xgimitv.home.data

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** [status] is null when nothing came back; [body] is there only for a 2xx answer within the cap. */
class Fetched(val status: Int?, val body: ByteArray?) {
    fun text(): String? = body?.toString(Charsets.UTF_8)
}

/**
 * The only network client: `HttpURLConnection`, capped, with a deadline. Nothing here logs: a URL can carry a key or
 * the login of a user's playlist, and exception messages quote it.
 */
object Web {
    private const val TIMEOUT_MS = 10_000
    private const val DEADLINE_MS = 30_000L
    private const val MAX_REDIRECTS = 5

    /**
     * Blocking; call off the main thread. A body over [cap] bytes is a failure, or with [truncate] is cut there.
     * [cancelled] is asked between reads.
     */
    fun get(
        url: String,
        cap: Int,
        headers: Map<String, String> = emptyMap(),
        truncate: Boolean = false,
        cancelled: () -> Boolean = { false },
    ): Fetched {
        var address = url
        var send = headers
        val deadline = System.nanoTime() + DEADLINE_MS * 1_000_000
        try {
            repeat(MAX_REDIRECTS + 1) {
                val target = URL(address)
                if (target.protocol != "http" && target.protocol != "https") return Fetched(null, null)
                val connection = target.openConnection() as HttpURLConnection
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                // Followed by hand: the platform does not cross http/https, and headers must not reach another host.
                connection.instanceFollowRedirects = false
                for ((name, value) in send) connection.setRequestProperty(name, value)
                try {
                    val status = connection.responseCode
                    if (status in 300..399) {
                        val next = connection.getHeaderField("Location") ?: return Fetched(status, null)
                        val resolved = URL(target, next)
                        if (resolved.host != target.host || resolved.protocol != "https") send = emptyMap()
                        address = resolved.toString()
                        return@repeat
                    }
                    if (status !in 200..299) return Fetched(status, null)
                    return connection.inputStream.use { input ->
                        val out = ByteArrayOutputStream(16 * 1024)
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            if (cancelled() || System.nanoTime() > deadline) return Fetched(null, null)
                            val n = input.read(buffer)
                            if (n < 0) break
                            if (out.size() + n > cap) {
                                if (!truncate) return Fetched(status, null)
                                out.write(buffer, 0, cap - out.size())
                                break
                            }
                            out.write(buffer, 0, n)
                        }
                        Fetched(status, out.toByteArray())
                    }
                } finally {
                    connection.disconnect()
                }
            }
        } catch (e: IOException) {
            return Fetched(null, null)
        } catch (e: IllegalArgumentException) {
            return Fetched(null, null)
        } catch (e: SecurityException) {
            return Fetched(null, null)
        }
        return Fetched(null, null) // too many redirects
    }
}
