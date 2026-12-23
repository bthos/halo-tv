package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.message.LiveCard
import dev.xgimitv.home.core.message.LogEntry
import dev.xgimitv.home.core.message.Message
import dev.xgimitv.home.core.message.MessageCards
import dev.xgimitv.home.core.message.NotificationLog
import dev.xgimitv.home.core.text.RuText
import dev.xgimitv.home.core.tip.TipAction
import dev.xgimitv.home.core.tip.TipContext
import dev.xgimitv.home.core.tip.TipEnv
import dev.xgimitv.home.core.tip.TipRouter
import java.time.ZoneId

/** A card on the wall. It is text only: a key only wakes, and Home then offers the same thing. */
data class WallCard(val kicker: String, val title: String, val reason: String)

/** The card the wall may show: the Tip Home would have, when it has evidence to print. */
object CardSelector {
    fun card(tip: TipContext, env: TipEnv, part: DayPart, music: Boolean, settings: ScreensaverSettings): WallCard? {
        if (part == DayPart.NIGHT && !settings.cardsAtNight) return null
        if (music && !settings.cardsWithMusic) return null
        val proposal = TipRouter.route(tip, env) ?: return null
        // The first step claims nothing about the user.
        if (proposal.action == TipAction.ChooseApp || proposal.receipt.isEmpty()) return null
        return WallCard(proposal.kicker, proposal.title, proposal.receipt)
    }
}

/** How the display can be turned off here: not at all, through XGIMI's power menu, or by the app in one step. */
enum class OffPath { NONE, POWER_MENU, DIRECT }

/** The three wordings of the offer; [AUTO] switches off by itself unless a key is pressed. */
enum class PromptVariant { DIRECT, POWER_MENU, AUTO }

sealed interface Notice {
    data class Card(val card: WallCard) : Notice

    data class Msg(val card: LiveCard) : Notice

    data class Prompt(val variant: PromptVariant) : Notice
}

data class NoticeTiming(
    val firstCardMs: Long = 10_000,
    val cardMs: Long = 20_000,
    val cardEveryMs: Long = 5 * 60_000,
    val promptMs: Long = 15_000,
) {
    companion object {
        /** «Показать сейчас» runs the card three times faster. */
        val PREVIEW = NoticeTiming(firstCardMs = 3_000, cardMs = 6_000, cardEveryMs = 90_000)
    }
}

/**
 * The one notice slot of a run: the display-off offer before a message before a card, the others wait. Immutable:
 * every change returns a new board. [screenOff] becomes true when the display is to be turned off now.
 */
data class NoticeBoard(
    val startMs: Long,
    val zone: ZoneId,
    val timing: NoticeTiming = NoticeTiming(),
    val log: NotificationLog = NotificationLog(),
    val notice: Notice? = null,
    val screenOff: Boolean = false,
    private val waiting: LiveCard? = null,
    private val cardAtMs: Long? = null,
    private val offer: Offer = Offer.NOT_YET,
    private val offeredAtMs: Long = 0,
) {
    enum class Offer { NOT_YET, UP, DONE }

    /** A message arrived: it is logged now and drawn when the slot is free; a newer one replaces an older one. */
    fun message(message: Message, nowMs: Long, settings: ScreensaverSettings): NoticeBoard {
        val logged = log.add(LogEntry(nowMs, message.source, message.text))
        if (!settings.messages) return copy(log = logged)
        val card = LiveCard(message.source, message.text, "Сообщение · ${RuText.clock(nowMs, zone)}", shownAtMs = nowMs)
        return copy(log = logged, waiting = card)
    }

    /** BACK on the offer, or its action: it does not return in this run. */
    fun dismissPrompt(): NoticeBoard = copy(offer = Offer.DONE, notice = notice.takeUnless { it is Notice.Prompt })

    /** [card] is what [CardSelector] allows now. */
    fun tick(nowMs: Long, card: WallCard?, music: MusicState, settings: ScreensaverSettings, path: OffPath): NoticeBoard {
        var offerNext = offer
        var offeredAt = offeredAtMs
        var off = screenOff
        val auto = settings.screenOff == ScreenOffMode.AUTO && path == OffPath.DIRECT
        if (offerNext != Offer.DONE) {
            if (!music.active(nowMs) || music.paused || settings.screenOff == ScreenOffMode.NEVER || path == OffPath.NONE) {
                if (offerNext == Offer.UP) offerNext = Offer.DONE
            } else {
                val wait = maxOf(settings.promptDelaySec * 1000L, MIN_PROMPT_DELAY_MS)
                val due = maxOf(music.sinceMs, startMs) + wait
                // By itself: the display goes off at the due time and the notice is up just before it.
                if (offerNext == Offer.NOT_YET && nowMs >= if (auto) due - timing.promptMs else due) {
                    offerNext = Offer.UP
                    offeredAt = nowMs
                }
                if (offerNext == Offer.UP) {
                    if (auto && nowMs >= due) {
                        off = true
                        offerNext = Offer.DONE
                    } else if (!auto && nowMs - offeredAt >= timing.promptMs) {
                        offerNext = Offer.DONE
                    }
                }
            }
        }

        var nextWaiting = waiting
        var cardAt = cardAtMs
        val next: Notice? = if (offerNext == Offer.UP) {
            Notice.Prompt(
                when {
                    auto -> PromptVariant.AUTO
                    path == OffPath.DIRECT -> PromptVariant.DIRECT
                    else -> PromptVariant.POWER_MENU
                },
            )
        } else if (nextWaiting != null) {
            val drawn = nextWaiting.copy(shownAtMs = nowMs)
            nextWaiting = null
            Notice.Msg(drawn)
        } else if (notice is Notice.Msg && nowMs - notice.card.shownAtMs < MessageCards.LIFETIME_MS) {
            notice
        } else if (card == null) {
            null
        } else if (notice is Notice.Card && cardAt != null && nowMs - cardAt < timing.cardMs) {
            Notice.Card(card)
        } else if (if (cardAt == null) nowMs - startMs >= timing.firstCardMs else nowMs - cardAt >= timing.cardEveryMs) {
            cardAt = nowMs
            Notice.Card(card)
        } else {
            null
        }
        return copy(notice = next, screenOff = off, waiting = nextWaiting, cardAtMs = cardAt, offer = offerNext, offeredAtMs = offeredAt)
    }

    private companion object {
        const val MIN_PROMPT_DELAY_MS = 10_000L
    }
}
