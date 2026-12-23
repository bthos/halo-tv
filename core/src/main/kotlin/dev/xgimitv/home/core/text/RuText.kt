package dev.xgimitv.home.core.text

import java.time.Instant
import java.time.ZoneId

/**
 * Russian sentences the user reads from three metres away. A wrong plural form reads as a bug, so every count goes
 * through [plural]; dates follow the calendar in the user's zone, never "24 hours ago".
 */
object RuText {
    private const val MINUTE_MS = 60_000L
    private const val HOUR_MS = 60 * MINUTE_MS
    private const val DAY_MS = 24 * HOUR_MS

    /** `1, 21, 101` take [one]; `2-4, 22-24` take [few]; `0, 5-20, 11-14, 25-30` take [many]. */
    fun plural(n: Int, one: String, few: String, many: String): String {
        val abs = kotlin.math.abs(n)
        val lastTwo = abs % 100
        val last = abs % 10
        return when {
            lastTwo in 11..14 -> many
            last == 1 -> one
            last in 2..4 -> few
            else -> many
        }
    }

    /** `84 канала`. */
    fun count(n: Int, one: String, few: String, many: String): String = "$n ${plural(n, one, few, many)}"

    /** `21 секунду назад`; a count under one second is shown as one second. */
    fun secondsAgo(n: Int): String = "${count(n.coerceAtLeast(1), "секунду", "секунды", "секунд")} назад"

    /** `40 мин`, `3 ч`, `2 д`: the largest whole unit, never zero minutes. */
    fun age(ageMs: Long): String = when {
        ageMs < HOUR_MS -> "${(ageMs / MINUTE_MS).coerceAtLeast(1)} мин"
        ageMs < DAY_MS -> "${ageMs / HOUR_MS} ч"
        else -> "${ageMs / DAY_MS} д"
    }

    /** `нет связи · 40 мин назад`. */
    fun staleSince(ageMs: Long): String = "нет связи · ${age(ageMs)} назад"

    /** `21:42` in [zone]. */
    fun clock(atMs: Long, zone: ZoneId): String {
        val t = Instant.ofEpochMilli(atMs).atZone(zone)
        return "${two(t.hour)}:${two(t.minute)}"
    }

    /** `сегодня в 18:05`, `вчера в 22:10`, or `15.12 в 09:00`, by calendar date in [zone]. */
    fun whenOpened(atMs: Long, nowMs: Long, zone: ZoneId): String = "${day(atMs, nowMs, zone)} в ${clock(atMs, zone)}"

    /** `обновлено в 18:00` for today, `обновлено вчера`, or `обновлено 15.12`. */
    fun updatedAt(atMs: Long, nowMs: Long, zone: ZoneId): String {
        val date = Instant.ofEpochMilli(atMs).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        return when (date) {
            today -> "обновлено в ${clock(atMs, zone)}"
            today.minusDays(1) -> "обновлено вчера"
            else -> "обновлено ${dayMonth(date.dayOfMonth, date.monthValue)}"
        }
    }

    /** How old cached data is: `18:00` for today, `вчера`, or `15.12`. */
    fun asOf(atMs: Long, nowMs: Long, zone: ZoneId): String = when (val day = day(atMs, nowMs, zone)) {
        "сегодня" -> clock(atMs, zone)
        else -> day
    }

    /** `3 декабря`. */
    fun dayOfMonth(atMs: Long, zone: ZoneId): String {
        val date = Instant.ofEpochMilli(atMs).atZone(zone).toLocalDate()
        return "${date.dayOfMonth} ${MONTHS[date.monthValue - 1]}"
    }

    private val MONTHS = listOf(
        "января", "февраля", "марта", "апреля", "мая", "июня",
        "июля", "августа", "сентября", "октября", "ноября", "декабря",
    )

    private fun day(atMs: Long, nowMs: Long, zone: ZoneId): String {
        val date = Instant.ofEpochMilli(atMs).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        return when (date) {
            today -> "сегодня"
            today.minusDays(1) -> "вчера"
            else -> dayMonth(date.dayOfMonth, date.monthValue)
        }
    }

    private fun dayMonth(day: Int, month: Int) = "${two(day)}.${two(month)}"

    private fun two(n: Int) = n.toString().padStart(2, '0')
}
