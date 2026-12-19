package dev.xgimitv.home.core

import java.time.ZoneId
import java.time.ZonedDateTime

/** Fixed zone and clock helpers so no test depends on the machine's time zone or on the wall clock. */
object TestTime {
    val UTC: ZoneId = ZoneId.of("UTC")
    const val SEC = 1_000L
    const val MIN = 60 * SEC
    const val HOUR = 60 * MIN
    const val DAY = 24 * HOUR

    fun utc(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0): Long =
        ZonedDateTime.of(year, month, day, hour, minute, second, 0, UTC).toInstant().toEpochMilli()

    /** Saturday 2026-12-19 21:40:00 UTC, the evening the mockups were drawn for. */
    val EVENING: Long = utc(2026, 12, 19, 21, 40)
}
