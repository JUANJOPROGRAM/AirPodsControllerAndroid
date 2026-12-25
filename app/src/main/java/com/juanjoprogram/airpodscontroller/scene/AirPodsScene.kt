package com.juanjoprogram.airpodscontroller.scene

import android.provider.Settings
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.juanjoprogram.airpodscontroller.R

/**
 * Estuche y audífonos en 3D. Se gira arrastrando en horizontal.
 *
 * @param placement dónde está cada audífono y si el estuche está abierto; lo desconocido se conserva.
 * @param intro true: aparece cerrado y luego se abre; false: empieza ya colocado.
 */
@Composable
fun AirPodsScene(
    placement: PodPlacement,
    modifier: Modifier = Modifier,
    intro: Boolean = true,
) {
    val context = LocalContext.current
    val reducedMotion = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    var failed by remember { mutableStateOf(false) }
    var view by remember { mutableStateOf<SceneTextureView?>(null) }

    // La descripción sigue a lo que se ve: un dato desconocido no lo cambia.
    val shown = remember { LastKnown() }
    val description = stringResource(shown.describe(placement))

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { view?.resumed = false }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { view?.resumed = true }

    Box(
        modifier = modifier
            // Capa propia: cada fotograma del 3D no obliga a redibujar el resto de la pantalla.
            .graphicsLayer {}
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                val tracker = VelocityTracker()
                val radiansPerPixel = RADIANS_PER_DP / density
                detectHorizontalDragGestures(
                    onDragStart = {
                        tracker.resetTracking()
                        view?.startDrag()
                    },
                    onDragEnd = { view?.endDrag(tracker.calculateVelocity().x * radiansPerPixel) },
                    onDragCancel = { view?.endDrag(0f) },
                ) { change, amount ->
                    tracker.addPosition(change.uptimeMillis, change.position)
                    change.consume()
                    view?.drag(amount * radiansPerPixel)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (failed) {
            StaticIllustration()
        } else {
            AndroidView(
                factory = { viewContext ->
                    SceneTextureView(viewContext, intro, reducedMotion) { failed = true }.also { view = it }
                },
                modifier = Modifier.matchParentSize(),
                update = { it.show(placement) },
                onRelease = { view = null },
            )
        }
    }
}

private class LastKnown {
    private var left = PodSlot.UNKNOWN
    private var right = PodSlot.UNKNOWN
    private var open = false

    fun describe(placement: PodPlacement): Int {
        if (placement.left != PodSlot.UNKNOWN) left = placement.left
        if (placement.right != PodSlot.UNKNOWN) right = placement.right
        placement.open?.let { open = it }
        return when {
            !open -> R.string.scene_closed
            left == PodSlot.OUT && right == PodSlot.OUT -> R.string.scene_both_out
            left == PodSlot.OUT -> R.string.scene_left_out
            right == PodSlot.OUT -> R.string.scene_right_out
            left == PodSlot.IN_CASE && right == PodSlot.IN_CASE -> R.string.scene_both_in_case
            else -> R.string.scene_waiting
        }
    }
}

/** Alternativa si OpenGL no está disponible. */
@Composable
private fun StaticIllustration() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(1f, -1f).forEach { mirror ->
            Icon(
                painter = painterResource(R.drawable.ic_earbud),
                contentDescription = null,
                modifier = Modifier.size(56.dp).graphicsLayer { scaleX = mirror },
                tint = Color.White,
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_case),
            contentDescription = null,
            modifier = Modifier.size(72.dp),
            tint = Color.LightGray,
        )
    }
}

private const val RADIANS_PER_DP = 0.012f
