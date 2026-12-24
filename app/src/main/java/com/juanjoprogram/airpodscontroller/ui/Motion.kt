package com.juanjoprogram.airpodscontroller.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.flow.collectLatest

/** true si el sistema tiene las animaciones desactivadas. */
@Composable
internal fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** 1 en cuanto se pulsa; vuelve a 0 en 250 ms al soltar. */
@Composable
private fun rememberPressProgress(source: InteractionSource): State<Float> {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(source) {
        source.interactions.collectLatest { interaction ->
            if (interaction is PressInteraction.Press) {
                progress.snapTo(1f)
            } else if (interaction is PressInteraction.Release || interaction is PressInteraction.Cancel) {
                progress.animateTo(0f, tween(durationMillis = 250))
            }
        }
    }
    return progress.asState()
}

/** El elemento encoge hasta [pressedScale] con muelle mientras se pulsa. */
@Composable
internal fun rememberPressScale(source: InteractionSource, pressedScale: Float): State<Float> {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(source, pressedScale) {
        // Sin collectLatest: un toque muy corto completa la bajada antes de volver.
        source.interactions.collect { interaction ->
            if (interaction is PressInteraction.Press) {
                scale.animateTo(pressedScale, spring(stiffness = Spring.StiffnessHigh))
            } else if (interaction is PressInteraction.Release || interaction is PressInteraction.Cancel) {
                scale.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium))
            }
        }
    }
    return scale.asState()
}

enum class PressStyle {
    /** Filas: el fondo se aclara al instante. */
    Row,

    /** Botones: escala 0,97 y algo de transparencia. */
    Button,
}

/** Pulsación al estilo iOS, sin onda. */
fun Modifier.iosClickable(
    style: PressStyle = PressStyle.Row,
    enabled: Boolean = true,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val press = rememberPressProgress(source)
    val feedback = when (style) {
        PressStyle.Row -> Modifier.drawBehind { drawRect(Color.White.copy(alpha = 0.10f * press.value)) }
        PressStyle.Button -> Modifier.graphicsLayer {
            val scale = 1f - 0.03f * press.value
            scaleX = scale
            scaleY = scale
            alpha = 1f - 0.25f * press.value
        }
    }
    feedback.clickable(
        interactionSource = source,
        indication = null,
        enabled = enabled,
        role = role,
        onClick = onClick,
    )
}
