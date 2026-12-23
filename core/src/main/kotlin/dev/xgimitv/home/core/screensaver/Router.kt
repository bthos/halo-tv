package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.text.RuText
import java.time.ZoneId

/** Everything the choice of scene depends on. [broken] failed in this run; [ready] are the clips on the device. */
data class SceneContext(
    val nowMs: Long,
    val zone: ZoneId,
    val settings: ScreensaverSettings,
    val context: ContextPick? = null,
    val music: MusicState = MusicState(),
    val broken: Set<SceneId> = emptySet(),
    val ready: Set<SceneId> = emptySet(),
    /** The day part to choose for instead of the clock's: a preview of another hour, or a scene still behind it. */
    val forcedPart: DayPart? = null,
)

enum class ClockSpot { CENTER, TOP_RIGHT }

/**
 * What to draw now. [clock] null is no clock. [reason] is the line that says why «Авто» chose, null when the user
 * chose. [fallback]: the scene's clip is not on the device, so the drawn gradient stands in.
 */
data class ScenePlan(
    val scene: SceneId,
    val part: DayPart,
    val cap: Float,
    val clock: ClockSpot?,
    val reason: String?,
    val fallback: Boolean,
)

/** The one choice of scene: the same inputs give the same plan. */
object SceneRouter {
    private val CLIP_SCENES = setOf(SceneId.FIRE, SceneId.SOFT_LIGHT)

    fun route(ctx: SceneContext): ScenePlan {
        val settings = ctx.settings
        val part = ctx.forcedPart ?: DayParts.at(ctx.nowMs, ctx.zone, settings.schedule)
        val music = ctx.music.active(ctx.nowMs)
        val pinned = settings.pinned
        val title = ctx.context?.title
        val wanted = when {
            music -> SceneId.MUSIC
            pinned == SceneId.CONTEXT -> if (title != null) SceneId.CONTEXT else mood(part)
            pinned != null -> pinned
            part == DayPart.NIGHT -> SceneId.STARS
            title != null -> SceneId.CONTEXT
            else -> mood(part)
        }
        val scene = if (wanted in ctx.broken) SceneId.PLAIN_CLOCK else wanted
        val clockOn = scene == SceneId.PLAIN_CLOCK || when (settings.clock) {
            ClockMode.ALWAYS -> true
            ClockMode.NEVER -> false
            ClockMode.NIGHT -> part == DayPart.NIGHT
        }
        val clock = when {
            !clockOn -> null
            scene == SceneId.PLAIN_CLOCK || scene == SceneId.STARS -> ClockSpot.CENTER
            else -> ClockSpot.TOP_RIGHT
        }
        val reason = when {
            scene == SceneId.PLAIN_CLOCK -> null
            music -> "Авто · играет музыка"
            pinned != null -> null
            else -> reason(ctx, part, scene)
        }
        return ScenePlan(
            scene = scene,
            part = part,
            cap = Brightness.cap(part, settings),
            clock = clock,
            reason = reason,
            fallback = scene in CLIP_SCENES && scene !in ctx.ready,
        )
    }

    /** The scene of the day part when nothing else claims the wall. */
    fun mood(part: DayPart): SceneId = when (part) {
        DayPart.MORNING, DayPart.DAY -> SceneId.SOFT_LIGHT
        DayPart.EVENING -> SceneId.FIRE
        DayPart.NIGHT -> SceneId.STARS
    }

    private fun reason(ctx: SceneContext, part: DayPart, scene: SceneId): String {
        val pick = ctx.context
        val schedule = ctx.settings.schedule
        fun window(name: String, from: Int, to: Int) =
            "Авто · $name, ${SettingsCodec.timeText(from)}-${SettingsCodec.timeText(to)}"
        if (part == DayPart.NIGHT) return window("ночь", schedule.nightStartMin, schedule.nightEndMin)
        if (pick != null) {
            val at = RuText.whenOpened(pick.atMs, ctx.nowMs, ctx.zone)
            val title = pick.title
            if (scene == SceneId.CONTEXT && title != null) return "Авто · вы смотрели «${title.name}» $at"
            if (title == null) return "Авто · открывали ${pick.appName} $at"
        }
        return when (part) {
            DayPart.MORNING -> window("утро", schedule.nightEndMin, DayParts.DAY_FROM_MIN)
            DayPart.DAY -> window("день", DayParts.DAY_FROM_MIN, DayParts.EVENING_FROM_MIN)
            else -> window("вечер", DayParts.EVENING_FROM_MIN, schedule.nightStartMin)
        }
    }
}
