package dev.xgimitv.home.core.ha

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** home-assistant slice 3 (D-1): our own RFC 6455 client. Voice sends its audio through the same frames. */
class WsFramesTest {
    private class Frame(val opcode: Int, val masked: Boolean, val payload: ByteArray)

    /** A frame as a server writes it; [masked] only to break the rule. */
    private fun frame(opcode: Int, payload: ByteArray, fin: Boolean = true, masked: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        out.write((if (fin) 0x80 else 0) or opcode)
        val mask = if (masked) 0x80 else 0
        when {
            payload.size < 126 -> out.write(mask or payload.size)
            payload.size < 65536 -> {
                out.write(mask or 126)
                out.write(payload.size shr 8)
                out.write(payload.size and 0xFF)
            }
            else -> {
                out.write(mask or 127)
                for (shift in 56 downTo 0 step 8) out.write((payload.size.toLong() shr shift).toInt() and 0xFF)
            }
        }
        if (masked) out.write(ByteArray(4))
        out.write(payload)
        return out.toByteArray()
    }

    private fun text(value: String, fin: Boolean = true) = frame(1, value.toByteArray(), fin)

    private fun reader(vararg frames: ByteArray, max: Int = 1 shl 20) =
        WsReader(ByteArrayInputStream(frames.fold(ByteArray(0)) { all, one -> all + one }), max)

    /** Reads back what the client wrote, unmasking it. */
    private fun written(write: WsWriter.() -> Unit): Pair<Frame, ByteArray> {
        val out = ByteArrayOutputStream()
        WsWriter(out, Random(1)).write()
        val bytes = out.toByteArray()
        assertTrue(bytes[0].toInt() and 0x80 != 0, "one final frame")
        var at = 2
        var length = bytes[1].toInt() and 0x7F
        if (length >= 126) {
            val wide = if (length == 126) 2 else 8
            length = (0 until wide).fold(0) { n, i -> (n shl 8) or (bytes[2 + i].toInt() and 0xFF) }
            at += wide
        }
        val masked = bytes[1].toInt() and 0x80 != 0
        val mask = if (masked) bytes.copyOfRange(at, at + 4).also { at += 4 } else ByteArray(4)
        assertEquals(at + length, bytes.size)
        val payload = ByteArray(length) { (bytes[at + it].toInt() xor mask[it % 4].toInt()).toByte() }
        return Frame(bytes[0].toInt() and 0x0F, masked, payload) to bytes
    }

    @Test
    fun theSampleKeyOfTheRfcIsAccepted() {
        val key = "dGhlIHNhbXBsZSBub25jZQ=="
        val head = "HTTP/1.1 101 Switching Protocols\r\nupgrade: websocket\r\nConnection: Upgrade\r\n" +
            "sec-websocket-accept: s3pPLMBiTxaQ9kYGzzhZRbK+xOo=\r\n\r\n"
        assertTrue(WsFrames.accepts(head, key))
        assertFalse(WsFrames.accepts(head, "AAAAAAAAAAAAAAAAAAAAAA=="))
        assertFalse(WsFrames.accepts(head.replace("101 Switching Protocols", "200 OK"), key))
    }

    @Test
    fun theUpgradeRequestCarriesHostPathAndKey() {
        val request = WsFrames.request("ha.example.com", "/api/websocket", "a2V5")
        assertTrue(request.startsWith("GET /api/websocket HTTP/1.1\r\n"))
        for (line in listOf(
            "Host: ha.example.com",
            "Upgrade: websocket",
            "Connection: Upgrade",
            "Sec-WebSocket-Key: a2V5",
            "Sec-WebSocket-Version: 13",
        )) assertTrue("\r\n$line\r\n" in request, line)
        assertTrue(request.endsWith("\r\n\r\n"))
        val random = Random(7)
        val key = WsFrames.key(random)
        assertEquals(16, java.util.Base64.getDecoder().decode(key).size)
    }

    @Test
    fun readingTheHeadLeavesTheFirstFrameInTheStream() {
        val input = ByteArrayInputStream("HTTP/1.1 101 x\r\nA: b\r\n\r\n".toByteArray() + text("first"))
        assertTrue(WsFrames.readHead(input).endsWith("\r\n\r\n"))
        assertEquals("first", assertIs<WsMessage.Text>(WsReader(input, 100).next()).text)
    }

    @Test
    fun anEndlessHeadIsNotReadForEver() {
        val head = WsFrames.readHead(ByteArrayInputStream(ByteArray(200_000) { 'a'.code.toByte() }))
        assertFalse(WsFrames.accepts(head, "a2V5"))
        assertTrue(head.length < 100_000)
    }

