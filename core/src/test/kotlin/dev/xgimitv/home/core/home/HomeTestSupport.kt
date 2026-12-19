package dev.xgimitv.home.core.home

import dev.xgimitv.home.core.config.ConfigParser
import dev.xgimitv.home.core.config.ConfigResult
import dev.xgimitv.home.core.launch.LaunchAction
import dev.xgimitv.home.core.status.ChipId
import dev.xgimitv.home.core.status.ChipTarget
import dev.xgimitv.home.core.status.ChipTone
import dev.xgimitv.home.core.status.StatusChip
import dev.xgimitv.home.core.tip.CardAction
import dev.xgimitv.home.core.tip.Tip
import dev.xgimitv.home.core.tip.TipKind

fun cfg(json: String = """{"schema":1}""") = (ConfigParser.parse(json) as ConfigResult.Valid).config

fun fakeTip() = Tip(
    kind = TipKind.RESUME_APP,
    kicker = "Предложение на сейчас",
    title = "Продолжить Plex",
    receipt = "6 из последних 7 вечеров в это время",
    actionLabel = "OK, открыть",
    action = CardAction.Launch(LaunchAction.App("com.plexapp.android")),
    needsConfirm = false,
    key = "app:com.plexapp.android",
)

fun fakeChip(i: Int) = StatusChip(ChipId.entries[i], "chip $i", ChipTone.WARN, ChipTarget.NONE)

fun roomTile(i: Int) = HaTileItem("ha:r$i", "R$i", "r$i", confirm = false, status = TileStatus(TileState.OFF, "выключено"))

fun contentTile(i: Int) = ContentItem("content:c$i", "C$i", ContentKind.CONTINUE, "", setup = false)

fun appTile(i: Int) = AppItem("app:p$i", "P$i", "p$i")

/** A hand-sized model: [strip] chips, [room] and [content] tiles, [dock] app tiles. Sizes are what the focus rules see. */
fun model(
    tip: Tip? = fakeTip(),
    tipHidden: Boolean = false,
    strip: Int = 2,
    room: Int = 3,
    content: Int = 4,
    dock: Int = 6,
) = HomeModel(
    tip = tip,
    tipHidden = tipHidden,
    strip = (0 until strip).map(::fakeChip),
    room = (1..room).map(::roomTile),
    content = (1..content).map(::contentTile),
    dock = (1..dock).map(::appTile),
)
