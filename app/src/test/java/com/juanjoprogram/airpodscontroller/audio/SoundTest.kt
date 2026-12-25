package com.juanjoprogram.airpodscontroller.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class SoundTest {
    private val flat = List(10) { 0f }

    private fun read(
        preset: String? = null,
        custom: String? = null,
        left: Int = 100,
        right: Int = 100,
        connectPercent: Int = 50,
    ) = SoundPrefs.read(false, preset, custom, left, right, false, connectPercent)

    @Test
    fun cadaBandaTerminaEnLaMediaGeometrica() {
        assertEquals(10, SoundMath.CUTOFFS.size)
        assertEquals(sqrt(31f * 62f), SoundMath.CUTOFFS[0], 0.01f)
        assertEquals(sqrt(8_000f * 16_000f), SoundMath.CUTOFFS[8], 0.5f)
        assertEquals(20_000f, SoundMath.CUTOFFS[9], 0f)
        for (i in 0 until 9) {
            assertTrue(SoundMath.CUTOFFS[i] > SoundMath.BANDS[i])
            assertTrue(SoundMath.CUTOFFS[i] < SoundMath.BANDS[i + 1])
        }
    }

    @Test
    fun elPreampCompensaLaMayorSubida() {
        assertEquals(0f, SoundMath.preamp(flat), 0f)
        assertEquals(0f, SoundMath.preamp(List(10) { -3f }), 0f)
        assertEquals(-7f, SoundMath.preamp(SoundPreset.BASS.gains), 0f)
    }

    @Test
    fun elPorcentajeSeConvierteADecibelios() {
        assertEquals(0f, SoundMath.percentToDb(100), 0.001f)
        assertEquals(-12.04f, SoundMath.percentToDb(50), 0.01f)
        assertEquals(-60f, SoundMath.percentToDb(0), 0f)
        assertEquals(-60f, SoundMath.percentToDb(1), 0f)
        assertEquals(0f, SoundMath.percentToDb(150), 0.001f)
    }

    @Test
    fun elRespaldoInterpolaEntreBandas() {
        val gains = listOf(2f, 0f, 0f, 0f, 0f, 4f, 8f, 0f, 0f, -6f)
        assertEquals(2f, SoundMath.gainAt(10f, gains), 0f)
        assertEquals(-6f, SoundMath.gainAt(22_000f, gains), 0f)
        assertEquals(4f, SoundMath.gainAt(1_000f, gains), 0.001f)
        // A medio camino en escala logarítmica.
        assertEquals(6f, SoundMath.gainAt(sqrt(1_000f * 2_000f), gains), 0.001f)
    }

    @Test
    fun todosLosPreajustesTienenDiezValoresValidos() {
        SoundPreset.entries.filter { it != SoundPreset.CUSTOM }.forEach { preset ->
            assertEquals(preset.name, 10, preset.gains.size)
            preset.gains.forEach { assertEquals(preset.name, SoundMath.sanitizeGain(it), it, 0f) }
        }
        assertEquals(flat, SoundPreset.FLAT.gains)
    }

    @Test
    fun moverUnaBandaActivaPersonalizadoYSeConserva() {
        val moved = SoundPrefs(preset = SoundPreset.ROCK).withBand(0, 3.3f)
        assertEquals(SoundPreset.CUSTOM, moved.preset)
        assertEquals(3.5f, moved.gains[0], 0f)
        assertEquals(SoundPreset.ROCK.gains[1], moved.gains[1], 0f)
        val back = moved.withPreset(SoundPreset.POP).withPreset(SoundPreset.CUSTOM)
        assertEquals(moved.gains, back.gains)
    }

    @Test
    fun loLeidoSeValida() {
        val prefs = read("NO_EXISTE", "1;2;x", left = -5, right = 400, connectPercent = 101)
        assertEquals(SoundPreset.FLAT, prefs.preset)
        assertNull(prefs.custom)
        assertEquals(0, prefs.left)
        assertEquals(100, prefs.right)
        assertEquals(100, prefs.connectVolumePercent)
        val curve = read("CUSTOM", "99;-99;NaN;0.3;0;0;0;0;0;0").gains
        assertEquals(listOf(12f, -12f, 0f, 0.5f), curve.take(4))
    }

    @Test
    fun soloHayPlanSiAlgoCambia() {
        assertTrue(SoundPlan.from(SoundPrefs()).isNeutral)
        // Con el ecualizador apagado la curva no cuenta.
        assertTrue(SoundPlan.from(SoundPrefs(preset = SoundPreset.ROCK)).isNeutral)
        assertFalse(SoundPlan.from(SoundPrefs(left = 80)).isNeutral)
        val plan = SoundPlan.from(SoundPrefs(eqEnabled = true, preset = SoundPreset.BASS, right = 50))
        assertEquals(-7f, plan.inputGain(0), 0.001f)
        assertEquals(-19.04f, plan.inputGain(1), 0.01f)
    }

    @Test
    fun elVolumenAlConectarEsUnaVezPorConexion() {
        val connect = ConnectVolume()
        assertFalse(connect.shouldApply(false))
        assertTrue(connect.shouldApply(true))
        assertFalse(connect.shouldApply(false))
        assertFalse(connect.shouldApply(true))
        connect.reset()
        assertTrue(connect.shouldApply(true))
    }

    @Test
    fun elVolumenAlConectarRespetaElLimite() {
        val off = HearingLimit()
        assertNull(ConnectVolume.index(SoundPrefs(), off, 15))
        val prefs = SoundPrefs(connectVolumeEnabled = true, connectVolumePercent = 100)
        assertEquals(15, ConnectVolume.index(prefs, off, 15))
        assertEquals(7, ConnectVolume.index(prefs, HearingLimit(enabled = true, percent = 50), 15))
        assertEquals(8, ConnectVolume.index(prefs.copy(connectVolumePercent = 50), off, 15))
    }
}
