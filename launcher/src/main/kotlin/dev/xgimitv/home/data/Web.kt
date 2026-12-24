package dev.xgimitv.home.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * [status] is null when nothing came back; [body] is there only for a 2xx answer within the cap. [retryAfterSec] is
 * the wait a refusing server asked for, when it gave it in seconds.
 */
class Fetched(val status: Int?, val body: ByteArray?, val retryAfterSec: Int? = null) {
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
     * [cancelled] is asked between reads. With [httpsOnly] a redirect that leaves https is not followed.
     */
    fun get(
        url: String,
        cap: Int,
        headers: Map<String, String> = emptyMap(),
        truncate: Boolean = false,
        cancelled: () -> Boolean = { false },
        timeoutMs: Int = TIMEOUT_MS,
        httpsOnly: Boolean = false,
    ): Fetched {
        var address = url
        var send = headers
        val deadline = System.nanoTime() + DEADLINE_MS * 1_000_000
        try {
            repeat(MAX_REDIRECTS + 1) {
                val target = URL(address)
                if (target.protocol != "http" && target.protocol != "https") return Fetched(null, null)
                val connection = target.openConnection() as HttpURLConnection
                connection.connectTimeout = timeoutMs
                connection.readTimeout = timeoutMs
                // Followed by hand: the platform does not cross http/https, and headers must not reach another host.
                connection.instanceFollowRedirects = false
                for ((name, value) in send) connection.setRequestProperty(name, value)
                try {
                    val status = connection.responseCode
                    if (status in 300..399) {
                        val next = connection.getHeaderField("Location") ?: return Fetched(status, null)
                        val resolved = URL(target, next)
                        if (httpsOnly && resolved.protocol != "https") return Fetched(status, null)
                        if (resolved.host != target.host || resolved.protocol != "https") send = emptyMap()
                        address = resolved.toString()
                        return@repeat
                    }
                    if (status !in 200..299) {
                        return Fetched(status, null, connection.getHeaderField("Retry-After")?.toIntOrNull())
                    }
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

    /**
     * Blocking. Streams an https file of at most [bytes] into [into], following redirects that stay on https. There is
     * no limit on the whole download, only on connecting and on a stall. Returns the SHA-256 of what was written, or
     * null when the file did not arrive whole; [into] is then the caller's to delete.
     */
    fun download(
        url: String,
        into: File,
        bytes: Long,
        connectMs: Int,
        stallMs: Int,
        cancelled: () -> Boolean,
    ): String? {
        var address = url
        try {
            repeat(MAX_REDIRECTS + 1) {
                val target = URL(address)
                if (target.protocol != "https") return null
                val connection = target.openConnection() as HttpURLConnection
                connection.connectTimeout = connectMs
                connection.readTimeout = stallMs
                connection.instanceFollowRedirects = false
                try {
                    val status = connection.responseCode
                    if (status in 300..399) {
                        address = URL(target, connection.getHeaderField("Location") ?: return null).toString()
                        return@repeat
                    }
                    if (status != 200) return null
                    val digest = MessageDigest.getInstance("SHA-256")
                    connection.inputStream.use { input ->
                        FileOutputStream(into).use { out ->
                            val buffer = ByteArray(64 * 1024)
                            var total = 0L
                            while (true) {
                                if (cancelled()) return null
                                val n = input.read(buffer)
                                if (n < 0) break
                                total += n
                                if (total > bytes) return null
                                out.write(buffer, 0, n)
                                digest.update(buffer, 0, n)
                            }
                            // Without this a rename can reach the disk before the data does.
                            out.fd.sync()
                        }
                    }
                    return digest.digest().joinToString("") { "%02x".format(it) }
                } finally {
                    connection.disconnect()
                }
            }
        } catch (e: IOException) {
            return null
        } catch (e: IllegalArgumentException) {
            return null
        } catch (e: SecurityException) {
            return null
        }
        return null // too many redirects
    }
}