    @Test
    fun textFramesOfTheRfcAreRead() {
        val hello = byteArrayOf(0x81.toByte(), 0x05, 0x48, 0x65, 0x6c, 0x6c, 0x6f)
        val reader = reader(hello, text("Привет"))
        assertEquals("Hello", assertIs<WsMessage.Text>(reader.next()).text)
        assertEquals("Привет", assertIs<WsMessage.Text>(reader.next()).text)
        assertIs<WsMessage.Close>(reader.next(), "the end of the stream")
    }

    @Test
    fun longLengthsAreRead() {
        for (size in listOf(126, 65_535, 70_000)) {
            val value = "a".repeat(size)
            assertEquals(value, assertIs<WsMessage.Text>(reader(text(value)).next()).text, "$size")
        }
    }

    @Test
    fun fragmentsJoin() {
        val bytes = "яблоко".toByteArray()
        // Cut inside a character.
        val reader = reader(
            frame(1, bytes.copyOfRange(0, 3), fin = false),
            frame(0, bytes.copyOfRange(3, 7), fin = false),
            frame(0, bytes.copyOfRange(7, bytes.size)),
        )
        assertEquals("яблоко", assertIs<WsMessage.Text>(reader.next()).text)
    }

    @Test
    fun pingBetweenFragmentsIsAnswered() {
        val reader = reader(text("ab", fin = false), frame(9, byteArrayOf(1, 2)), frame(10, ByteArray(0)), frame(0, "cd".toByteArray()))
        assertContentEquals(byteArrayOf(1, 2), assertIs<WsMessage.Ping>(reader.next()).payload)
        assertIs<WsMessage.Pong>(reader.next())
        assertEquals("abcd", assertIs<WsMessage.Text>(reader.next()).text)
        val (pong, _) = written { pong(byteArrayOf(1, 2)) }
        assertEquals(10, pong.opcode)
        assertTrue(pong.masked)
        assertContentEquals(byteArrayOf(1, 2), pong.payload)
    }

    @Test
    fun anOversizedOrMaskedServerFrameCloses() {
        assertIs<WsMessage.Close>(reader(text("a".repeat(101)), max = 100).next())
        assertIs<WsMessage.Close>(reader(text("a".repeat(60), fin = false), frame(0, ByteArray(60)), max = 100).next())
        assertIs<WsMessage.Close>(reader(frame(1, "x".toByteArray(), masked = true)).next())
        // A declared length no buffer could hold: refused before any allocation.
        val huge = byteArrayOf(0x81.toByte(), 127, 0x7F, -1, -1, -1, -1, -1, -1, -1)
        assertIs<WsMessage.Close>(reader(huge).next())
        assertIs<WsMessage.Close>(reader(text("cut short").copyOf(5)).next())
        assertIs<WsMessage.Close>(reader(frame(8, ByteArray(0))).next())
    }

    @Test
    fun whatTheClientWritesIsMasked() {
        val (frame, raw) = written { text("secret words") }
        assertEquals(1, frame.opcode)
        assertTrue(frame.masked)
        assertEquals("secret words", String(frame.payload))
        assertFalse("secret" in String(raw, Charsets.ISO_8859_1))
        val (close, _) = written { close() }
        assertEquals(8, close.opcode)
        assertTrue(close.masked)
    }

    @Test
    fun binaryFramesAreMaskedAndCarryThePrefixByte() {
        val audio = ByteArray(10) { it.toByte() }
        val (frame, _) = written { binary(5, audio, 2, 4) }
        assertEquals(2, frame.opcode)
        assertTrue(frame.masked)
        assertContentEquals(byteArrayOf(5, 2, 3, 4, 5), frame.payload)
        assertContentEquals(ByteArray(10) { it.toByte() }, audio, "the caller's buffer is not masked in place")
    }

    @Test
    fun aChunkOverAHundredAndTwentyFiveBytesUsesTheLongLength() {
        for (size in listOf(125, 126, 70_000)) {
            val audio = ByteArray(size) { (it % 251).toByte() }
            val (frame, raw) = written { binary(1, audio, 0, size) }
            assertContentEquals(byteArrayOf(1) + audio, frame.payload, "$size")
            val marker = raw[1].toInt() and 0x7F
            assertEquals(if (size + 1 < 126) size + 1 else if (size + 1 < 65_536) 126 else 127, marker)
        }
    }
}
