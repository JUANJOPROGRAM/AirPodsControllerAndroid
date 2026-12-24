package com.juanjoprogram.airpodscontroller.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VolumeLimitTest {
    @Test
    fun redondeaHaciaAbajo() {
        assertEquals(12, VolumeLimit.maxIndex(max = 15, percent = 80))
        assertEquals(14, VolumeLimit.maxIndex(max = 15, percent = 95))
        assertEquals(7, VolumeLimit.maxIndex(max = 15, percent = 50))
        // Con decimales, 100 * 0,7 podría quedarse en 69.
        assertEquals(70, VolumeLimit.maxIndex(max = 100, percent = 70))
    }

    @Test
    fun elLimiteNuncaEsMenorQueUno() {
        assertEquals(1, VolumeLimit.maxIndex(max = 1, percent = 30))
        assertEquals(1, VolumeLimit.maxIndex(max = 3, percent = 30))
    }

    @Test
    fun bajaHastaElLimite() {
        assertEquals(12, VolumeLimit.target(enabled = true, current = 15, max = 15, percent = 80))
    }

    @Test
    fun nuncaSube() {
        assertNull(VolumeLimit.target(enabled = true, current = 12, max = 15, percent = 80))
        assertNull(VolumeLimit.target(enabled = true, current = 5, max = 15, percent = 80))
        assertNull(VolumeLimit.target(enabled = true, current = 0, max = 15, percent = 30))
    }

    @Test
    fun desactivadoNoHaceNada() {
        assertNull(VolumeLimit.target(enabled = false, current = 15, max = 15, percent = 30))
    }

    @Test
    fun saneaElPorcentaje() {
        assertEquals(30, VolumeLimit.sanitizePercent(-10))
        assertEquals(30, VolumeLimit.sanitizePercent(0))
        assertEquals(95, VolumeLimit.sanitizePercent(100))
        assertEquals(95, VolumeLimit.sanitizePercent(Int.MAX_VALUE))
        assertEquals(80, VolumeLimit.sanitizePercent(82))
        assertEquals(85, VolumeLimit.sanitizePercent(83))
        assertEquals(VolumeLimit.maxIndex(20, 95), VolumeLimit.maxIndex(20, 500))
    }
}
