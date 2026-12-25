package dev.xgimitv.home.saver

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SurfaceTexture
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.SystemClock
import android.view.View
import android.widget.FrameLayout
import dev.xgimitv.home.core.screensaver.Fades
import dev.xgimitv.home.core.screensaver.Look
import dev.xgimitv.home.core.screensaver.RainCanvas
import dev.xgimitv.home.core.screensaver.RainStep
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

/** The photographs that ship for the glass to stand before, taken in turn; [gain] is the exposure each needs. */
internal enum class RainPhoto(val asset: String, val gain: Float) {
    STREET("saver/rain/rain-street.jpg", 1f),
    CITY("saver/rain/rain-city.jpg", 2.4f),
}

/**
 * «Дождь»: black until the first frame is there, then the glass. The cap is a black shade over it, as in the mockup:
 * the shaders stay as they were accepted.
 */
internal class RainScene(
    context: Context,
    animate: Boolean,
    seed: Int,
    picture: File?,
    photo: () -> RainPhoto,
    mood: Look,
    onFailed: () -> Unit,
) : Scene() {
    private val shade = View(context)
    private val cover = View(context).apply { setBackgroundColor(Color.BLACK) }
    private val reveal = Fade(cover)
    private val glass = RainView(context, animate, seed, picture, photo, mood, onFailed) {
        reveal.to(0f, Fades.START_MS) { cover.visibility = View.GONE }
    }

    override val view = FrameLayout(context).apply {
        addView(glass)
        addView(shade)
        addView(cover)
    }

    override fun look(look: Look) {
        shade.setBackgroundColor(shadeColor(look.cap))
    }

    override fun dispose() = reveal.cancel()
}

/**
 * The accepted mockup's host code on GL ES 2.0: the same shaders, targets and order of draws, with the drops from
 * [RainStep]. Behind the glass stands [picture] (what was watched) if it decodes, else [photo], else the colours of
 * [mood]. [onFirstFrame] comes on the main thread.
 */
