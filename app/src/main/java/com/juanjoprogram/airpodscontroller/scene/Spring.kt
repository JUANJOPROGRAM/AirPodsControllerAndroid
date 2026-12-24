package com.juanjoprogram.airpodscontroller.scene

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil

/**
 * Muelle amortiguado al estilo iOS: [response] es el periodo en segundos y [damping] la fracción
 * de amortiguamiento. Cambiar [target] a media animación conserva posición y velocidad.
 */
class Spring(
    var value: Float,
    private val response: Float,
    private val damping: Float,
) {
    var target: Float = value
    var velocity: Float = 0f

    fun step(dt: Float) {
        if (dt <= 0f) return
        val omega = (2.0 * PI).toFloat() / response
        // Subpasos cortos: estable aunque se pierdan fotogramas.
        val steps = ceil(dt / MAX_STEP).toInt().coerceAtLeast(1)
        val h = dt / steps
        repeat(steps) {
            velocity += (omega * omega * (target - value) - 2f * damping * omega * velocity) * h
            value += velocity * h
        }
        if (abs(target - value) < REST && abs(velocity) < REST * 10f) snap()
    }

    fun snap(to: Float = target) {
        target = to
        value = to
        velocity = 0f
    }

    private companion object {
        const val MAX_STEP = 1f / 240f
        const val REST = 0.0005f
    }
}
