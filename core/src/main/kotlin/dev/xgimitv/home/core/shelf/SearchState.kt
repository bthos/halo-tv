package dev.xgimitv.home.core.shelf

import kotlinx.serialization.Serializable

/** A search the user submitted; it outlives the page, so BACK from a card returns to the results. */
@Serializable
class SearchState(val query: String) {
    var titles: List<ShelfTitle> = emptyList()
    var shown = 0
    var page = 0
    var hasMore = false
    var loading = true
    var failed = false

    companion object {
        const val STEP = 5
    }
}
