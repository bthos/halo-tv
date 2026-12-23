package dev.xgimitv.home.data

import dev.xgimitv.home.HaloApp
import dev.xgimitv.home.core.tip.IntentCard
import dev.xgimitv.home.core.tip.PausedMedia
import dev.xgimitv.home.core.tip.TipContext
import java.time.ZoneId

/** The facts of one Tip run, from local data only: Home and the screensaver read the same ones. */
fun HaloApp.tipContext(
    nowMs: Long,
    cards: List<IntentCard>,
    paused: List<PausedMedia>,
    justClosed: String? = null,
    justClosedKey: String? = null,
): TipContext = TipContext(
    nowMs = nowMs,
    zone = ZoneId.systemDefault(),
    suggestionsEnabled = store.suggestions,
    events = store.events,
    inputWake = inputs.lastWake,
    dismissals = store.dismissals,
    justClosed = justClosed,
    cards = cards,
    paused = paused,
    shelf = shelf.facts(justClosedKey, nowMs),
)
