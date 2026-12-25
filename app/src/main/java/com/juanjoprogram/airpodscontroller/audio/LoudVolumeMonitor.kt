package com.juanjoprogram.airpodscontroller.audio

/** Decide cuándo avisar de que el volumen está muy alto. Solo cuentas, sin Android. */
class LoudVolumeMonitor {
    /** [alert]: avisar ya. [waitMs]: cuánto falta para volver a comprobar, o null si no hace falta. */
    data class Check(val alert: Boolean = false, val waitMs: Long? = null)

    private var loudSince: Long? = null
    private var lastAlert: Long? = null

    /** Tras un aviso no hay otro hasta que el volumen baje del umbral. */
    private var armed = true

    fun update(nowMs: Long, current: Int, max: Int, musicActive: Boolean): Check {
        if (!isLoud(current, max)) {
            loudSince = null
            armed = true
            return Check()
        }
        if (!musicActive) {
            loudSince = null
            return Check()
        }
        if (!armed) return Check()
        val since = loudSince ?: nowMs.also { loudSince = it }
        val due = maxOf(since + SUSTAIN_MS, lastAlert?.let { it + REPEAT_MS } ?: 0L)
        if (nowMs < due) return Check(waitMs = due - nowMs)
        armed = false
        loudSince = null
        lastAlert = nowMs
        return Check(alert = true)
    }

    companion object {
        const val LOUD_PERCENT = 85
        const val LOWERED_PERCENT = 70
        const val SUSTAIN_MS = 5_000L
        const val REPEAT_MS = 10 * 60_000L

        /** Con enteros: el volumen llega al 85 % del máximo. */
        fun isLoud(current: Int, max: Int): Boolean = max > 0 && current * 100 >= max * LOUD_PERCENT

        /** Índice al que baja «Bajar volumen», o null si ya está por debajo. Nunca sube. */
        fun loweredIndex(current: Int, max: Int): Int? =
            (max * LOWERED_PERCENT / 100).coerceAtLeast(1).takeIf { current > it }
    }
}
