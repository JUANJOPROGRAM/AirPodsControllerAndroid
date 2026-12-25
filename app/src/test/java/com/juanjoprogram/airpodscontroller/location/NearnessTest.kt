package com.juanjoprogram.airpodscontroller.location

import org.junit.Assert.assertEquals
import org.junit.Test

class NearnessTest {
    @Test
    fun clasificaPorLaSenal() {
        assertEquals(Nearness.MUY_CERCA, NearnessMeter().offer(-40, 0))
        assertEquals(Nearness.CERCA, NearnessMeter().offer(-65, 0))
        assertEquals(Nearness.LEJOS, NearnessMeter().offer(-90, 0))
    }

    @Test
    fun laHistéresisEvitaSaltos() {
        val meter = NearnessMeter()
        meter.offer(-57, 0)
        // Oscila alrededor del límite de «muy cerca» sin cambiar.
        repeat(10) { assertEquals(Nearness.CERCA, meter.offer(if (it % 2 == 0) -53 else -57, it * 100L)) }
        repeat(10) { meter.offer(-45, 2_000 + it * 100L) }
        assertEquals(Nearness.MUY_CERCA, meter.current(3_000))
        assertEquals(Nearness.MUY_CERCA, meter.offer(-58, 3_100))
    }

    @Test
    fun sinAnunciosNoHaySenal() {
        val meter = NearnessMeter()
        assertEquals(Nearness.SIN_SENAL, meter.current(0))
        meter.offer(-50, 1_000)
        assertEquals(Nearness.MUY_CERCA, meter.current(8_000))
        assertEquals(Nearness.SIN_SENAL, meter.current(10_000))
        assertEquals(0f, meter.strength)
    }
}
