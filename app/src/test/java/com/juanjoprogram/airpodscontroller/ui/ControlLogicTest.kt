package com.juanjoprogram.airpodscontroller.ui

import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode
import org.junit.Assert.assertEquals
import org.junit.Test

class ControlLogicTest {
    @Test
    fun cadaModoTieneSuIcono() {
        assertEquals(R.drawable.ic_mode_adaptive, modeIcon(ListeningMode.ADAPTIVE))
        assertEquals(R.drawable.ic_headphones, modeIcon(null))
        assertEquals(ListeningMode.entries.size, ListeningMode.entries.map { modeIcon(it) }.toSet().size)
    }

    @Test
    fun elVolumenPasaDeBarraAPasoYVuelve() {
        for (index in 0..15) assertEquals(index, volumeIndex(volumeFraction(index, 0, 15), 0, 15))
        assertEquals(1, volumeIndex(0f, 1, 15))
        assertEquals(15, volumeIndex(2f, 0, 15))
        assertEquals(0f, volumeFraction(3, 5, 5), 0f)
        assertEquals(5, volumeIndex(0.5f, 5, 5))
    }

    @Test
    fun laBarraSigueAlDedo() {
        assertEquals(0.25f, sliderFraction(50f, 200f), 0f)
        assertEquals(0.75f, sliderFraction(50f, 200f, rtl = true), 0f)
        assertEquals(1f, sliderFraction(300f, 200f), 0f)
        assertEquals(0f, sliderFraction(10f, 0f), 0f)
    }
}
