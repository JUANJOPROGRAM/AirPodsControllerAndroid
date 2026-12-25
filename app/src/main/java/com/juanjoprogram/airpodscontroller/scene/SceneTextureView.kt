package com.juanjoprogram.airpodscontroller.scene

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.view.TextureView
import android.view.View

/** Superficie transparente donde se dibuja la escena; el estado vive en [animator]. */
@SuppressLint("ViewConstructor")
internal class SceneTextureView(
    context: Context,
    private val intro: Boolean,
    private val reducedMotion: Boolean,
    private val onFailed: () -> Unit,
) : TextureView(context), TextureView.SurfaceTextureListener {
    private val animator = SceneAnimator(intro = intro, reducedMotion = reducedMotion)
    private var renderThread: SceneThread? = null
    private var placement: PodPlacement? = null

    var resumed = true
        set(value) {
            field = value
            updateRunning()
        }

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    fun show(newPlacement: PodPlacement) {
        if (newPlacement == placement) return
        placement = newPlacement
        change { setPlacement(newPlacement) }
    }

    fun startDrag() = change { startDrag() }

    fun drag(radians: Float) = change { drag(radians) }

    fun endDrag(radiansPerSecond: Float) = change { endDrag(radiansPerSecond) }

    private inline fun change(action: SceneAnimator.() -> Unit) {
        synchronized(animator) { animator.action() }
        renderThread?.invalidate()
    }

    private fun updateRunning() {
        renderThread?.setRunning(resumed && windowVisibility == View.VISIBLE)
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateRunning()
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        renderThread = SceneThread(
            assets = context.applicationContext.assets,
            surfaceTexture = surface,
            animator = animator,
            continuous = !reducedMotion,
            calmStart = !intro,
            onFailed = { post { onFailed() } },
        )
        renderThread?.resize(width, height)
        updateRunning()
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        renderThread?.resize(width, height)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        val thread = renderThread ?: return true
        renderThread = null
        // El hilo de render libera la superficie cuando deja de usarla.
        thread.shutdown()
        return false
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
}
