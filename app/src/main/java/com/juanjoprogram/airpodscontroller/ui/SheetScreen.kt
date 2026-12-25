package com.juanjoprogram.airpodscontroller.ui

import android.view.Window
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Posición de la hoja en píxeles (0 = abierta), con sus muelles. */
private class SheetMotion(private val scope: CoroutineScope, private val hidden: Float) {
    var offset by mutableFloatStateOf(hidden)
        private set
    var height = 0
    private var job: Job? = null
    private var closing = false

    /** Cuánto se ve la hoja, de 0 a 1. */
    val visibility: Float
        get() = if (height > 0) (1f - offset / height).coerceIn(0f, 1f) else 0f

    fun open() {
        closing = false
        // Que la entrada empiece justo bajo la hoja, no al fondo de la pantalla.
        if (height > 0) offset = offset.coerceAtMost(height * 1.15f)
        settle(0f, 0f, stiffness = 280f, damping = 0.86f)
    }

    fun close(velocity: Float = 0f, onClosed: () -> Unit) {
        if (closing) return
        closing = true
        val target = if (height > 0) height * 1.15f else hidden
        settle(target, velocity, stiffness = 420f, damping = 1f, onClosed)
    }

    /** Devuelve la parte del arrastre que mueve la hoja. */
    fun drag(delta: Float): Float {
        if (closing) return 0f
        val next = (offset + delta).coerceAtLeast(0f)
        val used = next - offset
        if (used != 0f) {
            job?.cancel()
            offset = next
        }
        return used
    }

    /** Al soltar: cierra si se ha bajado bastante o con impulso. */
    fun release(velocity: Float, onClosed: () -> Unit) {
        if (offset > height * 0.3f || velocity > 1200f) close(velocity, onClosed) else open()
    }

    private fun settle(
        target: Float,
        velocity: Float,
        stiffness: Float,
        damping: Float,
        onEnd: () -> Unit = {},
    ) {
        job?.cancel()
        job = scope.launch {
            animate(
                initialValue = offset,
                targetValue = target,
                initialVelocity = velocity,
                animationSpec = spring(dampingRatio = damping, stiffness = stiffness, visibilityThreshold = 1f),
            ) { value, _ -> offset = value }
            onEnd()
        }
    }
}

/**
 * Hoja inferior al estilo iOS: entra desde abajo y se cierra deslizando, tocando fuera o con Atrás.
 * [content] recibe la función que la cierra con animación. [openRequest] nuevo la vuelve a abrir.
 */
@Composable
internal fun SheetScreen(
    openRequest: Int,
    window: Window,
    onClosed: () -> Unit,
    content: @Composable (close: () -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val windowHeight = LocalWindowInfo.current.containerSize.height
    val fallbackHeight = with(LocalDensity.current) { 900.dp.toPx() }
    val motion = remember {
        SheetMotion(scope, if (windowHeight > 0) windowHeight.toFloat() else fallbackHeight)
    }
    val close = { motion.close(onClosed = onClosed) }
    val dragToClose = remember(motion, onClosed) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Al volver hacia arriba se recoloca la hoja antes de desplazar el contenido.
                if (source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
                return Offset(0f, motion.drag(available.y))
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                return Offset(0f, motion.drag(available.y))
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (motion.offset <= 0f) return Velocity.Zero
                motion.release(available.y, onClosed)
                return available
            }
        }
    }

    LaunchedEffect(openRequest) {
        // Un fotograma para que la hoja ya esté medida.
        withFrameNanos { }
        motion.open()
    }
    // El oscurecido del fondo acompaña a la hoja.
    LaunchedEffect(window) {
        snapshotFlow { motion.visibility }.collect { window.setDimAmount(DIM * it) }
    }
    BackHandler { close() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { close() } }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .onSizeChanged { motion.height = it.height }
                .graphicsLayer { translationY = motion.offset }
                // Los toques dentro de la hoja no la cierran.
                .pointerInput(Unit) { detectTapGestures { } }
                .nestedScroll(dragToClose),
            shape = RoundedCornerShape(42.dp),
            color = AirPodsColors.Card,
        ) {
            content(close)
        }
    }
}

private const val DIM = 0.6f
