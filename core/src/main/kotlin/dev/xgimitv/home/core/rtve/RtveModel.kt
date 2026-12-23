package dev.xgimitv.home.core.rtve

import dev.xgimitv.home.core.shelf.ShelfTitle

data class Programme(val title: String, val startMs: Long, val endMs: Long)

/** A live channel with what RTVE says is on; [idAsset] is what the channel link takes. */
data class LiveChannel(
    val abbr: String,
    val name: String,
    val logoUrl: String?,
    val idAsset: String,
    val now: Programme?,
    val next: Programme?,
)

data class CatalogueRow(val title: String, val url: String)

/** One shelf row made of catalogue collections. */
data class RowPick(val label: String, val urls: List<String>, val expiring: Boolean)

data class SearchPage(val titles: List<ShelfTitle>, val hasMore: Boolean)

/** What to show for a channel at a moment: cached data past its end is never shown as current (AC-20). */
sealed interface LiveView {
    data class OnAir(val title: String, val endMs: Long, val progress: Float, val next: Programme?) : LiveView

    data class MayHaveChanged(val lastTitle: String) : LiveView

    data object Unknown : LiveView

    companion object {
        fun of(channel: LiveChannel, nowMs: Long): LiveView {
            val now = channel.now
            if (now != null && nowMs < now.endMs) return onAir(now, nowMs, channel.next)
            val next = channel.next
            if (next != null && nowMs >= next.startMs && nowMs < next.endMs) return onAir(next, nowMs, null)
            return if (now != null) MayHaveChanged(now.title) else Unknown
        }

        private fun onAir(p: Programme, nowMs: Long, next: Programme?): OnAir {
            val progress = if (p.endMs > p.startMs) (nowMs - p.startMs).toFloat() / (p.endMs - p.startMs) else 0f
            return OnAir(p.title, p.endMs, progress.coerceIn(0f, 1f), next)
        }
    }
}
