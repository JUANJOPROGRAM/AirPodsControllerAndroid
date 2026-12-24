package com.juanjoprogram.airpodscontroller.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** Rebote elástico vertical al pasar de los extremos, como en iOS. */
private class RubberBandOverscroll : OverscrollEffect {
    private val pull = mutableFloatStateOf(0f)
    private var height = 0

    private fun visibleOffset() = rubberBand(pull.floatValue, height.toFloat())

    override fun applyToScroll(
        delta: Offset,
        source: NestedScrollSource,
        performScroll: (Offset) -> Offset,
    ): Offset {
        // Primero se deshace el estirón existente si el dedo vuelve.
        var relaxed = 0f
        val current = pull.floatValue
        if (current != 0f && delta.y != 0f && sign(delta.y) != sign(current)) {
            val next = if (abs(delta.y) >= abs(current)) 0f else current + delta.y
            relaxed = next - current
            pull.floatValue = next
        }
        val remaining = Offset(delta.x, delta.y - relaxed)
        val consumed = performScroll(remaining)
        if (source == NestedScrollSource.UserInput) {
            pull.floatValue += remaining.y - consumed.y
        }
        // En un lanzamiento no se reclama lo sobrante: así se detiene en el borde y rebota.
        val used = if (source == NestedScrollSource.UserInput) delta.y else relaxed + consumed.y
        return Offset(consumed.x, used)
    }

    override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
        // Con un estirón activo no se lanza el desplazamiento: solo se recupera.
        val left = if (pull.floatValue == 0f) velocity.y - performFling(velocity).y else 0f
        animate(
            initialValue = pull.floatValue,
            targetValue = 0f,
            initialVelocity = left * 0.3f,
            animationSpec = spring(dampingRatio = 0.85f, stiffness = 220f),
        ) { value, _ -> pull.floatValue = value }
    }

    override val isInProgress: Boolean get() = pull.floatValue != 0f

    override val node: DelegatableNode = object : androidx.compose.ui.Modifier.Node(), LayoutModifierNode {
        override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
            val placeable = measurable.measure(constraints)
            height = placeable.height
            return layout(placeable.width, placeable.height) {
                placeable.placeWithLayer(0, 0) { translationY = visibleOffset().roundToInt().toFloat() }
            }
        }
    }
}

/** null (comportamiento sin rebote) si las animaciones están desactivadas. */
@Composable
internal fun rememberRubberBandOverscroll(): OverscrollEffect? {
    val reduceMotion = rememberReduceMotion()
    return remember(reduceMotion) { if (reduceMotion) null else RubberBandOverscroll() }
}
