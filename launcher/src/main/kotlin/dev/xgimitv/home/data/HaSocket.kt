package dev.xgimitv.home.data

import dev.xgimitv.home.core.ha.HaReason
import dev.xgimitv.home.core.ha.SocketRoute
import dev.xgimitv.home.core.ha.WsFrames
import dev.xgimitv.home.core.ha.WsMessage
import dev.xgimitv.home.core.ha.WsReader
import dev.xgimitv.home.core.ha.WsWriter
import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.UnknownHostException
import java.security.SecureRandom
import java.security.cert.CertificateException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.concurrent.thread

/** What a failed connection to Home Assistant means. */
internal fun haReason(error: IOException): HaReason = when {
    error is UnknownHostException -> HaReason.NAME_NOT_FOUND
    error is SSLException && generateSequence<Throwable>(error) { it.cause }.any { it is CertificateException } ->
        HaReason.CERTIFICATE
    // A certificate for another name is reported without a cause.
    error.javaClass.simpleName == "SSLPeerUnverifiedException" -> HaReason.CERTIFICATE
    else -> HaReason.NO_ANSWER
}

/** `http://` and `ws://` go to the home network only, whatever a name resolves to there. */
internal fun isPrivate(address: InetAddress): Boolean =
    address.isSiteLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
        address is Inet6Address && address.address[0].toInt() and 0xFE == 0xFC

/**
 * One websocket to Home Assistant, for one use. [open] connects and reads on a thread of its own, which calls [onText]
 * and, once at the end, [onClosed]. Sending and [close] may be called from any thread but the main one. No read
 * timeout once open: the user of the socket pings.
 */
class HaSocket(
    private val route: SocketRoute,
    private val onText: (HaSocket, String) -> Unit,
    private val onClosed: (HaSocket, HaReason) -> Unit,
) {
    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var writer: WsWriter? = null

    @Volatile
    private var closed = false

    fun open() {
        thread(name = "halo-ha-ws", isDaemon = true) {
            var reason = HaReason.NO_ANSWER
            try {
                read()
            } catch (e: IOException) {
                reason = haReason(e)
            } catch (e: RuntimeException) {
                // A bad port or a refused permission: the channel is down, the process is not.
            } finally {
                close()
                onClosed(this, reason)
            }
        }
    }

    fun send(text: String) = write { it.text(text) }

    fun binary(prefix: Byte, data: ByteArray, offset: Int, length: Int) = write { it.binary(prefix, data, offset, length) }

    fun close() {
        closed = true
        try {
            socket?.close()
        } catch (e: IOException) {
            // Nothing more to do with it.
        }
    }

    private inline fun write(frame: (WsWriter) -> Unit) {
        try {
            writer?.let(frame)
        } catch (e: IOException) {
            // The reader sees the closed socket and says so.
            close()
        }
    }

    private fun read() {
        var stream = connect()
        if (route.tls) {
            val secure = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                .createSocket(stream, route.host, route.port, true) as SSLSocket
            socket = secure
            // An SSLSocket does not check the host name by itself.
            secure.sslParameters = secure.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
            secure.startHandshake()
            stream = secure
        }
        if (closed) return
        val random = SecureRandom()
        val input = stream.getInputStream().buffered()
        val output = stream.getOutputStream()
        val key = WsFrames.key(random)
        output.write(WsFrames.request(route.authority, PATH, key).toByteArray(Charsets.ISO_8859_1))
        output.flush()
        if (!WsFrames.accepts(WsFrames.readHead(input), key)) throw IOException("no websocket")
        stream.soTimeout = 0
        val out = WsWriter(output, random)
        writer = out
        val reader = WsReader(input, CAP)
        while (true) {
            when (val message = reader.next()) {
                is WsMessage.Text -> onText(this, message.text)
                is WsMessage.Ping -> out.pong(message.payload)
                WsMessage.Pong -> Unit
                WsMessage.Close -> return
            }
        }
    }

    /** A TCP connection to the first address of the host that takes one. */
    private fun connect(): Socket {
        val addresses = InetAddress.getAllByName(route.host)
        if (!route.tls && !addresses.all(::isPrivate)) throw IOException("not at home")
        var failure = IOException("no address")
        for (address in addresses) {
            val next = Socket()
            socket = next
            if (closed) break
            try {
                next.connect(InetSocketAddress(address, route.port), TIMEOUT_MS)
                next.soTimeout = TIMEOUT_MS
                return next
            } catch (e: IOException) {
                next.close()
                failure = e
            }
        }
        throw failure
    }

    private companion object {
        const val PATH = "/api/websocket"
        const val TIMEOUT_MS = 3_000
        const val CAP = 256 * 1024
    }
}
