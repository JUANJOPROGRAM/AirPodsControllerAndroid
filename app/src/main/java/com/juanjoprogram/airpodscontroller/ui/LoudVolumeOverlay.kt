package com.juanjoprogram.airpodscontroller.ui

import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import androidx.annotation.MainThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlin.math.roundToInt

private const val TAG = "LoudVolumeOverlay"
private const val AUTO_CLOSE_MS = 8_000

/** Por si la animación de salida no llega a terminar (pantalla apagada). */
private const val REMOVE_FALLBACK_MS = 800L
private const val MAX_WIDTH_DP = 420
private const val SIDE_MARGIN_DP = 10

/** Ventana superpuesta con el cartel: no quita el foco, así no pausa vídeos ni juegos. */
@MainThread
class LoudVolumeOverlay(private val context: Context, private val onLower: () -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private var window: CardWindow? = null

    val isShowing: Boolean get() = window != null

    /** false si Android no deja poner la ventana. */
    fun show(): Boolean {
        remove()
        val windowContext = overlayContext()
        val manager = windowContext.getSystemService(WindowManager::class.java)
        val card = CardWindow(manager, ComposeView(windowContext))
        card.view.setContent {
            AirPodsTheme {
                LoudVolumeCard(
                    visible = card.visible,
                    onLower = onLower,
                    onDismiss = ::dismiss,
                    onGone = { if (window === card) remove() },
                )
            }
        }
        card.view.setViewTreeLifecycleOwner(card)
        card.view.setViewTreeSavedStateRegistryOwner(card)
        card.create()
        try {
            manager.addView(card.view, layoutParams(windowContext))
        } catch (e: RuntimeException) {
            Log.w(TAG, "No se pudo mostrar el cartel", e)
            card.destroy()
            return false
        }
        window = card
        handler.postDelayed(::dismiss, card, autoCloseMs().toLong())
        return true
    }

    /** Sale hacia arriba y después se quita la ventana. */
    fun dismiss() {
        val card = window ?: return
        if (!card.visible) return
        card.visible = false
        handler.removeCallbacksAndMessages(card)
        handler.postDelayed(::remove, card, REMOVE_FALLBACK_MS)
    }

    private fun remove() {
        val card = window ?: return
        window = null
        handler.removeCallbacksAndMessages(card)
        card.destroy()
        try {
            card.manager.removeViewImmediate(card.view)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "El cartel ya no estaba", e)
        }
    }

    private fun overlayContext(): Context {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return context
        val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        return context.createDisplayContext(display)
            .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    }

    private fun layoutParams(windowContext: Context): WindowManager.LayoutParams {
        val metrics = windowContext.resources.displayMetrics
        fun px(dp: Int) = (dp * metrics.density).roundToInt()
        val params = WindowManager.LayoutParams(
            minOf(metrics.widthPixels - 2 * px(SIDE_MARGIN_DP), px(MAX_WIDTH_DP)),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        params.windowAnimations = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Debajo de la barra de estado y del recorte, aunque la barra esté oculta.
            params.fitInsetsTypes = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            params.isFitInsetsIgnoringVisibility = true
        } else {
            params.y = statusBarHeight(windowContext)
        }
        return params
    }

    private fun statusBarHeight(windowContext: Context): Int {
        val resources = windowContext.resources
        // Antes de Android 11 no hay otra forma de saberlo desde una ventana sin crear.
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    /** 8 segundos, o más si así se pide en los ajustes de accesibilidad. */
    private fun autoCloseMs(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return AUTO_CLOSE_MS
        return context.getSystemService(AccessibilityManager::class.java).getRecommendedTimeoutMillis(
            AUTO_CLOSE_MS,
            AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS,
        )
    }

    /** La ventana con su ciclo de vida: Compose lo necesita fuera de una actividad. */
    private class CardWindow(val manager: WindowManager, val view: ComposeView) :
        LifecycleOwner, SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val savedState = SavedStateRegistryController.create(this)
        var visible by mutableStateOf(true)

        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

        fun create() {
            savedState.performRestore(null)
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun destroy() {
            registry.currentState = Lifecycle.State.DESTROYED
            view.disposeComposition()
        }
    }
}
