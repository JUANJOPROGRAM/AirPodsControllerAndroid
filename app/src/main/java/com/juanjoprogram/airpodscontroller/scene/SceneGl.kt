package com.juanjoprogram.airpodscontroller.scene

import android.content.res.AssetManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread

/**
 * Hilo y contexto GL que comparten todas las escenas. Los modelos y el programa se conservan un
 * rato al quedarse sin escenas: así, al volver a la app o a Inicio, no se cargan otra vez en
 * plena animación. Todo, salvo [handler], se usa solo desde su hilo.
 */
internal object SceneGl {
    private const val KEEP_MS = 60_000L

    val handler: Handler by lazy { Handler(HandlerThread("escena3d").apply { start() }.looper) }

    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var config: EGLConfig? = null
    private var current: EGLSurface = EGL14.EGL_NO_SURFACE
    private var loaded: SceneRenderer? = null
    private var users = 0
    private val releaseLater = Runnable { if (users == 0) release() }

    fun enter() {
        users++
        handler.removeCallbacks(releaseLater)
    }

    fun leave() {
        users--
        if (users == 0) handler.postDelayed(releaseLater, KEEP_MS)
    }

    fun createSurface(nativeWindow: Any): EGLSurface {
        prepareContext()
        val created = EGL14.eglCreateWindowSurface(display, config, nativeWindow, intArrayOf(EGL14.EGL_NONE), 0)
        check(created != null && created != EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface" }
        return created
    }

    fun destroySurface(surface: EGLSurface) {
        if (surface == EGL14.EGL_NO_SURFACE || display == EGL14.EGL_NO_DISPLAY) return
        if (current == surface) clearCurrent()
        EGL14.eglDestroySurface(display, surface)
    }

    /** Deja [surface] lista para dibujar en ella. */
    fun begin(surface: EGLSurface, assets: AssetManager): SceneRenderer {
        prepareContext()
        if (current != surface) {
            check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "eglMakeCurrent" }
            current = surface
        }
        return loaded ?: SceneRenderer(assets).also {
            it.create()
            loaded = it
        }
    }

    fun swap(surface: EGLSurface): Boolean = EGL14.eglSwapBuffers(display, surface)

    /** Libera el contexto con todo lo cargado; el siguiente fotograma lo crea de nuevo. */
    fun release() {
        if (display == EGL14.EGL_NO_DISPLAY) return
        clearCurrent()
        // Destruir el contexto libera también programa y búferes.
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        context = EGL14.EGL_NO_CONTEXT
        loaded = null
    }

    private fun clearCurrent() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        current = EGL14.EGL_NO_SURFACE
    }

    private fun prepareContext() {
        if (display == EGL14.EGL_NO_DISPLAY) {
            val found = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            check(EGL14.eglInitialize(found, version, 0, version, 1)) { "eglInitialize" }
            display = found
        }
        if (context != EGL14.EGL_NO_CONTEXT) return
        val chosen = config
            ?: chooseConfig(samples = 4, depth = 24)
            ?: chooseConfig(samples = 4, depth = 16)
            ?: chooseConfig(samples = 0, depth = 16)
        checkNotNull(chosen) { "Sin configuración EGL" }
        config = chosen
        context = createContext(chosen, 3)
        if (context == EGL14.EGL_NO_CONTEXT) context = createContext(chosen, 2)
        check(context != EGL14.EGL_NO_CONTEXT) { "eglCreateContext" }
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
}
