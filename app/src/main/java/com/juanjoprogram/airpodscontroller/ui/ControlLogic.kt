package com.juanjoprogram.airpodscontroller.ui

import androidx.annotation.DrawableRes
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode
import kotlin.math.roundToInt

/** Lógica pura del control rápido. */

@DrawableRes
internal fun modeIcon(mode: ListeningMode?): Int = when (mode) {
    ListeningMode.OFF -> R.drawable.ic_mode_off
    ListeningMode.NOISE_CANCELLATION -> R.drawable.ic_mode_cancellation
    ListeningMode.TRANSPARENCY -> R.drawable.ic_mode_transparency
    ListeningMode.ADAPTIVE -> R.drawable.ic_mode_adaptive
    null -> R.drawable.ic_headphones
}

/** Parte llena de la barra (0 a 1) para un paso de volumen. */
internal fun volumeFraction(index: Int, min: Int, max: Int): Float =
    if (max <= min) 0f else ((index - min).toFloat() / (max - min)).coerceIn(0f, 1f)

/** Paso de volumen más cercano a una parte de la barra. */
internal fun volumeIndex(fraction: Float, min: Int, max: Int): Int =
    if (max <= min) min else min + (fraction.coerceIn(0f, 1f) * (max - min)).roundToInt()

/** Parte de la barra bajo el dedo; [x] se mide desde la izquierda. */
internal fun sliderFraction(x: Float, width: Float, rtl: Boolean = false): Float {
    if (width <= 0f) return 0f
    return ((if (rtl) width - x else x) / width).coerceIn(0f, 1f)
}
