package dev.xgimitv.home.core.tip

import dev.xgimitv.home.core.launch.LaunchAction
import dev.xgimitv.home.core.rank.LaunchEvent
import dev.xgimitv.home.core.text.RuText
import java.time.Instant

/**
 * The only "intelligence" on the device: a deterministic ladder, no model, no network (C4).
 * Valid pushed card, then an input that just woke, then usage evidence, then the last app, then nothing.
 * Every proposal prints its evidence (UX-R4); an app the user just closed is never proposed.
 */
object TipRouter {
    const val KICKER_NOW = "Предложение на сейчас"
    const val KICKER_LAST = "Последнее"
    const val ACTION_OPEN = "OK, открыть"
    const val ACTION_RUN = "OK, запустить"

    /** An input that woke longer ago than this is not news. */
    const val WAKE_WINDOW_MS = 60_000L

    /** "не сейчас" hides the same proposal for this long (D-A5). */
    const val DISMISS_WINDOW_MS = 24L * 60 * 60 * 1000

    /** Evidence: distinct days, of the last 7, on which the app launched within an hour of now. Fewer than this and no count is claimed. */
    const val EVIDENCE_DAYS = 3
    private const val LOOKBACK_DAYS = 7
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val HOUR_MS = 60L * 60 * 1000
    private const val EVENING_FROM_HOUR = 18

    fun route(ctx: TipContext, env: TipEnv): Tip? {
        if (!ctx.suggestionsEnabled) return null
        return cardTip(ctx, env) ?: inputTip(ctx) ?: usageTip(ctx, env) ?: lastAppTip(ctx, env)
    }

    // ---- pushed cards ----

    private fun cardTip(ctx: TipContext, env: TipEnv): Tip? {
        val card = ctx.cards
            .filter { it.validFromMs <= ctx.nowMs && ctx.nowMs < it.validUntilMs }
            .filter { !dismissed(ctx, "card:${it.id}") && actionIsUsable(it.action, ctx, env) }
            .sortedWith(compareByDescending<IntentCard> { it.priority }.thenByDescending { it.validFromMs }.thenBy { it.id })
            .firstOrNull() ?: return null
        val acts = card.action is CardAction.HaTile
        return Tip(
            kind = TipKind.CARD,
            kicker = KICKER_NOW,
            title = card.title,
            receipt = card.reason,
            actionLabel = if (acts) ACTION_RUN else ACTION_OPEN,
            action = card.action,
            needsConfirm = acts,
            key = "card:${card.id}",
        )
    }

    private fun actionIsUsable(action: CardAction, ctx: TipContext, env: TipEnv): Boolean = when (action) {
        is CardAction.HaTile -> action.tileId in env.knownTileIds
        is CardAction.Launch -> when (val a = action.action) {
            is LaunchAction.App -> eligible(a.packageName, ctx, env)
            is LaunchAction.Input, is LaunchAction.Uri -> true
        }
    }

    // ---- input woke ----

    private fun inputTip(ctx: TipContext): Tip? {
        val wake = ctx.inputWake ?: return null
        val ageMs = ctx.nowMs - wake.atMs
        if (ageMs > WAKE_WINDOW_MS) return null
        val input = LaunchAction.parse("input:${wake.source}") as? LaunchAction.Input ?: return null
        return Tip(
            kind = TipKind.INPUT_WOKE,
            kicker = KICKER_NOW,
            title = "Открыть ${input.label}",
            receipt = "${input.label} включился ${RuText.secondsAgo((ageMs / 1000).toInt())}",
            actionLabel = ACTION_OPEN,
            action = CardAction.Launch(input),
            needsConfirm = false,
            key = "input:${input.name}",
        )
    }

    // ---- usage evidence ----

    private fun usageTip(ctx: TipContext, env: TipEnv): Tip? {
        val best = ctx.events
            .groupBy { it.packageName }
            .filterKeys { eligible(it, ctx, env) }
            .mapValues { (_, events) -> evidenceDays(events, ctx.nowMs) }
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .firstOrNull() ?: return null
        if (best.value < EVIDENCE_DAYS) return null
        val hour = Instant.ofEpochMilli(ctx.nowMs).atZone(ctx.zone).hour
        val part = if (hour >= EVENING_FROM_HOUR) "вечеров" else "дней"
        val pkg = best.key
        return Tip(
            kind = TipKind.RESUME_APP,
            kicker = KICKER_NOW,
            title = "Продолжить ${env.installed.getValue(pkg)}",
            receipt = "${best.value} из последних $LOOKBACK_DAYS $part в это время",
            actionLabel = ACTION_OPEN,
            action = CardAction.Launch(LaunchAction.App(pkg)),
            needsConfirm = false,
            key = "app:$pkg",
        )
    }

    /** Distinct days k in 1..7 with a launch within an hour of `now - k days`. Rolling 24 h steps, so no time-zone rules are involved. */
    private fun evidenceDays(events: List<LaunchEvent>, nowMs: Long): Int =
        events.mapNotNull { e ->
            val ageMs = nowMs - e.atMs
            val day = Math.floorDiv(ageMs + DAY_MS / 2, DAY_MS)
            day.takeIf { it in 1..LOOKBACK_DAYS && kotlin.math.abs(ageMs - it * DAY_MS) <= HOUR_MS }
        }.toSet().size

    // ---- last app ----

    private fun lastAppTip(ctx: TipContext, env: TipEnv): Tip? {
        val last = ctx.events
            .filter { eligible(it.packageName, ctx, env) }
            .maxWithOrNull(compareBy<LaunchEvent> { it.atMs }.thenByDescending { it.packageName })
            ?: return null
        return Tip(
            kind = TipKind.LAST_APP,
            kicker = KICKER_LAST,
            title = env.installed.getValue(last.packageName),
            receipt = "открыто ${RuText.whenOpened(last.atMs, ctx.nowMs, ctx.zone)}",
            actionLabel = ACTION_OPEN,
            action = CardAction.Launch(LaunchAction.App(last.packageName)),
            needsConfirm = false,
            key = "app:${last.packageName}",
        )
    }

    // ---- shared ----

    /** Installed, not hidden, not the launcher, not the app just closed, not dismissed within a day. */
    private fun eligible(pkg: String, ctx: TipContext, env: TipEnv): Boolean =
        pkg in env.installed && pkg !in env.excluded && pkg != ctx.justClosed && !dismissed(ctx, "app:$pkg")

    private fun dismissed(ctx: TipContext, key: String): Boolean =
        ctx.dismissals.any { it.key == key && ctx.nowMs - it.atMs < DISMISS_WINDOW_MS }
}
