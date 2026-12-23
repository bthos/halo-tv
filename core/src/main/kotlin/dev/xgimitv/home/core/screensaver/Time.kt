package dev.xgimitv.home.core.screensaver

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

enum class DayPart { MORNING, DAY, EVENING, NIGHT }

/** Morning until 11:00, day until 18:00, evening until the night window opens; night is that window. */
object DayParts {
    const val DAY_FROM_MIN = 11 * 60
    const val EVENING_FROM_MIN = 18 * 60

    fun at(nowMs: Long, zone: ZoneId, schedule: DaySchedule): DayPart {
        val time = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalTime()
        val minute = time.hour * 60 + time.minute
        val start = schedule.nightStartMin
        val end = schedule.nightEndMin
        val night = if (start <= end) minute >= start && minute < end else minute >= start || minute < end
        return when {
            night -> DayPart.NIGHT
            minute >= end && minute < DAY_FROM_MIN -> DayPart.MORNING
            minute >= DAY_FROM_MIN && minute < EVENING_FROM_MIN -> DayPart.DAY
            else -> DayPart.EVENING
        }
    }

    /**
     * The part the scene is chosen for, in a run that began at [sinceMs]: at a boundary the palette crosses first and
     * the scene follows it (UX §4). The extra is room for that, over the one-second steps of the engine.
     */
    fun sceneAt(nowMs: Long, sinceMs: Long, zone: ZoneId, schedule: DaySchedule): DayPart =
        at(maxOf(sinceMs, nowMs - Fades.DAYPART_MS - 2 * Fades.SCENE_MS), zone, schedule)

    /** The first instant after [nowMs] at which the part differs; a boundary the clock skips happens at the jump. */
    fun nextChange(nowMs: Long, zone: ZoneId, schedule: DaySchedule): Long {
        val now = Instant.ofEpochMilli(nowMs)
        val part = at(nowMs, zone, schedule)
        val rules = zone.rules
        val today = now.atZone(zone).toLocalDate()
        val candidates = ArrayList<Long>()
        rules.nextTransition(now)?.let { candidates += it.instant.toEpochMilli() }
        for (day in 0L..2L) {
            for (minute in intArrayOf(schedule.nightStartMin, schedule.nightEndMin, DAY_FROM_MIN, EVENING_FROM_MIN)) {
                val local = LocalDateTime.of(today.plusDays(day), java.time.LocalTime.of(minute / 60, minute % 60))
                val offsets = rules.getValidOffsets(local)
                if (offsets.isEmpty()) {
                    candidates += rules.getTransition(local).instant.toEpochMilli()
                } else {
                    for (offset in offsets) candidates += local.toInstant(offset).toEpochMilli()
                }
            }
        }
        return candidates.filter { it > nowMs && at(it, zone, schedule) != part }.min()
    }
}
