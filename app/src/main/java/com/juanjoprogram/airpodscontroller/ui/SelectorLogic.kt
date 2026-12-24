package com.juanjoprogram.airpodscontroller.ui

import com.juanjoprogram.airpodscontroller.protocol.BudBattery
import com.juanjoprogram.airpodscontroller.protocol.ChargeStatus
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** Lógica pura de la interfaz, separada para poder probarla en la JVM. */

/** Modo sobre el que debe estar el indicador: lo recién tocado, lo pendiente o lo confirmado. */
internal fun indicatorTarget(
    requested: ListeningMode?,
    pending: ListeningMode?,
    current: ListeningMode?,
): ListeningMode? = requested ?: pending ?: current

/**
 * Posición continua (en segmentos, 0 = primero) del indicador centrado bajo el dedo.
 * [x] se mide desde la izquierda; [rtl] invierte el orden.
 */
internal fun segmentPosition(x: Float, width: Float, count: Int, rtl: Boolean = false): Float {
    if (width <= 0f || count <= 0) return 0f
    val logicalX = if (rtl) width - x else x
    return (logicalX / (width / count) - 0.5f).coerceIn(0f, (count - 1).toFloat())
}

/** Segmento más cercano a una posición continua. */
internal fun nearestSegment(position: Float, count: Int): Int =
    position.roundToInt().coerceIn(0, (count - 1).coerceAtLeast(0))

/** Factor para que la palabra más larga de las etiquetas quepa en su segmento sin partirse. */
internal fun labelScale(widestWord: Float, available: Float, minScale: Float = 0.6f): Float =
    if (widestWord <= 0f || available >= widestWord) 1f else (available / widestWord).coerceAtLeast(minScale)

/** Desplazamiento elástico visible para un arrastre [distance] más allá del borde. */
internal fun rubberBand(distance: Float, dimension: Float): Float {
    if (dimension <= 0f) return 0f
    val magnitude = abs(distance)
    return sign(distance) * (1f - 1f / (magnitude * 0.55f / dimension + 1f)) * dimension
}

/** Nivel mostrable, o null si el componente está ausente o el dato no tiene sentido. */
internal fun visibleBatteryLevel(bud: BudBattery?): Int? =
    bud?.level?.takeIf { bud.status != ChargeStatus.DISCONNECTED && it in 0..100 }
