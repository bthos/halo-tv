package dev.xgimitv.home.core.ha

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Base64

/** The opening handshake of an RFC 6455 client (D-1). */
object WsFrames {
    private const val GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
    private const val MAX_HEAD = 16 * 1024

    fun key(random: java.util.Random): String = Base64.getEncoder().encodeToString(ByteArray(16).also(random::nextBytes))

    fun request(host: String, path: String, key: String): String =
        "GET $path HTTP/1.1\r\nHost: $host\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
            "Sec-WebSocket-Key: $key\r\nSec-WebSocket-Version: 13\r\n\r\n"

    /** Through the empty line and not a byte further: what follows is the first frame. */
    fun readHead(input: InputStream): String {
        val head = StringBuilder()
        while (head.length < MAX_HEAD && !head.endsWith("\r\n\r\n")) {
            val byte = input.read()
            if (byte < 0) break
            head.append(byte.toChar())
        }
        return head.toString()
    }

    fun accepts(head: String, key: String): Boolean {
        val lines = head.split("\r\n")
        if (!lines.first().startsWith("HTTP/1.1 101")) return false
        val expected = Base64.getEncoder()
            .encodeToString(MessageDigest.getInstance("SHA-1").digest((key + GUID).toByteArray(Charsets.ISO_8859_1)))
        return lines.any {
            it.substringBefore(':').equals("Sec-WebSocket-Accept", ignoreCase = true) &&
                it.substringAfter(':').trim() == expected
        }
    }
}

sealed interface WsMessage {
    data class Text(val text: String) : WsMessage

    class Ping(val payload: ByteArray) : WsMessage

    data object Pong : WsMessage

    /** Closed by the server, ended, or broken: nothing more will come. */
    data object Close : WsMessage
}

/** Server frames from [input], which the caller buffers. One thread. */
class WsReader(private val input: InputStream, private val maxBytes: Int) {
    /** The text message whose fragments are arriving. */
    private var fragments: ByteArrayOutputStream? = null

    fun next(): WsMessage = try {
        read()
    } catch (e: IOException) {
        WsMessage.Close
    }

    private fun read(): WsMessage {
        while (true) {
            val first = input.read()
            val second = input.read()
            // A server never masks, and no extension that uses the reserved bits was asked for.
            if (first < 0 || second < 0 || first and 0x70 != 0 || second and 0x80 != 0) return WsMessage.Close
            val final = first and 0x80 != 0
            val opcode = first and 0x0F
            var length = (second and 0x7F).toLong()
            if (length >= 126) {
                val wide = if (length == 126L) 2 else 8
                length = 0
                repeat(wide) {
                    val byte = input.read()
                    if (byte < 0) return WsMessage.Close
                    length = length shl 8 or byte.toLong()
                }
            }
            val held = fragments
            val room = if (opcode >= 8) MAX_CONTROL else maxBytes - (held?.size() ?: 0)
            // Refused before anything is allocated.
            if (length < 0 || length > room || opcode >= 8 && !final) return WsMessage.Close
            val payload = ByteArray(length.toInt())
            var at = 0
            while (at < payload.size) {
                val n = input.read(payload, at, payload.size - at)
                if (n < 0) return WsMessage.Close
                at += n
            }
            when (opcode) {
                TEXT -> {
                    if (held != null) return WsMessage.Close
                    if (final) return WsMessage.Text(String(payload, Charsets.UTF_8))
                    fragments = ByteArrayOutputStream().apply { write(payload) }
                }
                CONTINUATION -> {
                    if (held == null) return WsMessage.Close
                    held.write(payload)
                    if (final) {
                        fragments = null
                        return WsMessage.Text(held.toString("UTF-8"))
                    }
                }
                PING -> return WsMessage.Ping(payload)
                PONG -> return WsMessage.Pong
                // Close, and binary, which Home Assistant does not send.
                else -> return WsMessage.Close
            }
        }
    }

    private companion object {
        const val MAX_CONTROL = 125
        const val CONTINUATION = 0
        const val TEXT = 1
        const val PING = 9
        const val PONG = 10
    }
}

/** Client frames, masked, each written whole. Thread-safe; one buffer is reused. */
class WsWriter(private val out: OutputStream, private val random: java.util.Random) {
    private var buffer = ByteArray(1024)

    @Synchronized
    fun text(text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        frame(1, bytes, 0, bytes.size)
    }

    /** One binary frame of [prefix] and then [length] bytes of [data]; [data] is not touched. */
    @Synchronized
    fun binary(prefix: Byte, data: ByteArray, offset: Int, length: Int) = frame(2, data, offset, length, prefix.toInt())

    @Synchronized
    fun pong(payload: ByteArray) = frame(10, payload, 0, payload.size)

    @Synchronized
    fun close() = frame(8, EMPTY, 0, 0)

    /** [prefix] is a byte put before the data. */
    private fun frame(opcode: Int, data: ByteArray, offset: Int, length: Int, prefix: Int = NONE) {
        val size = length + if (prefix == NONE) 0 else 1
        if (buffer.size < size + MAX_HEADER) buffer = ByteArray(size + MAX_HEADER)
        buffer[0] = (0x80 or opcode).toByte()
        var at = 2
        when {
            size < 126 -> buffer[1] = (0x80 or size).toByte()
            size < 65536 -> {
                buffer[1] = (0x80 or 126).toByte()
                buffer[2] = (size shr 8).toByte()
                buffer[3] = size.toByte()
                at = 4
            }
            else -> {
                buffer[1] = (0x80 or 127).toByte()
                for (i in 0 until 8) buffer[2 + i] = (size.toLong() shr (56 - 8 * i)).toByte()
                at = 10
            }
        }
        val mask = random.nextInt()
        for (i in 0 until 4) buffer[at + i] = (mask shr (24 - 8 * i)).toByte()
        val start = at + 4
        var n = start
        if (prefix != NONE) buffer[n++] = prefix.toByte()
        data.copyInto(buffer, n, offset, offset + length)
        for (i in 0 until size) buffer[start + i] = (buffer[start + i].toInt() xor (mask shr (24 - 8 * (i and 3)))).toByte()
        out.write(buffer, 0, start + size)
        out.flush()
    }

    private companion object {
        const val MAX_HEADER = 14
        /** No prefix: any byte, signed or not, differs from it. */
        const val NONE = Int.MIN_VALUE
        val EMPTY = ByteArray(0)
    }
}
