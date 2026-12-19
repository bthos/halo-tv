package dev.xgimitv.home.core.message

import kotlin.test.Test
import kotlin.test.assertEquals

/** Журнал: the last 50 cards that dissolved, newest first (Q-6 proposal). Rows are not actionable. */
class NotificationLogTest {
    private fun entry(i: Int) = LogEntry(atMs = i * 1_000L, source = "src", text = "text $i")

    @Test
    fun newestEntryComesFirst() {
        val log = NotificationLog().add(entry(1)).add(entry(2)).add(entry(3))
        assertEquals(listOf("text 3", "text 2", "text 1"), log.entries.map { it.text })
        assertEquals(3, log.count)
    }

    @Test
    fun theOldestEntryIsDroppedPastFifty() {
        var log = NotificationLog()
        for (i in 1..53) log = log.add(entry(i))
        assertEquals(NotificationLog.MAX, log.count)
        assertEquals(50, NotificationLog.MAX)
        assertEquals("text 53", log.entries.first().text)
        assertEquals("text 4", log.entries.last().text)
    }

    @Test
    fun clearEmptiesTheLog() {
        assertEquals(0, NotificationLog().add(entry(1)).clear().count)
    }

    @Test
    fun anEmptyLogHasNoEntries() {
        assertEquals(emptyList(), NotificationLog().entries)
    }
}
