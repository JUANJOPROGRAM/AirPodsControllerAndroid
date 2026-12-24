package com.juanjoprogram.airpodscontroller.bluetooth

/**
 * Elige el auricular propio entre los que se anuncian cerca. La dirección BLE es aleatoria,
 * así que manda la señal: la más fuerte, y solo se cambia si otra la supera con claridad un
 * rato o la elegida desaparece. Kotlin puro.
 */
class ProximityChooser(
    private val minRssi: Int = -70,
    private val marginDb: Int = 8,
    private val settleMs: Long = 4_000,
    private val switchMs: Long = 5_000,
    private val lostMs: Long = 15_000,
) {
    private class Seen(var rssi: Int, var at: Long)

    private val seen = mutableMapOf<String, Seen>()
    private var chosen: String? = null
    private var waitingSince = 0L
    private var challenger: String? = null
    private var challengedSince = 0L

    /** Devuelve true si el anuncio es del auricular elegido. */
    fun offer(id: String, rssi: Int, nowMs: Long): Boolean {
        seen.values.removeAll { nowMs - it.at > lostMs }
        if (chosen !in seen.keys) chosen = null
        if (rssi < minRssi) return false
        if (seen.isEmpty()) waitingSince = nowMs
        val entry = seen[id]
        if (entry == null) {
            seen[id] = Seen(rssi, nowMs)
        } else {
            // Media suavizada para que un pico aislado no decida.
            entry.rssi = (entry.rssi + rssi) / 2
            entry.at = nowMs
        }

        val best = seen.maxBy { it.value.rssi }
        val current = chosen
        if (current == null) {
            challenger = null
            // Una breve espera para oír a todos antes de elegir.
            if (nowMs - waitingSince < settleMs) return false
            chosen = best.key
        } else if (best.key != current && best.value.rssi >= seen.getValue(current).rssi + marginDb) {
            if (challenger != best.key) {
                challenger = best.key
                challengedSince = nowMs
            } else if (nowMs - challengedSince >= switchMs) {
                chosen = best.key
                challenger = null
            }
        } else {
            challenger = null
        }
        return id == chosen
    }

    fun reset() {
        seen.clear()
        chosen = null
        challenger = null
    }
}
