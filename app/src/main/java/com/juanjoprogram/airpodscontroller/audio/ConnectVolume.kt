package com.juanjoprogram.airpodscontroller.audio

import kotlin.math.roundToInt

/** «Volumen al conectar»: una sola vez por conexión. Solo cuentas, sin Android. */
class ConnectVolume {
    private var done = false

    /** true solo la primera vez que la música sale por Bluetooth en esta conexión. */
    fun shouldApply(bluetooth: Boolean): Boolean {
        if (!bluetooth || done) return false
        done = true
        return true
    }

    /** Termina la conexión. */
    fun reset() {
        done = false
    }

    companion object {
        /** Índice de volumen que hay que poner, sin pasar del límite de audición, o null si está apagado. */
        fun index(prefs: SoundPrefs, limit: HearingLimit, max: Int): Int? {
            if (!prefs.connectVolumeEnabled || max <= 0) return null
            val wanted = (max * prefs.connectVolumePercent.coerceIn(0, 100) / 100f).roundToInt()
            return if (limit.enabled) minOf(wanted, VolumeLimit.maxIndex(max, limit.percent)) else wanted
        }
    }
}
