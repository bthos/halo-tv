package dev.xgimitv.home.saver

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LightingColorFilter
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.xgimitv.home.R
import dev.xgimitv.home.core.screensaver.Brightness
import dev.xgimitv.home.core.screensaver.FallbackDrift
import dev.xgimitv.home.core.screensaver.Fades
import dev.xgimitv.home.core.screensaver.KenBurns
import dev.xgimitv.home.core.screensaver.KenBurnsFrame
import dev.xgimitv.home.core.screensaver.Look
import dev.xgimitv.home.core.screensaver.LyricsView
import dev.xgimitv.home.core.screensaver.Offset
import dev.xgimitv.home.core.screensaver.SessionTrack
import dev.xgimitv.home.ui.Ui
import dev.xgimitv.home.ui.Weight
import java.io.File
import java.io.IOException
import java.util.concurrent.Executor
import kotlin.math.max
import kotlin.math.roundToInt

/** One scene on the wall. The engine gives it the look of the moment and disposes it once it has faded out. */
internal abstract class Scene {
    abstract val view: View

    abstract fun look(look: Look)

    open fun dispose() = Unit
}

/** Multiplies every encoded value by [cap]: the same meaning the cap has for drawn colours. */
private fun capFilter(cap: Float): LightingColorFilter {
    val v = Brightness.maxChannel(cap.coerceIn(0f, 1f))
    return LightingColorFilter(Color.rgb(v, v, v), 0)
}

private fun shadeColor(cap: Float): Int = Color.argb(((1 - cap.coerceIn(0f, 1f)) * 255).roundToInt(), 0, 0, 0)

/** Black: under the plain clock of the fallback scene (AC-17). */
internal class PlainScene(context: Context) : Scene() {
    override val view = View(context).apply { setBackgroundColor(Color.BLACK) }

    override fun look(look: Look) = Unit
}

/** The day part's two colours, the bright one going slowly round: no flames or leaves are imitated. */
internal class GradientView(context: Context, private val animate: Boolean, private val seed: Int) : View(context) {
    private val paint = Paint().apply { isDither = true }
    private val offset = Offset()
    private val startMs = SystemClock.uptimeMillis()
    private var look: Look? = null

    fun look(next: Look) {
        if (next == look) return
        look = next
        paint.shader = null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val now = look ?: return
        if (paint.shader == null) {
            paint.shader = RadialGradient(
                0f, 0f, width * 0.7f,
                Brightness.dim(now.top, now.cap), Brightness.dim(now.bottom, now.cap),
                Shader.TileMode.CLAMP,
            )
        }
        if (animate) FallbackDrift.at((SystemClock.uptimeMillis() - startMs) / 1000.0, seed, offset)
        val scale = width / 1920f
        val x = width / 2f + offset.x * scale
        val y = height / 2f + offset.y * scale
        canvas.save()
        canvas.translate(x, y)
        canvas.drawRect(-x, -y, width - x, height - y, paint)
        canvas.restore()
        if (animate) postInvalidateDelayed(FRAME_MS)
    }

    private companion object {
        const val FRAME_MS = 50L
    }
}

internal class GradientScene(context: Context, animate: Boolean, seed: Int) : Scene() {
    override val view = GradientView(context, animate, seed)

    override fun look(look: Look) = view.look(look)
}

/**
 * A downloaded clip, muted and looped by the platform player. The gradient covers it until the first frame is there;
 * a file that does not play is reported once through [onBroken].
 */
internal class ClipScene(
    context: Context,
    animate: Boolean,
    seed: Int,
    private val file: File,
    private val onBroken: () -> Unit,
) : Scene(), TextureView.SurfaceTextureListener {
    private val texture = TextureView(context)
    private val shade = View(context)
    private val cover = GradientView(context, animate, seed)
    private val reveal = Fade(cover)
    private var player: MediaPlayer? = null
    private var surface: Surface? = null

    override val view = FrameLayout(context).apply {
        addView(texture)
        addView(shade)
        addView(cover)
    }

    init {
        texture.surfaceTextureListener = this
    }

    override fun look(look: Look) {
        cover.look(look)
        shade.setBackgroundColor(shadeColor(look.cap))
    }

    override fun dispose() {
        reveal.cancel()
        release()
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        val target = Surface(st)
        surface = target
        try {
            player = MediaPlayer().apply {
                setDataSource(file.path)
                setSurface(target)
                setVolume(0f, 0f)
                isLooping = true
                setOnPreparedListener { it.start() }
                setOnInfoListener { _, what, _ ->
                    if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                        reveal.to(0f, Fades.SCENE_MS) { cover.visibility = View.GONE }
                    }
                    false
                }
                setOnErrorListener { _, _, _ ->
                    broken()
                    true
                }
                prepareAsync()
            }
        } catch (e: IOException) {
            broken()
        } catch (e: IllegalStateException) {
            broken()
        } catch (e: IllegalArgumentException) {
            broken()
        }
    }

    private fun broken() {
        release()
        onBroken()
    }

    private fun release() {
        player?.release()
        player = null
        surface?.release()
        surface = null
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        release()
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
}

