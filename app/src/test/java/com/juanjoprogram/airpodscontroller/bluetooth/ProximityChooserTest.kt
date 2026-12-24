package com.juanjoprogram.airpodscontroller.bluetooth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProximityChooserTest {
    private val chooser = ProximityChooser()

    @Test
    fun picksTheStrongestAfterWaiting() {
        assertFalse(chooser.offer("vecino", -65, 0))
        assertFalse(chooser.offer("mio", -45, 500))
        assertFalse(chooser.offer("vecino", -65, 4_500))
        assertTrue(chooser.offer("mio", -45, 4_600))
    }

    @Test
    fun weakSignalsAreIgnored() {
        assertFalse(chooser.offer("lejos", -80, 0))
        assertFalse(chooser.offer("lejos", -80, 10_000))
    }

    @Test
    fun switchesOnlyWhenClearlyStrongerForAWhile() {
        chooser.offer("a", -60, 0)
        assertTrue(chooser.offer("a", -60, 4_000))
        // Apenas más fuerte: nunca cambia.
        for (t in 5_000L..20_000L step 1_000) {
            assertFalse(chooser.offer("b", -56, t))
            assertTrue(chooser.offer("a", -60, t))
        }
        // Claramente más fuerte: cambia al cabo de unos segundos.
        assertFalse(chooser.offer("c", -40, 21_000))
        assertTrue(chooser.offer("a", -60, 22_000))
        assertFalse(chooser.offer("c", -40, 23_000))
        assertTrue(chooser.offer("c", -40, 26_000))
        assertFalse(chooser.offer("a", -60, 26_100))
    }

    @Test
    fun replacesTheOneThatDisappears() {
        chooser.offer("a", -50, 0)
        assertTrue(chooser.offer("a", -50, 4_000))
        assertFalse(chooser.offer("b", -60, 5_000))
        assertFalse(chooser.offer("b", -60, 15_000))
        assertTrue(chooser.offer("b", -60, 20_000))
    }
}
