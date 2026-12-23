package dev.xgimitv.home.core.setup

/** Percent-encoding over UTF-8. `:core` imports no `java.net`, so it lives here. */
object UrlText {
    private const val HEX = "0123456789ABCDEF"

    /** Everything but the RFC 3986 unreserved characters becomes `%XX`; a space is `%20`. */
    fun encode(text: String): String = buildString(text.length) {
        for (byte in text.toByteArray(Charsets.UTF_8)) {
            val c = byte.toInt() and 0xFF
            if (c < 128 && (c.toChar().isLetterOrDigit() || c.toChar() in "-._~")) {
                append(c.toChar())
            } else {
                append('%').append(HEX[c shr 4]).append(HEX[c and 15])
            }
        }
    }

    /** `application/x-www-form-urlencoded` decoding; a `%` not followed by two hex digits stays as it is. */
    fun decodeForm(text: String): String {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val out = ByteArray(bytes.size)
        var size = 0
        var i = 0
        while (i < bytes.size) {
            val c = bytes[i].toInt().toChar()
            val high = if (c == '%' && i + 2 < bytes.size) Character.digit(bytes[i + 1].toInt().toChar(), 16) else -1
            val low = if (high >= 0) Character.digit(bytes[i + 2].toInt().toChar(), 16) else -1
            if (low >= 0) {
                out[size++] = (high * 16 + low).toByte()
                i += 3
            } else {
                out[size++] = if (c == '+') ' '.code.toByte() else bytes[i]
                i++
            }
        }
        return String(out, 0, size, Charsets.UTF_8)
    }
}
