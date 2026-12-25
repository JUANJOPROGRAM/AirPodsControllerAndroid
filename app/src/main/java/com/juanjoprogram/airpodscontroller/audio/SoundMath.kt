package com.juanjoprogram.airpodscontroller.audio

import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Cuentas del ecualizador y de cada audífono. Sin Android. */
object SoundMath {
    /** Frecuencia central de cada banda, en Hz. */
    val BANDS = listOf(31f, 62f, 125f, 250f, 500f, 1_000f, 2_000f, 4_000f, 8_000f, 16_000f)
    const val MAX_GAIN = 12f
    const val GAIN_STEP = 0.5f
    const val MIN_LEVEL_DB = -60f
    private const val LAST_CUTOFF = 20_000f

    /** DynamicsProcessing define cada banda por donde termina: la media geométrica con la siguiente. */
    val CUTOFFS: List<Float> = BANDS.zipWithNext { a, b -> sqrt(a * b) } + LAST_CUTOFF

    /** Ganancia dentro de ±12 dB y en pasos de 0,5. */
    fun sanitizeGain(gain: Float): Float =
        if (gain.isNaN()) 0f else (gain.coerceIn(-MAX_GAIN, MAX_GAIN) / GAIN_STEP).roundToInt() * GAIN_STEP

    /** Bajada previa que compensa la subida más alta para no saturar. */
    fun preamp(gains: List<Float>): Float {
        val boost = gains.maxOrNull() ?: 0f
        return if (boost > 0f) -boost else 0f
    }

    /** Nivel de un audífono en dB: curva cuadrática (50 % son unos -12 dB), nunca bajo -60. */
    fun percentToDb(percent: Int): Float {
        val fraction = percent.coerceIn(0, 100) / 100f
        if (fraction <= 0f) return MIN_LEVEL_DB
        return (40f * log10(fraction)).coerceAtLeast(MIN_LEVEL_DB)
    }

    /** Ganancia a una frecuencia cualquiera, interpolando en escala logarítmica entre las 10 bandas. */
    fun gainAt(hz: Float, gains: List<Float>): Float {
        if (hz <= BANDS.first()) return gains.first()
        if (hz >= BANDS.last()) return gains.last()
        val next = BANDS.indexOfFirst { it >= hz }
        val low = BANDS[next - 1]
        val part = ln(hz / low) / ln(BANDS[next] / low)
        return gains[next - 1] + (gains[next] - gains[next - 1]) * part
    }
}

/** Lo que hay que escribir en el efecto. */
data class SoundPlan(val gains: List<Float>, val leftDb: Float, val rightDb: Float) {
    /** Nada que cambiar: no hace falta crear ningún efecto. */
    val isNeutral: Boolean get() = gains.all { it == 0f } && leftDb == 0f && rightDb == 0f

    /** Ganancia de entrada del canal: 0 es el izquierdo y 1 el derecho. */
    fun inputGain(channel: Int): Float = SoundMath.preamp(gains) + if (channel == 0) leftDb else rightDb

    companion object {
        fun from(prefs: SoundPrefs) = SoundPlan(
            gains = if (prefs.eqEnabled) prefs.gains else List(SoundMath.BANDS.size) { 0f },
            leftDb = SoundMath.percentToDb(prefs.left),
            rightDb = SoundMath.percentToDb(prefs.right),
        )
    }
}
