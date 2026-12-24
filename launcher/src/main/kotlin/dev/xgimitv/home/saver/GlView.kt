package dev.xgimitv.home.saver

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.TextureView
import java.io.IOException

/**
 * A texture view drawn by its own GL thread. The drawing size is [share] of the view's; the view scales the picture
 * up. [onFailed] comes on the main thread when GL cannot be set up or is lost.
 */
internal abstract class GlView(
    context: Context,
    private val name: String,
    private val version: Int,
    private val share: Float,
    private val onFailed: () -> Unit,
) : TextureView(context), TextureView.SurfaceTextureListener {
    @Volatile
    private var renderer: Renderer? = null

    /** What the GL thread draws into. */
    protected interface Frames {
        val width: Int
        val height: Int

        /** Shows the frame and waits until the next is due: about 30 a second from [startedMs] on. */
        @Throws(InterruptedException::class)
        fun present(startedMs: Long)
    }

    /** Runs on the GL thread with the context current, until the thread is interrupted. */
    protected abstract fun draw(frames: Frames)

    init {
        isOpaque = true
        surfaceTextureListener = this
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        val w = (width * share).toInt()
        val h = (height * share).toInt()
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
        override val width: Int,
        override val height: Int,
    ) : Thread("halo-$name"), Frames {
        private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var context: EGLContext = EGL14.EGL_NO_CONTEXT
        private var surface: EGLSurface = EGL14.EGL_NO_SURFACE

        override fun run() {
            try {
                setUp()
                draw(this)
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

        override fun present(startedMs: Long) {
            check(EGL14.eglSwapBuffers(display, surface)) { "the GL surface is lost" }
            val spent = SystemClock.uptimeMillis() - startedMs
            if (spent < FRAME_MS) sleep(FRAME_MS - spent)
        }

        private fun fail(e: Throwable) {
            Log.w("HaloTV", "the $name cannot be drawn: ${e.javaClass.simpleName}: ${e.message}")
            Handler(Looper.getMainLooper()).post(onFailed)
        }

        private fun setUp() {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            check(EGL14.eglInitialize(display, IntArray(2), 0, IntArray(2), 1)) { "eglInitialize" }
            val configs = arrayOfNulls<EGLConfig>(1)
            val wanted = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, if (version >= 3) ES3_BIT else EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_NONE,
            )
            val count = IntArray(1)
            check(EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, count, 0) && count[0] > 0) {
                "no GL ES $version config"
            }
            val attributes = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, version, EGL14.EGL_NONE)
            context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, attributes, 0)
            check(context != EGL14.EGL_NO_CONTEXT) { "eglCreateContext" }
            surface = EGL14.eglCreateWindowSurface(display, configs[0], target, intArrayOf(EGL14.EGL_NONE), 0)
            check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "eglMakeCurrent" }
        }

        /** Destroying the context frees every texture and buffer made in it. */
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
    }
}
