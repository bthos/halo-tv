package dev.xgimitv.home.core.text

import dev.xgimitv.home.core.TestTime
import dev.xgimitv.home.core.TestTime.DAY
import dev.xgimitv.home.core.TestTime.HOUR
import dev.xgimitv.home.core.TestTime.MIN
import dev.xgimitv.home.core.TestTime.UTC
import kotlin.test.Test
import kotlin.test.assertEquals

/** Receipts and statuses are sentences the user reads from 3 m away; a wrong plural form reads as a bug (UX-R4). */
class RuTextTest {
    private fun position(n: Int) = RuText.plural(n, "позиция", "позиции", "позиций")

    @Test
    fun pluralFollowsTheRussianRules() {
        for (n in listOf(1, 21, 101, 1001)) assertEquals("позиция", position(n), "n=$n")
        for (n in listOf(2, 3, 4, 22, 23, 24, 102)) assertEquals("позиции", position(n), "n=$n")
        for (n in listOf(0, 5, 9, 10, 11, 12, 13, 14, 19, 20, 25, 100, 111, 112, 114)) assertEquals("позиций", position(n), "n=$n")
    }

    @Test
    fun countPutsTheNumberBeforeTheWord() {
        assertEquals("84 канала", RuText.count(84, "канал", "канала", "каналов"))
        assertEquals("1 канал", RuText.count(1, "канал", "канала", "каналов"))
        assertEquals("12 каналов", RuText.count(12, "канал", "канала", "каналов"))
    }

    @Test
    fun secondsAgoAgreesWithTheNumber() {
        assertEquals("1 секунду назад", RuText.secondsAgo(1))
        assertEquals("2 секунды назад", RuText.secondsAgo(2))
        assertEquals("5 секунд назад", RuText.secondsAgo(5))
        assertEquals("11 секунд назад", RuText.secondsAgo(11))
        assertEquals("20 секунд назад", RuText.secondsAgo(20))
        assertEquals("21 секунду назад", RuText.secondsAgo(21))
        assertEquals("22 секунды назад", RuText.secondsAgo(22))
    }

    @Test
    fun staleTextCountsMinutesThenHoursThenDays() {
        assertEquals("нет связи · 40 мин назад", RuText.staleSince(40 * MIN))
        assertEquals("нет связи · 3 ч назад", RuText.staleSince(3 * HOUR + 20 * MIN))
        assertEquals("нет связи · 2 д назад", RuText.staleSince(2 * DAY + 5 * HOUR))
    }

    private val now = TestTime.utc(2026, 12, 19, 21, 40)

    @Test
    fun whenOpenedNamesTodayAndYesterday() {
        assertEquals("сегодня в 18:05", RuText.whenOpened(TestTime.utc(2026, 12, 19, 18, 5), now, UTC))
        assertEquals("вчера в 22:10", RuText.whenOpened(TestTime.utc(2026, 12, 18, 22, 10), now, UTC))
    }

    @Test
    fun whenOpenedUsesTheCalendarDateNotTwentyFourHours() {
        // 23:50 yesterday is 22 hours ago but still "вчера"; 00:10 today is "сегодня" even a few minutes before now.
        val justAfterMidnight = TestTime.utc(2026, 12, 20, 0, 30)
        assertEquals("вчера в 23:50", RuText.whenOpened(TestTime.utc(2026, 12, 19, 23, 50), justAfterMidnight, UTC))
        assertEquals("сегодня в 00:10", RuText.whenOpened(TestTime.utc(2026, 12, 20, 0, 10), justAfterMidnight, UTC))
    }

    @Test
    fun whenOpenedFallsBackToDayAndMonth() {
        assertEquals("15.12 в 09:00", RuText.whenOpened(TestTime.utc(2026, 12, 15, 9, 0), now, UTC))
    }

    @Test
    fun updatedAtShowsTheClockOnlyForToday() {
        assertEquals("обновлено в 18:00", RuText.updatedAt(TestTime.utc(2026, 12, 19, 18, 0), now, UTC))
        assertEquals("обновлено вчера", RuText.updatedAt(TestTime.utc(2026, 12, 18, 18, 0), now, UTC))
        assertEquals("обновлено 15.12", RuText.updatedAt(TestTime.utc(2026, 12, 15, 18, 0), now, UTC))
    }
}
