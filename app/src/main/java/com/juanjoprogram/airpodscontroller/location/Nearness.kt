package com.juanjoprogram.airpodscontroller.location

enum class Nearness { SIN_SENAL, LEJOS, CERCA, MUY_CERCA }

/**
 * Suaviza la señal y la convierte en cercanía. Con histéresis para que el texto no salte
 * entre dos niveles. Es orientativo: la señal no mide metros. Kotlin puro.
 */
class NearnessMeter(
    private val lostMs: Long = 8_000,
    private val hysteresisDb: Float = 4f,
) {
    private var smoothed = 0f
    private var lastAt: Long? = null
    private var level = Nearness.SIN_SENAL

    /** Señal suavizada de 0 (muy débil) a 1 (pegado), para la animación. */
    var strength = 0f
        private set

    fun offer(rssi: Int, nowMs: Long): Nearness {
        if (current(nowMs) == Nearness.SIN_SENAL) {
            smoothed = rssi.toFloat()
            level = classify(smoothed, 0f)
        } else {
            smoothed += (rssi - smoothed) * 0.3f
            level = classify(smoothed, hysteresisDb)
        }
        lastAt = nowMs
        strength = ((smoothed + 100f) / 60f).coerceIn(0f, 1f)
        return level
    }

    /** Nivel en [nowMs]: sin anuncios durante un rato, no hay señal. */
    fun current(nowMs: Long): Nearness {
        val last = lastAt
        if (last == null || nowMs - last > lostMs) {
            level = Nearness.SIN_SENAL
            strength = 0f
            lastAt = null
        }
        return level
    }

    private fun classify(rssi: Float, margin: Float): Nearness {
        // Para cambiar de nivel hay que pasar el límite por [margin].
        val veryNear = if (level == Nearness.MUY_CERCA) VERY_NEAR - margin else VERY_NEAR + margin
        val near = if (level >= Nearness.CERCA) NEAR - margin else NEAR + margin
        return when {
            rssi >= veryNear -> Nearness.MUY_CERCA
            rssi >= near -> Nearness.CERCA
            else -> Nearness.LEJOS
        }
    }

    private companion object {
        const val VERY_NEAR = -55f
        const val NEAR = -72f
    }
}
