package com.juanjoprogram.airpodscontroller.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sqrt

/**
 * Movimiento de la gota de la barra, en pestañas. Avanza fotograma a fotograma hacia un destino
 * que puede cambiar en cada uno: así acompaña al dedo sin esperar a que se pare.
 */
internal class DropMotion(start: Float) {
    var position by mutableFloatStateOf(start)
        private set
    var velocity = 0f
        private set

    fun snap(target: Float) {
        position = target
        velocity = 0f
    }

    /** true cuando ya ha llegado y está quieta. */
    fun step(target: Float, seconds: Float, following: Boolean): Boolean {
        val stiffness = if (following) 2_000f else 320f
        val friction = 2f * sqrt(stiffness) * if (following) 0.9f else 0.72f
        val total = seconds.coerceIn(0f, 0.05f)
        val steps = ceil(total / 0.004f).toInt().coerceAtLeast(1)
        val dt = total / steps
        var next = position
        repeat(steps) {
            velocity += (stiffness * (target - next) - friction * velocity) * dt
            next += velocity * dt
        }
        if (abs(target - next) < 0.001f && abs(velocity) < 0.02f) {
            snap(target)
            return true
        }
        position = next
        return false
    }
}
