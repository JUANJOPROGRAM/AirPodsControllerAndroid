package com.juanjoprogram.airpodscontroller.audio

/** Cálculo del límite de volumen. Solo cuentas, sin Android. */
object VolumeLimit {
    const val MIN_PERCENT = 30
    const val MAX_PERCENT = 95
    const val STEP_PERCENT = 5
    const val DEFAULT_PERCENT = 80

    /** Deja el porcentaje dentro del rango y en el paso de 5 más cercano. */
    fun sanitizePercent(percent: Int): Int {
        val inRange = percent.coerceIn(MIN_PERCENT, MAX_PERCENT)
        return MIN_PERCENT + (inRange - MIN_PERCENT + STEP_PERCENT / 2) / STEP_PERCENT * STEP_PERCENT
    }

    /** Índice más alto permitido: se redondea hacia abajo y nunca es menor que 1. */
    fun maxIndex(max: Int, percent: Int): Int = (max * sanitizePercent(percent) / 100).coerceAtLeast(1)

    /** Índice al que hay que bajar, o null si no hay que tocar nada. Nunca sube el volumen. */
    fun target(enabled: Boolean, current: Int, max: Int, percent: Int): Int? {
        if (!enabled) return null
        val limit = maxIndex(max, percent)
        return limit.takeIf { current > it }
    }
}
