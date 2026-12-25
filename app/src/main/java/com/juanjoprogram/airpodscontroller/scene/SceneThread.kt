package com.juanjoprogram.airpodscontroller.scene

import android.content.res.AssetManager
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLSurface
import android.util.Log
import android.view.Choreographer

/**
 * Dibuja una superficie en el hilo de [SceneGl]: un fotograma por vsync (como mucho ~60 fps) y
 * parado mientras no haga falta.
 *
 * @param calmStart tras el primer fotograma espera a que termine la animación con la que Android
 * abre la ventana, para no competir con ella.
 */
internal class SceneThread(
    private val assets: AssetManager,
    private val surfaceTexture: SurfaceTexture,
    private val animator: SceneAnimator,
    private val continuous: Boolean,
    private val calmStart: Boolean,
    private val onFailed: () -> Unit,
) {
    private val handler = SceneGl.handler

    // Solo se tocan desde el hilo de render.
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var width = 0
    private var height = 0
    private var running = false
    private var scheduled = false
    private var dead = false
    private var fresh = true
    private var lastFrame = 0L
    private var losses = 0

    private val frameCallback = Choreographer.FrameCallback { time ->
        scheduled = false
        if (!dead && running) drawFrame(time)
    }
    private val scheduleLater = Runnable { schedule() }

    init {
        handler.post { SceneGl.enter() }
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
            if (running != value) {
                lastFrame = 0L
                fresh = true
            }
            running = value
            schedule()
        }
    }

    /** Pide un fotograma (necesario cuando no hay animación continua). */
    fun invalidate() {
        handler.post { schedule() }
    }

    /** Deja de dibujar y libera la superficie; lo cargado se conserva en [SceneGl]. */
    fun shutdown() {
        handler.post {
            dead = true
            if (scheduled) Choreographer.getInstance().removeFrameCallback(frameCallback)
            handler.removeCallbacks(scheduleLater)
            releaseSurface()
            surfaceTexture.release()
            SceneGl.leave()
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
            if (surface == EGL14.EGL_NO_SURFACE) surface = SceneGl.createSurface(surfaceTexture)
            val renderer = SceneGl.begin(surface, assets)
            val seconds = if (lastFrame == 0L) 0f else (time - lastFrame) / 1e9f
            lastFrame = time
            val frame = synchronized(animator) {
                animator.update(seconds)
                animator.frame(width.toFloat() / height)
            }
            renderer.draw(frame, width, height)
            if (!SceneGl.swap(surface)) recover(EGL14.eglGetError())
        } catch (error: RuntimeException) {
            fail(error)
        } catch (error: java.io.IOException) {
            fail(error)
        }
        if (!continuous) return
        if (fresh && calmStart) {
            handler.removeCallbacks(scheduleLater)
            handler.postDelayed(scheduleLater, CALM_MS)
        } else {
            schedule()
        }
        fresh = false
    }

    private fun recover(error: Int) {
        check(error == EGL14.EGL_CONTEXT_LOST && ++losses <= MAX_LOSSES) { "eglSwapBuffers: $error" }
        releaseSurface()
        SceneGl.release()
        schedule()
    }

    private fun fail(error: Exception) {
        Log.w(TAG, "No se pudo dibujar la escena 3D", error)
        dead = true
        releaseSurface()
        SceneGl.release()
        onFailed()
    }

    private fun releaseSurface() {
        SceneGl.destroySurface(surface)
        surface = EGL14.EGL_NO_SURFACE
    }

    private companion object {
        const val TAG = "Escena3D"
        const val MIN_FRAME_NANOS = 14_000_000L
        const val CALM_MS = 400L
        const val MAX_LOSSES = 3
    }
}
