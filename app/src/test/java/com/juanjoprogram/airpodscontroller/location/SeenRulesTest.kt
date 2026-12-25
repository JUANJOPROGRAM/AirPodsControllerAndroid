package com.juanjoprogram.airpodscontroller.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SeenRulesTest {
    private fun seen(lat: Double = 48.8584, accuracy: Float = 20f, time: Long = 0, event: SeenEvent = SeenEvent.EN_USO) =
        LastSeen(lat, 2.2945, accuracy, time, event)

    @Test
    fun fusionaPuntosAMenosDe60Metros() {
        val first = seen(accuracy = 10f)
        // 0,0003 grados de latitud son unos 33 m.
        val second = seen(lat = 48.8587, accuracy = 30f, time = 5_000, event = SeenEvent.DESCONECTADO)
        val history = SeenHistory.add(listOf(first), second)
        assertEquals(1, history.size)
        assertEquals(5_000L, history[0].timeMs)
        assertEquals(SeenEvent.DESCONECTADO, history[0].event)
        // Se queda la posición más precisa.
        assertEquals(48.8584, history[0].lat, 1e-9)
    }

    @Test
    fun soloConservaLaMasReciente() {
        var history = emptyList<LastSeen>()
        repeat(25) { history = SeenHistory.add(history, seen(lat = 48.0 + it * 0.01, time = it * 1_000L)) }
        assertEquals(1, history.size)
        assertEquals(24_000L, history.first().timeMs)
    }

    @Test
    fun ignoraUnaPosicionMalaSiHayOtraRecienteMejor() {
        val good = listOf(seen())
        val bad = seen(lat = 48.9, accuracy = 900f, time = 60_000)
        assertEquals(good, SeenHistory.add(good, bad))
        // Pasado un rato ya sirve.
        val later = bad.copy(timeMs = SeenHistory.RECENT_MS + 1)
        assertEquals(listOf(later), SeenHistory.add(good, later))
    }

    @Test
    fun ignoraAvisosAtrasadosYPosicionesImposibles() {
        val history = listOf(seen(time = 10_000))
        assertEquals(history, SeenHistory.add(history, seen(lat = 49.0, time = 5_000)))
        assertEquals(history, SeenHistory.add(history, seen(lat = 120.0, time = 20_000)))
    }

    @Test
    fun codificaYDescodificaIgnorandoLineasDanadas() {
        val history = listOf(seen(time = 2), seen(lat = -33.4, time = 1, event = SeenEvent.CONECTADO))
        assertEquals(history, SeenHistory.decode(SeenHistory.encode(history) + "\nbasura;1;2"))
    }

    @Test
    fun elTextoNoMuestraCoordenadas() {
        assertFalse(seen().toString().contains("48"))
    }

    @Test
    fun distanciaConocida() {
        // Torre Eiffel a Notre-Dame: unos 4,1 km.
        assertEquals(4_100.0, distanceMeters(48.8584, 2.2945, 48.8530, 2.3499), 100.0)
    }

    @Test
    fun tiempoRelativo() {
        assertEquals(Age.Now, ageOf(0, 59_999))
        assertEquals(Age.Minutes(12), ageOf(0, 12 * 60_000L))
        assertEquals(Age.Hours(3), ageOf(0, 3 * 3_600_000L + 5))
        assertEquals(Age.Days(2), ageOf(0, 49 * 3_600_000L))
        assertEquals(Age.Now, ageOf(10_000, 0))
    }
}
