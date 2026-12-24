package dev.xgimitv.home.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Posters: downsampled to the card, `RGB_565`, 8 MB in memory and 50 MB on disk. A view asks for one URL; an answer
 * for a view that has moved on is dropped. Loads belong to the page that asked: [cancel] drops them when it is left.
 */
class Posters(context: Context) {
    private val directory = File(context.cacheDir, "posters")
    private val main = Handler(Looper.getMainLooper())
    private val queue = LinkedBlockingQueue<Runnable>()
    private val pool = ThreadPoolExecutor(2, 2, 0, TimeUnit.MILLISECONDS, queue)

    /** Raised on the main thread by [cancel]; a load started before is stale. */
    @Volatile
    private var generation = 0

    /** While a returned-to screen is being drawn, only what is on disk loads. Guards [waiting] too. */
    private var held = false
    private val waiting = ArrayList<Runnable>()
    private val memory = object : LruCache<String, Bitmap>(MEMORY_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    /** [onShown] runs once the image is in the view. */
    fun load(url: String, view: ImageView, width: Int, height: Int, onShown: () -> Unit) {
        view.tag = url
        val cached = memory.get(url)
        view.setImageBitmap(cached)
        if (cached != null) return onShown()
        val asked = generation
        val task = object : Runnable {
            override fun run() {
                if (asked != generation) return
                val target = target(url)
                if (!target.isFile && waits(this)) return
                val file = file(url, target) { asked != generation } ?: return
                // A file that does not decode (cut off by a power loss) is fetched again next time.
                val bitmap = decode(file, width, height) ?: return Unit.also { file.delete() }
                main.post {
                    if (asked != generation) return@post
                    memory.put(url, bitmap)
                    if (view.tag == url) {
                        view.setImageBitmap(bitmap)
                        onShown()
                    }
                }
            }
        }
        pool.execute(task)
    }

    /** Until [release], a poster that is not on disk is not asked for. */
    @Synchronized
    fun hold() {
        held = true
    }

    @Synchronized
    fun release() {
        held = false
        waiting.forEach(pool::execute)
        waiting.clear()
    }

    @Synchronized
    private fun waits(task: Runnable): Boolean {
        if (held) waiting.add(task)
        return held
    }

    /** The page is left: what is queued is forgotten, and what is being fetched stops and is not kept (AC-1). */
    fun cancel() {
        generation++
        queue.clear()
        synchronized(this) { waiting.clear() }
    }

    /** Home shows no posters, so their memory goes back when it is drawn. */
    fun clear() {
        cancel()
        memory.evictAll()
    }

    private fun target(url: String): File = File(
        directory,
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) },
    )

    private fun file(url: String, file: File, cancelled: () -> Boolean): File? {
        if (file.isFile) {
            file.setLastModified(System.currentTimeMillis())
            return file
        }
        val bytes = Web.get(url, MAX_IMAGE_BYTES, cancelled = cancelled).body ?: return null
        return try {
            directory.mkdirs()
            val next = File(directory, "${file.name}.${System.nanoTime()}.tmp")
            next.writeBytes(bytes)
            next.renameTo(file)
            trim()
            file.takeIf { it.isFile }
        } catch (e: IOException) {
            null
        }
    }

    private fun decode(file: File, width: Int, height: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= width && bounds.outHeight / (sample * 2) >= height) sample *= 2
        return BitmapFactory.decodeFile(
            file.path,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            },
        )
    }

    /** Deletes the least recently shown files once the cap is passed. */
    @Synchronized
    private fun trim() {
        val files = directory.listFiles() ?: return
        var total = files.sumOf { it.length() }
        if (total <= DISK_BYTES) return
        for (file in files.sortedBy { it.lastModified() }) {
            total -= file.length()
            file.delete()
            if (total <= DISK_BYTES * 3 / 4) return
        }
    }

    private companion object {
        const val MEMORY_BYTES = 8 * 1024 * 1024
        const val DISK_BYTES = 50L * 1024 * 1024
        const val MAX_IMAGE_BYTES = 1024 * 1024
    }
}