/** A picture that fills the wall, slowly zoomed and panned; its pixels are multiplied by the cap as they are drawn. */
internal class KenBurnsView(context: Context, private val animate: Boolean, private val seed: Int) : View(context) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val frame = KenBurnsFrame()
    private val placement = Matrix()
    private val startMs = SystemClock.uptimeMillis()
    private var cap = -1f

    var picture: Bitmap? = null
        set(value) {
            field = value
            invalidate()
        }

    fun cap(next: Float) {
        if (next == cap) return
        cap = next
        paint.colorFilter = capFilter(next)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val bitmap = picture ?: return
        if (animate) KenBurns.at((SystemClock.uptimeMillis() - startMs) / 1000.0, seed, frame)
        val scale = max(width.toFloat() / bitmap.width, height.toFloat() / bitmap.height) * frame.scale
        val slackX = (bitmap.width * scale - width) / 2
        val slackY = (bitmap.height * scale - height) / 2
        placement.setScale(scale, scale)
        placement.postTranslate(slackX * (frame.x - 1), slackY * (frame.y - 1))
        canvas.drawBitmap(bitmap, placement, paint)
        if (animate) postInvalidateDelayed(FRAME_MS)
    }

    private companion object {
        const val FRAME_MS = 33L
    }
}

/** The cached backdrop of what was watched. Until it is decoded the gradient stands in. */
internal class PictureScene(
    context: Context,
    animate: Boolean,
    seed: Int,
    file: File,
    worker: Executor,
    onBroken: () -> Unit,
) : Scene() {
    private val gradient = GradientView(context, animate, seed)
    private val picture = KenBurnsView(context, animate, seed).apply { alpha = 0f }
    private val reveal = Fade(picture)
    private var disposed = false

    override val view = FrameLayout(context).apply {
        addView(gradient)
        addView(picture)
    }

    init {
        val main = Handler(Looper.getMainLooper())
        worker.execute {
            val bitmap = decodeFullHd(file)
            main.post {
                when {
                    disposed -> bitmap?.recycle()
                    bitmap == null -> onBroken()
                    else -> {
                        picture.picture = bitmap
                        reveal.to(1f, Fades.SCENE_MS) { gradient.visibility = View.GONE }
                    }
                }
            }
        }
    }

    override fun look(look: Look) {
        gradient.look(look)
        // Dimmed below the cap so that a card reads over the picture.
        picture.cap(look.cap * UNDER_CARD)
    }

    override fun dispose() {
        disposed = true
        reveal.cancel()
        picture.picture?.recycle()
        picture.picture = null
    }

    private fun decodeFullHd(file: File): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (bounds.outWidth / sample > 1920 || bounds.outHeight / sample > 1080) sample *= 2
        BitmapFactory.decodeFile(
            file.path,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            },
        )
    } catch (e: OutOfMemoryError) {
        null
    }

    private companion object {
        const val UNDER_CARD = 0.55f
    }
}

/**
 * Cover, title and artist at fixed places. [coverBlock] keeps the cover's place from the start, also for one that
 * arrives later than the text; without it there is no cover block and the text starts where it would have stood.
 */