internal class RainView(
    context: Context,
    private val animate: Boolean,
    private val seed: Int,
    private val picture: File?,
    private val photo: () -> RainPhoto,
    private val mood: Look,
    onFailed: () -> Unit,
    private val onFirstFrame: () -> Unit,
) : GlView(context, "rain", 2, SHARE, onFailed) {
    private var shown = false

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
        if (shown) return
        shown = true
        onFirstFrame()
    }

    override fun draw(frames: Frames) {
        var started = SystemClock.uptimeMillis()
        val gl = Glass(frames.width, frames.height)
        val rain = RainStep(seed)
        gl.prepare(rain)
        // The first frame does not wait for the warm-up: it runs a few steps a frame, under the fade from black.
        var warm = RainStep.WARM_UP_STEPS
        // A still picture has no later frames for it.
        if (!animate) {
            repeat(warm) { gl.step(rain) }
            warm = 0
        }
        while (true) {
            gl.render(rain)
            frames.present(started)
            // A still picture: one frame is all there is to draw.
            if (!animate) Thread.sleep(Long.MAX_VALUE)
            if (Thread.interrupted()) throw InterruptedException()
            started = SystemClock.uptimeMillis()
            val extra = min(warm, WARM_UP_PER_FRAME)
            warm -= extra
            repeat(1 + extra) { gl.step(rain) }
        }
    }

    private class Program(val id: Int) {
        val rect = at("uRect")
        val res = at("uRes")
        val flip = at("uFlip")
        val alpha = at("uAlpha")
        val soft = at("uSoft")
        val haze = at("uHaze")
        val radius = at("uRadius")
        val boost = at("uBoost")
        val gain = at("uGain")
        val stretch = at("uStretch")
        val shape = at("uShape")
        val shadow = at("uShadow")

        private fun at(name: String) = GLES20.glGetUniformLocation(id, name)
    }

    /**
     * A texture that is drawn into. [width] x [height] is what its draws are measured in; the glass holds fewer texels,
     * one for each pixel of the surface.
     */
    private class Target(
        val texture: Int,
        val buffer: Int,
        val width: Int,
        val height: Int,
        val texelsX: Int,
        val texelsY: Int,
    )

    private class Backdrop(val bitmap: Bitmap, val gain: Float)

    /** Everything in the GL context; it dies with the context. */
    private inner class Glass(private val screenW: Int, private val screenH: Int) : RainCanvas {
        private val blur = program("blur.frag")
        private val paint = program("paint.frag")
        private val drop = program("drop.frag")

        private val fog: Target
        private val wiped: Target
        private val lens: Target
        private val glass: Target

        /** Null is the screen. */
        private var current: Target? = null
        private var bound: Program? = null

        init {
            val quad = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            quad.put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)).position(0)
            val ids = IntArray(1)
            GLES20.glGenBuffers(1, ids, 0)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, ids[0])
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, 8 * 4, quad, GLES20.GL_STATIC_DRAW)
            GLES20.glEnableVertexAttribArray(0)
            GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, 0)
            GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)

            fog = target(480, 270)
            wiped = target(480, 270)
            lens = target(960, 540)
            glass = target(RainStep.W.toInt(), RainStep.H.toInt(), screenW, screenH)
            // Every program is linked: the compiler's memory is not needed again.
            GLES20.glReleaseShaderCompiler()
        }

        /** Defocuses the backdrop, fogs the pane and wets it; the trails come with the warm-up. */
        fun prepare(rain: RainStep) {
            backdrops()
            GLES20.glEnable(GLES20.GL_BLEND)
            into(glass)
            full(fog.texture, 1f)
            rain.settle(this)
            val error = GLES20.glGetError()
            check(error == GLES20.GL_NO_ERROR) { "GL error $error" }
        }

        fun step(rain: RainStep) {
            into(glass)
            GLES20.glEnable(GLES20.GL_BLEND)
            rain.step(this)
        }

        fun render(rain: RainStep) {
            into(null)
            GLES20.glDisable(GLES20.GL_BLEND)
            full(glass.texture, 0f)
            GLES20.glEnable(GLES20.GL_BLEND)
            rain.running(this)
        }

        override fun mist(x: Float, y: Float, r: Float) = flat(fog.texture, x, y, r, r, 0.11f, 0.8f, 1f)

        override fun wipe(x: Float, y: Float, hx: Float, hy: Float) = flat(wiped.texture, x, y, hx, hy, 0.93f, 0.45f, 0.1f)

        override fun erase(x: Float, y: Float, r: Float, clear: Boolean) =
            flat(if (clear) wiped.texture else fog.texture, x, y, r, r, 0.96f, 0.25f, if (clear) 0.1f else 1f)

        override fun drop(
            x: Float, y: Float, r: Float, stretch: Float, a2: Float, p2: Float, a3: Float, p3: Float, shadow: Float,
        ) {
            if (bound !== drop) use(drop, lens.texture)
            GLES20.glUniform1f(drop.shadow, shadow)
            GLES20.glUniform1f(drop.radius, r)
            GLES20.glUniform1f(drop.stretch, stretch)
            GLES20.glUniform4f(drop.shape, a2, p2, a3, p3)
            val half = r * 1.4f
            quad(drop, x, y, half, half * stretch)
        }

        /** The three defocused copies; the photograph and its halving are freed again. */
        private fun backdrops() {
            val backdrop = backdrop()
            val source = texture()
            val photo = sized(backdrop.bitmap)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, photo, 0)
            photo.recycle()
            val sharp = Target(source, 0, SOURCE_W, SOURCE_H, SOURCE_W, SOURCE_H) // only read from
            val small = target(480, 270)
            GLES20.glDisable(GLES20.GL_BLEND)
            into(small) // halved: no aliasing of small lights
            full(source, 0f)
            defocus(fog, small, 15f, 14f, backdrop.gain) // the city, far out of focus
            defocus(wiped, small, 6f, 6f, backdrop.gain) // through a wiped trail
            defocus(lens, sharp, 5f, 4f, backdrop.gain) // through a drop
            GLES20.glDeleteFramebuffers(1, intArrayOf(small.buffer), 0)
            GLES20.glDeleteTextures(2, intArrayOf(source, small.texture), 0)
        }

        private fun defocus(to: Target, from: Target, radius: Float, boost: Float, gain: Float) {
            into(to)
            use(blur, from.texture)
            GLES20.glUniform1f(blur.radius, radius)
            GLES20.glUniform1f(blur.boost, boost)
            GLES20.glUniform1f(blur.gain, gain)
            quad(blur, to.width / 2f, to.height / 2f, to.width / 2f, to.height / 2f)
            GLES20.glFlush()
        }

        private fun into(target: Target?) {
            current = target
            bound = null
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target?.buffer ?: 0)
            GLES20.glViewport(0, 0, target?.texelsX ?: screenW, target?.texelsY ?: screenH)
        }

        private fun use(program: Program, texture: Int) {
            bound = program
            GLES20.glUseProgram(program.id)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
            // The screen is measured in glass pixels, whatever its own size.
            GLES20.glUniform2f(program.res, current?.width?.toFloat() ?: RainStep.W, current?.height?.toFloat() ?: RainStep.H)
            GLES20.glUniform1f(program.flip, if (current != null) 1f else -1f)
        }

        private fun quad(program: Program, x: Float, y: Float, hx: Float, hy: Float) {
            GLES20.glUniform4f(program.rect, x, y, hx, hy)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }

        /** Paints [texture], stretched over the whole target, through a quad at [x], [y]. */
        private fun flat(texture: Int, x: Float, y: Float, hx: Float, hy: Float, alpha: Float, soft: Float, haze: Float) {
            use(paint, texture)
            GLES20.glUniform1f(paint.alpha, alpha)
            GLES20.glUniform1f(paint.soft, soft)
            GLES20.glUniform1f(paint.haze, haze)
            quad(paint, x, y, hx, hy)
        }

        private fun full(texture: Int, haze: Float) {
            val x = (current?.width?.toFloat() ?: RainStep.W) / 2
            val y = (current?.height?.toFloat() ?: RainStep.H) / 2
            flat(texture, x, y, x, y, 1f, 0f, haze)
        }

        private fun program(fragment: String): Program {
            val id = GLES20.glCreateProgram()
            for ((type, name) in listOf(GLES20.GL_VERTEX_SHADER to "rain.vert", GLES20.GL_FRAGMENT_SHADER to fragment)) {
                val shader = GLES20.glCreateShader(type)
                val source = context.assets.open("saver/rain/$name").use { it.reader().readText() }
                GLES20.glShaderSource(shader, source)
                GLES20.glCompileShader(shader)
                val ok = IntArray(1)
                GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, ok, 0)
                check(ok[0] != 0) { "$name: ${GLES20.glGetShaderInfoLog(shader)}" }
                GLES20.glAttachShader(id, shader)
            }
            GLES20.glBindAttribLocation(id, 0, "aPos")
            GLES20.glLinkProgram(id)
            val ok = IntArray(1)
            GLES20.glGetProgramiv(id, GLES20.GL_LINK_STATUS, ok, 0)
            check(ok[0] != 0) { "$fragment: ${GLES20.glGetProgramInfoLog(id)}" }
            return Program(id)
        }

        /** A new texture, left bound. */
        private fun texture(): Int {
            val ids = IntArray(1)
            GLES20.glGenTextures(1, ids, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            return ids[0]
        }

        private fun target(width: Int, height: Int, texelsX: Int = width, texelsY: Int = height): Target {
            val texture = texture()
            GLES20.glTexImage2D(
                GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, texelsX, texelsY, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null,
            )
            val ids = IntArray(1)
            GLES20.glGenFramebuffers(1, ids, 0)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, ids[0])
            GLES20.glFramebufferTexture2D(
                GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, texture, 0,
            )
            check(GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE) {
                "no ${texelsX}x$texelsY target"
            }
            return Target(texture, ids[0], width, height, texelsX, texelsY)
        }
    }

    private fun backdrop(): Backdrop {
        picture?.let(::decodeFullHd)?.let { return Backdrop(wide(it), 1f) }
        val next = photo()
        val bitmap = context.assets.open(next.asset).use(BitmapFactory::decodeStream)
        return if (bitmap != null) Backdrop(bitmap, next.gain) else Backdrop(gradient(), 1f)
    }

    /** [source] at the size the copies are made from. */
    private fun sized(source: Bitmap): Bitmap {
        val scaled = Bitmap.createScaledBitmap(source, SOURCE_W, SOURCE_H, true)
        if (scaled !== source) source.recycle()
        return scaled
    }

    /** The middle 16:9 of [source]: the glass would stretch anything else. */
    private fun wide(source: Bitmap): Bitmap {
        val w = min(source.width, source.height * 16 / 9)
        val h = min(source.height, source.width * 9 / 16)
        val cut = Bitmap.createBitmap(source, (source.width - w) / 2, (source.height - h) / 2, w, h)
        if (cut !== source) source.recycle()
        return cut
    }

    private fun gradient(): Bitmap {
        val bitmap = Bitmap.createBitmap(SOURCE_W, SOURCE_H, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply {
            isDither = true
            shader = RadialGradient(480f, 270f, 672f, mood.top, mood.bottom, Shader.TileMode.CLAMP)
        }
        Canvas(bitmap).drawPaint(paint)
        return bitmap
    }

    private companion object {
        /**
         * The surface and the glass are 1280 x 720: at 1920 x 1080 their buffers alone break the memory budget
         * (AC-15a). The view scales the picture up.
         */
        const val SHARE = 2f / 3
        const val SOURCE_W = 960
        const val SOURCE_H = 540

        /** Five times the speed of the rain: done in about 1.3 s, while the glass is still coming out of black. */
        const val WARM_UP_PER_FRAME = 4
    }
}
