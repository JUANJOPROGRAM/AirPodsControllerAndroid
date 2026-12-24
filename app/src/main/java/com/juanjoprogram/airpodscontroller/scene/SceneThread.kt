package com.juanjoprogram.airpodscontroller.scene

import android.content.res.AssetManager
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Choreographer

/**
 * Hilo de render de una superficie: EGL propio, un fotograma por vsync (como mucho ~60 fps) y
 * parado mientras no haga falta dibujar.
 */
internal class SceneThread(
    assets: AssetManager,
    private val surfaceTexture: SurfaceTexture,
    private val animator: SceneAnimator,
    private val continuous: Boolean,
    private val onFailed: () -> Unit,
) {
    private val thread = HandlerThread("escena3d").apply { start() }
    private val handler = Handler(thread.looper)
    private val renderer = SceneRenderer(assets)

    // Solo se tocan desde el hilo de render.
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var width = 0
    private var height = 0
    private var running = false
    private var scheduled = false
    private var dead = false
    private var lastFrame = 0L
    private var losses = 0

    private val frameCallback = Choreographer.FrameCallback { time ->
        scheduled = false
        if (!dead && running) drawFrame(time)
    }

    fun resize(newWidth: Int, newHeight: Int) {
        handler.post {
            width = newWidth
            height = newHeight
            schedule()
        }
    }

    fun setRunning(value: Boolean) {
        handler.post {
            if (running != value) lastFrame = 0L
            running = value
            schedule()
        }
    }

    /** Pide un fotograma (necesario cuando no hay animación continua). */
    fun invalidate() {
        handler.post { schedule() }
    }

    /** Libera todo, incluida la superficie, y termina el hilo. */
    fun shutdown() {
        handler.post {
            dead = true
            if (scheduled) Choreographer.getInstance().removeFrameCallback(frameCallback)
            releaseEgl()
            surfaceTexture.release()
            thread.quitSafely()
        }
    }

    private fun schedule() {
        if (dead || !running || scheduled || width <= 0 || height <= 0) return
        scheduled = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun drawFrame(time: Long) {
        // En pantallas de 90/120 Hz se salta el vsync sobrante.
        if (lastFrame != 0L && time - lastFrame < MIN_FRAME_NANOS) {
            schedule()
            return
        }
        try {
            if (context == EGL14.EGL_NO_CONTEXT) createEgl()
            val seconds = if (lastFrame == 0L) 0f else (time - lastFrame) / 1e9f
            lastFrame = time
            val frame = synchronized(animator) {
                animator.update(seconds)
                animator.frame(width.toFloat() / height)
            }
            renderer.draw(frame, width, height)
            if (!EGL14.eglSwapBuffers(display, surface)) recover(EGL14.eglGetError())
        } catch (error: RuntimeException) {
            fail(error)
        } catch (error: java.io.IOException) {
            fail(error)
        }
        if (continuous) schedule()
    }

    private fun recover(error: Int) {
        check(error == EGL14.EGL_CONTEXT_LOST && ++losses <= MAX_LOSSES) { "eglSwapBuffers: $error" }
        releaseEgl()
        schedule()
    }

    private fun fail(error: Exception) {
        Log.w(TAG, "No se pudo dibujar la escena 3D", error)
        dead = true
        releaseEgl()
        onFailed()
    }

    private fun createEgl() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize" }
        val config = chooseConfig(samples = 4, depth = 24)
            ?: chooseConfig(samples = 4, depth = 16)
            ?: chooseConfig(samples = 0, depth = 16)
        checkNotNull(config) { "Sin configuración EGL" }
        context = createContext(config, 3)
        if (context == EGL14.EGL_NO_CONTEXT) context = createContext(config, 2)
        check(context != EGL14.EGL_NO_CONTEXT) { "eglCreateContext" }
        surface = EGL14.eglCreateWindowSurface(display, config, surfaceTexture, intArrayOf(EGL14.EGL_NONE), 0)
        check(surface != EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface" }
        check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "eglMakeCurrent" }
        renderer.create()
    }

    private fun createContext(config: EGLConfig, version: Int): EGLContext = EGL14.eglCreateContext(
        display,
        config,
        EGL14.EGL_NO_CONTEXT,
        intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, version, EGL14.EGL_NONE),
        0,
    ) ?: EGL14.EGL_NO_CONTEXT

    private fun chooseConfig(samples: Int, depth: Int): EGLConfig? {
        val attributes = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_DEPTH_SIZE, depth,
            EGL14.EGL_SAMPLE_BUFFERS, if (samples > 0) 1 else 0,
            EGL14.EGL_SAMPLES, samples,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val ok = EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0)
        return if (ok && count[0] > 0) configs[0] else null
    }

    private fun releaseEgl() {
        if (display == EGL14.EGL_NO_DISPLAY) return
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        // Destruir el contexto libera también programa y búferes.
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
        surface = EGL14.EGL_NO_SURFACE
        context = EGL14.EGL_NO_CONTEXT
        display = EGL14.EGL_NO_DISPLAY
    }

    private companion object {
        const val TAG = "Escena3D"
        const val MIN_FRAME_NANOS = 14_000_000L
        const val MAX_LOSSES = 3
    }
}