internal class MusicScene(
    private val ui: Ui,
    private val animate: Boolean,
    private val seed: Int,
    track: SessionTrack,
    coverBlock: Boolean,
) : Scene() {
    private val gradient = GradientView(ui.context, animate, seed)
    private val backdrop = KenBurnsView(ui.context, animate, seed)
    private val cover = ImageView(ui.context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) =
                outline.setRoundRect(0, 0, view.width, view.height, ui.px(28).toFloat())
        }
        clipToOutline = true
        alpha = 0f
    }
    private val title = ui.text(track.title.orEmpty(), 52, weight = Weight.STRONG, lines = 2, lineHeight = 1.15f)
    private val artist = ui.text(track.artist.orEmpty(), 40)
    private val album = ui.text(track.album.orEmpty(), 28)
    private val pauseIcon = ui.icon(R.drawable.ic_pause, 32)
    private val pauseText: TextView = ui.text("Пауза", 32)
    private val pause: LinearLayout = ui.row().apply {
        addView(pauseIcon)
        addView(pauseText, ui.size(Ui.WRAP, Ui.WRAP, left = 12))
        alpha = 0f
    }
    private val pauseFade = Fade(pause)
    private val coverFade = Fade(cover)
    private val backdropFade = Fade(backdrop)
    private val texts: LinearLayout = ui.column().apply {
        addView(title, ui.size(Ui.MATCH, Ui.WRAP))
        if (!track.artist.isNullOrBlank()) addView(artist, ui.size(Ui.MATCH, Ui.WRAP, top = 16))
        if (!track.album.isNullOrBlank()) addView(album, ui.size(Ui.MATCH, Ui.WRAP, top = 8))
        addView(pause, ui.size(Ui.WRAP, Ui.WRAP, top = 32))
    }
    private var cap = 0f

    /** The place kept for lyrics: below the texts, so that nothing moves when they come or go. */
    private val lyricsArea = FrameLayout(ui.context)
    private var lyrics: LyricsView? = null
    private var lyricsBlock: View? = null

    override val view = FrameLayout(ui.context).apply {
        addView(gradient)
        addView(backdrop.apply { alpha = 0f })
        addView(cover, ui.at(192, 300, 480, 480))
        addView(texts, if (coverBlock) ui.at(752, 380, 976, Ui.WRAP) else ui.at(192, 380, 1536, Ui.WRAP))
        addView(lyricsArea, if (coverBlock) ui.at(752, 712, 976, 320) else ui.at(192, 712, 1536, 320))
    }

    override fun look(look: Look) {
        gradient.look(look)
        if (look.cap == cap) return
        cap = look.cap
        backdrop.cap(cap * BEHIND)
        cover.colorFilter = capFilter(cap)
        val strong = Brightness.dim(ui.colors.fg1, cap)
        val soft = Brightness.dim(ui.colors.fg2, cap)
        title.setTextColor(strong)
        artist.setTextColor(strong)
        album.setTextColor(soft)
        pauseText.setTextColor(strong)
        pauseIcon.imageTintList = android.content.res.ColorStateList.valueOf(strong)
        // A new cap recolours the lines that are up.
        lyricsBlock?.let { old ->
            lyricsArea.removeView(old)
            lyricsBlock = lyrics?.let(::block)?.also(lyricsArea::addView)
        }
    }

    /** Null leaves the area empty; a change crosses over. */
    fun lyrics(next: LyricsView?) {
        if (next == lyrics) return
        lyrics = next
        lyricsBlock?.let { old -> Fade(old).to(0f, LINE_FADE_MS) { lyricsArea.removeView(old) } }
        lyricsBlock = next?.let(::block)?.also {
            it.alpha = 0f
            lyricsArea.addView(it)
            Fade(it).to(1f, LINE_FADE_MS)
        }
    }

    private fun block(shown: LyricsView): View = ui.column().apply {
        fun line(value: String, size: Int, color: Int, weight: Weight = Weight.MEDIUM, top: Int = 0) =
            addView(ui.text(value, size, Brightness.dim(color, cap), weight, 2, lineHeight = 1.25f), ui.size(Ui.MATCH, Ui.WRAP, top = top))
        when (shown) {
            is LyricsView.Synced -> {
                line(shown.current.orEmpty(), 40, ui.colors.fg1, Weight.STRONG)
                line(shown.next.orEmpty(), 32, ui.colors.fg2, top = 12)
            }
            is LyricsView.Plain -> for (value in shown.lines) line(value, 32, ui.colors.fg1)
        }
    }

    fun paused(value: Boolean) = pauseFade.to(if (value) 1f else 0f, Fades.SCENE_MS)

    override fun dispose() {
        pauseFade.cancel()
        coverFade.cancel()
        backdropFade.cancel()
    }

    /** A cover that is there before the scene is shown: it comes in with the scene. */
    fun cover(art: Bitmap) {
        picture(art)
        cover.alpha = 1f
        backdrop.alpha = 1f
        gradient.visibility = View.GONE
    }

    /** A cover that arrives with the scene already on the wall fades in over the gradient (AC-9d). */
    fun reveal(art: Bitmap) {
        picture(art)
        coverFade.to(1f, Fades.SCENE_MS)
        backdropFade.to(1f, Fades.SCENE_MS) { gradient.visibility = View.GONE }
    }

    /** [art] belongs to the caller; the blurred copy is made here. */
    private fun picture(art: Bitmap) {
        cover.setImageBitmap(art)
        // Two steps of filtered scaling make a blur once, instead of on every frame.
        val small = Bitmap.createScaledBitmap(art, 24, 14, true)
        backdrop.picture = Bitmap.createScaledBitmap(small, 240, 140, true)
    }

    private companion object {
        const val BEHIND = 0.35f
        const val LINE_FADE_MS = 400L
    }
}
