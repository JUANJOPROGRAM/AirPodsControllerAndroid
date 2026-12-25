package com.juanjoprogram.airpodscontroller.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoudVolumeMonitorTest {
    private val monitor = LoudVolumeMonitor()

    private fun at(ms: Long, current: Int = 15, music: Boolean = true) =
        monitor.update(ms, current = current, max = 15, musicActive = music)

    @Test
    fun altoDesdeEl85PorCiento() {
        assertFalse(LoudVolumeMonitor.isLoud(12, 15))
        assertTrue(LoudVolumeMonitor.isLoud(13, 15))
        assertFalse(LoudVolumeMonitor.isLoud(84, 100))
        assertTrue(LoudVolumeMonitor.isLoud(85, 100))
        assertFalse(LoudVolumeMonitor.isLoud(0, 0))
    }

    @Test
    fun avisaTrasCincoSegundosSeguidos() {
        assertEquals(LoudVolumeMonitor.Check(waitMs = 5_000), at(1_000))
        assertEquals(LoudVolumeMonitor.Check(waitMs = 1), at(5_999))
        assertEquals(LoudVolumeMonitor.Check(alert = true), at(6_000))
    }

    @Test
    fun sinMusicaNoCuentaNiEspera() {
        assertEquals(LoudVolumeMonitor.Check(), at(0, music = false))
        at(1_000)
        assertEquals(LoudVolumeMonitor.Check(), at(3_000, music = false))
        assertEquals(LoudVolumeMonitor.Check(waitMs = 5_000), at(4_000))
    }

    @Test
    fun bajarReiniciaLaCuenta() {
        at(0)
        assertEquals(LoudVolumeMonitor.Check(), at(4_000, current = 12))
        assertEquals(LoudVolumeMonitor.Check(waitMs = 5_000), at(5_000))
    }

    @Test
    fun noRepiteSiElVolumenNoBaja() {
        at(0)
        assertTrue(at(5_000).alert)
        assertEquals(LoudVolumeMonitor.Check(), at(3_600_000))
        // Pausar la música no cuenta como bajar.
        at(3_600_001, music = false)
        assertEquals(LoudVolumeMonitor.Check(), at(3_700_000))
    }

    @Test
    fun entreAvisosPasanDiezMinutos() {
        at(0)
        assertTrue(at(5_000).alert)
        at(10_000, current = 10)
        assertEquals(LoudVolumeMonitor.Check(waitMs = 585_000), at(20_000))
        assertFalse(at(604_999).alert)
        assertTrue(at(605_000).alert)
    }

    @Test
    fun trasDiezMinutosSiguePidiendoCincoSegundos() {
        at(0)
        at(5_000)
        at(10_000, current = 10)
        assertEquals(LoudVolumeMonitor.Check(waitMs = 5_000), at(700_000))
        assertTrue(at(705_000).alert)
    }

    @Test
    fun bajaAlSetentaPorCientoSinSubir() {
        assertEquals(10, LoudVolumeMonitor.loweredIndex(current = 15, max = 15))
        assertEquals(70, LoudVolumeMonitor.loweredIndex(current = 100, max = 100))
        assertEquals(1, LoudVolumeMonitor.loweredIndex(current = 2, max = 2))
        assertNull(LoudVolumeMonitor.loweredIndex(current = 10, max = 15))
        assertNull(LoudVolumeMonitor.loweredIndex(current = 3, max = 15))
        assertNull(LoudVolumeMonitor.loweredIndex(current = 0, max = 15))
    }
}
