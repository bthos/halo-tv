package dev.xgimitv.home.core.shelf

/** An `ACTION_VIEW` the shelf can start: [packageName] null leaves the choice of app to the system. */
data class ShelfLink(val uri: String, val packageName: String?, val activity: String? = null, val mimeType: String? = null)

object ShelfLinks {
    const val YOUTUBE_PACKAGE = "com.google.android.youtube.tv"
    private val VIDEO_KEY = Regex("[A-Za-z0-9_-]+")

    /** The trailer in the YouTube TV app. */
    fun trailer(key: String): ShelfLink? =
        if (VIDEO_KEY.matches(key)) ShelfLink("https://www.youtube.com/watch?v=$key", YOUTUBE_PACKAGE) else null
}
