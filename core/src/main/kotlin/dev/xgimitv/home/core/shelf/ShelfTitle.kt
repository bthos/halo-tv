package dev.xgimitv.home.core.shelf

import kotlinx.serialization.Serializable

enum class TitleSource { TMDB, RTVE }

enum class TitleKind { FILM, SERIES, PROGRAMME, EPISODE }

/** A film, series or programme as the shelf shows it, from either source. */
@Serializable
data class ShelfTitle(
    val source: TitleSource,
    val id: String,
    val kind: TitleKind,
    val name: String,
    val year: Int? = null,
    val posterUrl: String? = null,
    val rating: Double? = null,
    val seasons: Int? = null,
    val ageLabel: String? = null,
    val genres: List<String> = emptyList(),
    val expiring: Boolean = false,
    /** A wide picture of at most 1280 px, for the screensaver. */
    val backdropUrl: String? = null,
) {
    /** `tmdb:movie:<id>`, `tmdb:tv:<id>`, `rtve:pr:<id>` or `rtve:v:<id>`. */
    val key: String
        get() = when (source) {
            TitleSource.TMDB -> if (kind == TitleKind.SERIES) "tmdb:tv:$id" else "tmdb:movie:$id"
            TitleSource.RTVE -> if (kind == TitleKind.EPISODE) "rtve:v:$id" else "rtve:pr:$id"
        }
}
