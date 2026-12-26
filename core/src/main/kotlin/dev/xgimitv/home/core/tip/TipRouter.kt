package dev.xgimitv.home.core.tip

import dev.xgimitv.home.core.ha.HaKind
import dev.xgimitv.home.core.launch.LaunchAction
import dev.xgimitv.home.core.rank.LaunchEvent
import dev.xgimitv.home.core.rtve.RtveLinks
import dev.xgimitv.home.core.shelf.ChannelLaunch
import dev.xgimitv.home.core.text.RuText
import java.time.Instant

/**
 * The only "intelligence" on the device: a deterministic ladder, no model, no network (C4).
 * Valid pushed card, then an input that just woke, then paused media, then the channel watched at this time, then usage
 * evidence, then a listed title that is leaving RTVE, then the last app, and only when none of those applies a first
 * step. For RTVE Play the last opened title is named instead of the app. Every proposal prints its evidence (UX-R4). An app the user just closed is
 * not proposed again; what they paused there is, because continuing it is the point.
 */
object TipRouter {
    const val KICKER_NOW = "Предложение на сейчас"
    const val KICKER_HA = "Предложение от Home Assistant"
    const val KICKER_LAST = "Последнее"
    const val ACTION_OPEN = "OK, открыть"
    const val ACTION_RUN = "OK, запустить"
    const val ACTION_RESUME = "OK, продолжить"
    const val KICKER_PAUSED = "Продолжить"
    const val KICKER_FIRST = "Первый шаг"
    const val TITLE_FIRST = "Выберите приложение"
    const val RECEIPT_FIRST = "открытое займёт место в доке"
    const val KICKER_ON_AIR = "Сейчас в эфире"
    const val KICKER_LISTED = "Из вашего списка"
    private const val FIRST_KEY = "first-step"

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
        return cardTip(ctx, env) ?: inputTip(ctx) ?: pausedTip(ctx, env) ?: channelTip(ctx, env)
            ?: usageTip(ctx, env)?.let { named(it, ctx, env) } ?: leavingTip(ctx, env)
            ?: lastAppTip(ctx, env)?.let { named(it, ctx, env) } ?: firstStepTip(ctx, env)
    }

    // ---- pushed cards ----

    private fun cardTip(ctx: TipContext, env: TipEnv): Tip? {
        val card = ctx.cards
            .filter { it.validFromMs <= ctx.nowMs && ctx.nowMs < it.validUntilMs }
            .filter { !dismissed(ctx, "card:${it.id}") && actionIsUsable(it.action, ctx, env) }
            .sortedWith(compareByDescending<IntentCard> { it.priority }.thenByDescending { it.validFromMs }.thenBy { it.id })
            .firstOrNull() ?: return null
        val tileId = (card.action as? CardAction.HaTile)?.tileId
        // What OK will open is named by the owner's tile, whatever the card calls itself: in the button for a tile
        // that only runs, else ahead of the title, where a long title cannot cut it off.
        val name = tileId?.let { env.tileNames[it] }
        val runs = tileId != null && HaKind.of(tileId)?.runs == true
        return Tip(
            kind = TipKind.CARD,
            kicker = if (card.fromHa) KICKER_HA else KICKER_NOW,
            title = if (name == null || runs) card.title else "$name · ${card.title}",
            receipt = card.reason,
            actionLabel = when {
                tileId == null -> ACTION_OPEN
                name != null && runs -> "$ACTION_RUN «$name»"
                else -> ACTION_RUN
            },
            action = card.action,
            needsConfirm = tileId != null,
            key = "card:${card.id}",
            fromHa = card.fromHa,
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

    // ---- paused media ----

    private fun pausedTip(ctx: TipContext, env: TipEnv): Tip? {
        val media = ctx.paused.firstOrNull {
            it.packageName in env.installed && it.packageName !in env.excluded && !dismissed(ctx, "media:${it.packageName}")
        } ?: return null
        val app = env.installed.getValue(media.packageName)
        return Tip(
            kind = TipKind.PAUSED_MEDIA,
            kicker = KICKER_PAUSED,
            title = media.title?.takeIf { it.isNotBlank() } ?: app,
            receipt = "на паузе в $app",
            actionLabel = ACTION_RESUME,
            action = TipAction.Resume(media.packageName),
            needsConfirm = false,
            key = "media:${media.packageName}",
        )
    }

    // ---- the channel watched at this time (P-1) ----

    private fun channelTip(ctx: TipContext, env: TipEnv): Tip? {
        if (!rtveUsable(env)) return null
        val (launches, days) = ctx.shelf.channelLaunches
            .groupBy { it.idAsset }
            .filterKeys { "channel:$it" != ctx.shelf.justClosedKey && !dismissed(ctx, "channel:$it") }
            .values
            .map { launches -> launches to evidenceDays(launches.map { it.atMs }, ctx.nowMs) }
            .sortedWith(compareByDescending<Pair<List<ChannelLaunch>, Int>> { it.second }.thenBy { it.first.first().idAsset })
            .firstOrNull() ?: return null
        if (days < EVIDENCE_DAYS) return null
        val channel = launches.maxBy { it.atMs }
        val link = RtveLinks.channel(channel.idAsset) ?: return null
        // A programme is named only while the cached schedule still says it is on.
        val on = ctx.shelf.nowPlaying[channel.idAsset]?.takeIf { ctx.nowMs >= it.startMs && ctx.nowMs < it.endMs }
        val receipt = evidence(days, ctx)
        return Tip(
            kind = TipKind.CHANNEL_NOW,
            kicker = KICKER_ON_AIR,
            title = if (on == null) channel.name else "${channel.name} · ${on.title}",
            receipt = if (on == null) receipt else "$receipt · идёт до ${RuText.clock(on.endMs, ctx.zone)}",
            actionLabel = ACTION_OPEN,
            action = TipAction.Open(link),
            needsConfirm = false,
            key = "channel:${channel.idAsset}",
        )
    }

    private fun rtveUsable(env: TipEnv): Boolean = RtveLinks.PACKAGE in env.installed && RtveLinks.PACKAGE !in env.excluded

    // ---- leaving RTVE (P-2) ----

    private fun leavingTip(ctx: TipContext, env: TipEnv): Tip? {
        if (!rtveUsable(env)) return null
        for (title in ctx.shelf.leaving) {
            val key = Leaving.key(title.id)
            if (key == ctx.shelf.justClosedKey || dismissed(ctx, key)) continue
            if ((ctx.shelf.backCounts[key] ?: 0) >= Leaving.MAX_BACKS) continue
            val link = RtveLinks.programme(title.id) ?: continue
            return Tip(
                kind = TipKind.LEAVING,
                kicker = KICKER_LISTED,
                title = title.name,
                receipt = "в списке с ${RuText.dayOfMonth(title.addedAtMs, ctx.zone)} · RTVE: последняя возможность",
                actionLabel = ACTION_OPEN,
                action = TipAction.Open(link),
                needsConfirm = false,
                key = key,
            )
        }
        return null
    }

    // ---- a title instead of RTVE Play (P-3) ----

    /** Rewords an app proposal for RTVE Play into the last title opened there; the proposal keeps its key and kind. */
    private fun named(tip: Tip, ctx: TipContext, env: TipEnv): Tip {
        if (tip.key != "app:${RtveLinks.PACKAGE}") return tip
        val last = ctx.shelf.lastTitle?.takeIf { it.openedWith == RtveLinks.PACKAGE && it.title.name.isNotEmpty() } ?: return tip
        if ("title:${last.title.key}" == ctx.shelf.justClosedKey) return tip
        val link = RtveLinks.of(last.title) ?: return tip
        return tip.copy(
            kicker = KICKER_LAST,
            title = last.title.name,
            receipt = "открывали ${RuText.whenOpened(last.atMs, ctx.nowMs, ctx.zone)} в ${env.installed.getValue(RtveLinks.PACKAGE)}",
            action = TipAction.Open(link),
        )
    }

    // ---- usage evidence ----

    private fun usageTip(ctx: TipContext, env: TipEnv): Tip? {
        val best = ctx.events
            .groupBy { it.packageName }
            .filterKeys { eligible(it, ctx, env) }
            .mapValues { (_, events) -> evidenceDays(events.map { it.atMs }, ctx.nowMs) }
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .firstOrNull() ?: return null
        if (best.value < EVIDENCE_DAYS) return null
        val pkg = best.key
        return Tip(
            kind = TipKind.RESUME_APP,
            kicker = KICKER_NOW,
            title = "Продолжить ${env.installed.getValue(pkg)}",
            receipt = "${evidence(best.value, ctx)} в это время",
            actionLabel = ACTION_OPEN,
            action = CardAction.Launch(LaunchAction.App(pkg)),
            needsConfirm = false,
            key = "app:$pkg",
        )
    }

    /** Distinct days k in 1..7 with a launch within an hour of `now - k days`. Rolling 24 h steps, so no time-zone rules are involved. */
    private fun evidenceDays(launchedAtMs: List<Long>, nowMs: Long): Int =
        launchedAtMs.mapNotNull { atMs ->
            val ageMs = nowMs - atMs
            val day = Math.floorDiv(ageMs + DAY_MS / 2, DAY_MS)
            day.takeIf { it in 1..LOOKBACK_DAYS && kotlin.math.abs(ageMs - it * DAY_MS) <= HOUR_MS }
        }.toSet().size

    /** `4 из последних 7 вечеров`, or `дней` before the evening. */
    private fun evidence(days: Int, ctx: TipContext): String {
        val hour = Instant.ofEpochMilli(ctx.nowMs).atZone(ctx.zone).hour
        val part = if (hour >= EVENING_FROM_HOUR) "вечеров" else "дней"
        return "$days из последних $LOOKBACK_DAYS $part"
    }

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

    // ---- first step ----

    /** "не сейчас" on anything within the day leaves the clock card instead: the user asked for no proposal. */
    private fun firstStepTip(ctx: TipContext, env: TipEnv): Tip? {
        if (ctx.dismissals.any { ctx.nowMs - it.atMs < DISMISS_WINDOW_MS }) return null
        return Tip(
            kind = TipKind.FIRST_STEP,
            kicker = KICKER_FIRST,
            title = TITLE_FIRST,
            receipt = if (env.dockHasRoom) RECEIPT_FIRST else "",
            actionLabel = ACTION_OPEN,
            action = TipAction.ChooseApp,
            needsConfirm = false,
            key = FIRST_KEY,
        )
    }

    // ---- shared ----

    /** Installed, not hidden, not the launcher, not the app just closed, not dismissed within a day. */
    private fun eligible(pkg: String, ctx: TipContext, env: TipEnv): Boolean =
        pkg in env.installed && pkg !in env.excluded && pkg != ctx.justClosed && !dismissed(ctx, "app:$pkg")

    private fun dismissed(ctx: TipContext, key: String): Boolean =
        ctx.dismissals.any { it.key == key && ctx.nowMs - it.atMs < DISMISS_WINDOW_MS }
}
