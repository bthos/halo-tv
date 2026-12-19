package dev.xgimitv.home.core.message

/** What arrived: [source] is who says it (`Home Assistant`, `Голос`), [text] the full message. */
data class Message(val source: String, val text: String)

/** A line in Журнал; [text] is whole, never the cut version the card showed. */
data class LogEntry(val atMs: Long, val source: String, val text: String)

/** Журнал: the last [MAX] entries, newest first. Immutable: every change returns a new log. */
data class NotificationLog(val entries: List<LogEntry> = emptyList()) {
    val count: Int get() = entries.size

    fun add(entry: LogEntry): NotificationLog = NotificationLog((listOf(entry) + entries).take(MAX))

    fun clear(): NotificationLog = NotificationLog()

    companion object {
        const val MAX = 50
    }
}
