package dev.xgimitv.home.saver

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.GLUtils
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.TextureView
import dev.xgimitv.home.core.screensaver.Look
import dev.xgimitv.home.core.screensaver.Offset
import dev.xgimitv.home.core.screensaver.Starfield
import dev.xgimitv.home.core.theme.Theme
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.min

/** «Звёзды»: the sky photograph with its silhouette mask, drifting and twinkling on the GPU. */
internal class SkyScene(context: Context, animate: Boolean, seed: Int, theme: Theme, floor: Int, onFailed: () -> Unit) : Scene() {
    override val view = SkyView(context, animate, seed, theme, floor, onFailed)

    override fun look(look: Look) {
        view.cap = look.cap
    }
}

/**
 * A texture view drawn by its own GL ES 3 thread at about 30 fps. [floor] is the wall's calibration floor: what is
 * dimmer than one floor step goes to black (AC-11). [onFailed] comes on the main thread when GL cannot be set up or
 * is lost.
 */
internal class SkyView(
    context: Context,
    private val animate: Boolean,
    private val seed: Int,
    private val theme: Theme,
    private val floor: Int,
    private val onFailed: () -> Unit,
) : TextureView(context), TextureView.SurfaceTextureListener {
    @Volatile
    var cap = 0f

    @Volatile
    private var renderer: Renderer? = null

    init {
        isOpaque = true
        surfaceTextureListener = this
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        // The GPU cannot fill 1920 x 1080 with this shader in a frame's time; the view scales the picture up.
        val w = width * 3 / 4
        val h = height * 3 / 4
        st.setDefaultBufferSize(w, h)
        renderer = Renderer(st, w, h).also { it.start() }
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit

    /** The render thread releases the texture once it has let go of it. */
    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        val drawing = renderer?.takeIf { it.isAlive }
        renderer = null
        drawing?.interrupt()
        return drawing == null
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit

    private inner class Renderer(
        private val target: SurfaceTexture,
        private val w: Int,
        private val h: Int,
    ) : Thread("halo-sky") {
        private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var context: EGLContext = EGL14.EGL_NO_CONTEXT
        private var surface: EGLSurface = EGL14.EGL_NO_SURFACE

        override fun run() {
            try {
                setUp()
                loop()
            } catch (e: InterruptedException) {
                // The view is gone.
            } catch (e: IOException) {
                fail(e)
            } catch (e: RuntimeException) {
                fail(e)
            } catch (e: OutOfMemoryError) {
                fail(e)
            } finally {
                tearDown()
            }
        }

        private fun fail(e: Throwable) {
            Log.w("HaloTV", "the sky cannot be drawn: ${e.javaClass.simpleName}: ${e.message}")
            Handler(Looper.getMainLooper()).post(onFailed)
        }

        private fun setUp() {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            check(EGL14.eglInitialize(display, IntArray(2), 0, IntArray(2), 1)) { "eglInitialize" }
            val configs = arrayOfNulls<EGLConfig>(1)
            val wanted = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, ES3_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_NONE,
            )
            val count = IntArray(1)
            check(EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, count, 0) && count[0] > 0) { "no GL ES 3 config" }
            val version = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
            context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, version, 0)
            check(context != EGL14.EGL_NO_CONTEXT) { "eglCreateContext" }
            surface = EGL14.eglCreateWindowSurface(display, configs[0], target, intArrayOf(EGL14.EGL_NONE), 0)
            check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "eglMakeCurrent" }
        }

        private fun loop() {
            val program = program()
            GLES30.glUseProgram(program)
            textures(program)
            val drift = GLES30.glGetUniformLocation(program, "drift")
            val time = GLES30.glGetUniformLocation(program, "t")
            val capAt = GLES30.glGetUniformLocation(program, "cap")
            GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "wall"), Starfield.blackBelow(theme, floor) / 255f)
            // The glow of the horizon that is taken out of the photograph; more of it on a washed wall.
            GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "haze"), 0.05f + 0.02f * floor)
            GLES30.glViewport(0, 0, w, h)

            val offset = Offset()
            val start = SystemClock.uptimeMillis()
            var last = start
            var shown = cap
            while (!isInterrupted) {
                val now = SystemClock.uptimeMillis()
                val seconds = if (animate) (now - start) / 1000.0 else 0.0
                shown += (cap - shown) * min(1f, (now - last) / 500f)
                last = now
                Starfield.drift(seconds, seed, offset)
                GLES30.glUniform2f(drift, offset.x, offset.y)
                // Both twinkle periods divide this, so the wrap does not show and the float stays precise.
                GLES30.glUniform1f(time, ((now - start) / 1000.0 % TWINKLE_WRAP_SEC).toFloat())
                GLES30.glUniform1f(capAt, shown)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
                check(EGL14.eglSwapBuffers(display, surface)) { "the GL surface is lost" }
                val spent = SystemClock.uptimeMillis() - now
                if (spent < FRAME_MS) sleep(FRAME_MS - spent)
            }
        }

        private fun program(): Int {
            val program = GLES30.glCreateProgram()
            for ((type, source) in listOf(GLES30.GL_VERTEX_SHADER to VERTEX, GLES30.GL_FRAGMENT_SHADER to FRAGMENT)) {
                val shader = GLES30.glCreateShader(type)
                GLES30.glShaderSource(shader, source)
                GLES30.glCompileShader(shader)
                val ok = IntArray(1)
                GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, ok, 0)
                check(ok[0] != 0) { GLES30.glGetShaderInfoLog(shader) }
                GLES30.glAttachShader(program, shader)
            }
            GLES30.glLinkProgram(program)
            val ok = IntArray(1)
            GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, ok, 0)
            check(ok[0] != 0) { GLES30.glGetProgramInfoLog(program) }
            return program
        }

        private fun asset(name: String): Bitmap = this@SkyView.context.assets.open(name).use {
            checkNotNull(BitmapFactory.decodeStream(it)) { "$name does not decode" }
        }

        private fun textures(program: Int) {
            val ids = IntArray(3)
            GLES30.glGenTextures(3, ids, 0)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
            fun bind(unit: Int, name: String, min: Int, mag: Int, wrap: Int) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[unit])
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, min)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, mag)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrap)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrap)
                GLES30.glUniform1i(GLES30.glGetUniformLocation(program, name), unit)
            }

            bind(0, "sky", GLES30.GL_LINEAR_MIPMAP_LINEAR, GLES30.GL_LINEAR, GLES30.GL_CLAMP_TO_EDGE)
            val sky = asset("saver/stars-sky.jpg")
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, sky, 0)
            sky.recycle()
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)

            // The mask keeps one byte a pixel.
            bind(1, "mask", GLES30.GL_LINEAR, GLES30.GL_LINEAR, GLES30.GL_CLAMP_TO_EDGE)
            val mask = asset("saver/stars-mask.png")
            val bytes = ByteBuffer.allocateDirect(mask.width * mask.height)
            val row = IntArray(mask.width)
            for (y in 0 until mask.height) {
                mask.getPixels(row, 0, mask.width, 0, y, mask.width, 1)
                for (pixel in row) bytes.put((pixel shr 16).toByte())
            }
            bytes.flip()
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R8, mask.width, mask.height, 0,
                GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, bytes,
            )
            mask.recycle()

            // Each texel is one star's two twinkle phases, as `:core` gives them, and a dither value.
            bind(2, "noise", GLES30.GL_NEAREST, GLES30.GL_NEAREST, GLES30.GL_REPEAT)
            val noise = ByteBuffer.allocateDirect(NOISE * NOISE * 4)
            for (i in 0 until NOISE * NOISE) {
                noise.put((Starfield.phaseA(i, seed) * 256).toInt().toByte())
                noise.put((Starfield.phaseB(i, seed) * 256).toInt().toByte())
                noise.put((Starfield.phaseA(i, seed + 1) * 256).toInt().toByte())
                noise.put(-1)
            }
            noise.flip()
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, NOISE, NOISE, 0,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, noise,
            )
        }

        private fun tearDown() {
            if (display != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
                if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
                EGL14.eglReleaseThread()
            }
            // While the view still has the texture (a failure), the view releases it.
            if (renderer !== this) target.release()
        }
    }

    private companion object {
        const val ES3_BIT = 0x40
        const val FRAME_MS = 33L
        const val NOISE = 128
        /** Three periods of the faster twinkle, two of the slower. */
        const val TWINKLE_WRAP_SEC = 3 * Starfield.TWINKLE_A_SEC

        const val VERTEX = """#version 300 es
out vec2 s;
void main() {
  vec2 p = vec2(gl_VertexID == 1 ? 3. : -1., gl_VertexID == 2 ? 3. : -1.);
  s = vec2(p.x * .5 + .5, .5 - p.y * .5) * vec2(1920., 1080.);
  gl_Position = vec4(p, 0., 1.);
}"""

        /** The mockup's shader with the sky shifted instead of turned: `s` is a pixel of the 1920 x 1080 frame. */
        const val FRAGMENT = """#version 300 es
precision highp float;
in vec2 s;
out vec4 o;
uniform sampler2D sky, mask, noise;
uniform vec2 drift;
uniform float t, cap, wall, haze;
const vec3 Y = vec3(.299, .587, .114);
vec3 tone(vec3 c) { return (1. - exp(-2.4 * max(c - haze, 0.))) / (1. - exp(-2.4 * (1. - haze))); }
void main() {
  vec2 uv = (s + vec2(64., 52.) + drift) / vec2(2048., 1184.);
  vec3 col = texture(sky, uv).rgb, low = texture(sky, uv, 5.).rgb;
  float star = smoothstep(.10, .30, dot(col - low, Y));
  vec2 n = texture(noise, uv * vec2(1.7, 1.)).rg;
  float tw = .08 * sin(6.2832 * (t / 5. + n.r)) + .08 * sin(6.2832 * (t / 7.5 + n.g));
  low = tone(min(col, low));
  col = tone(col) * (1. + star * (tw - .16));
  float seen = smoothstep(wall * .8, wall * 1.15, max(col.r, max(col.g, col.b)) * cap);
  col = mix(col, mix(low, col, seen), star);
  float sky_a = 1. - texture(mask, s / vec2(1920., 1080.)).r;
  float dither = (texture(noise, s / 128.).b - .5) / 255.;
  vec3 lit = min((min(col, 1.) * cap + dither) * sky_a, vec3(cap));
  // what the wall would not show as a picture goes to black instead of greying it
  o = vec4(lit * smoothstep(wall * .6, wall, max(lit.r, max(lit.g, lit.b))), 1.);
}"""
    }
}
