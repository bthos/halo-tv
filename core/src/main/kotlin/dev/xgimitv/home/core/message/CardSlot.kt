package dev.xgimitv.home.core.message

import dev.xgimitv.home.core.text.RuText
import java.time.ZoneId

/** The card on screen: one line cut to [MessageCards.MAX_CHARS], and the receipt that says it stays in the log. */
data class LiveCard(val source: String, val line: String, val receipt: String, val shownAtMs: Long)

/**
 * The message slot (UX-R8, C7): a card lives [MessageCards.LIFETIME_MS], never takes focus, a new card replaces the old
 * one at once, and every message is written to the log when it arrives, in full.
 */
data class CardSlot(val card: LiveCard? = null, val log: NotificationLog = NotificationLog()) {
    /** Home is visible: draw [message] now and log it. */
    fun show(message: Message, nowMs: Long, zone: ZoneId): CardSlot {
        val live = LiveCard(
            source = message.source,
            line = MessageCards.truncate(message.text),
            receipt = "Осталось в журнале · ${RuText.clock(nowMs, zone)}",
            shownAtMs = nowMs,
        )
        return CardSlot(live, log.add(LogEntry(nowMs, message.source, message.text)))
    }

    /** Home is not visible (a launcher cannot draw over other apps): the log gets it, a visible card stays. */
    fun logOnly(message: Message, nowMs: Long): CardSlot = copy(log = log.add(LogEntry(nowMs, message.source, message.text)))

    /** Drops the card once its lifetime is over. */
    fun tick(nowMs: Long): CardSlot =
        if (card != null && nowMs - card.shownAtMs >= MessageCards.LIFETIME_MS) copy(card = null) else this
}
