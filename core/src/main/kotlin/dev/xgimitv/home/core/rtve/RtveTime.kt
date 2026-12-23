package dev.xgimitv.home.core.rtve

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle

/** RTVE sends Madrid wall-clock time with no offset (AC-14). */
object RtveTime {
    private val MADRID = ZoneId.of("Europe/Madrid")
    private val FORMAT = DateTimeFormatter.ofPattern("dd-MM-uuuu HH:mm:ss").withResolverStyle(ResolverStyle.STRICT)

    /** Epoch milliseconds, or null. A time skipped in spring moves forward; a repeated one takes the first. */
    fun parse(text: String): Long? = try {
        LocalDateTime.parse(text, FORMAT).atZone(MADRID).toInstant().toEpochMilli()
    } catch (e: DateTimeParseException) {
        null
    }
}
