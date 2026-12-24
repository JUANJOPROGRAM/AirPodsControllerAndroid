package com.juanjoprogram.airpodscontroller.ui

import com.juanjoprogram.airpodscontroller.protocol.BudBattery
import com.juanjoprogram.airpodscontroller.protocol.ChargeStatus
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectorLogicTest {
    @Test
    fun elIndicadorPriorizaLoTocadoLuegoLoPendienteYLuegoLoConfirmado() {
        val off = ListeningMode.OFF
        val anc = ListeningMode.NOISE_CANCELLATION
        val adaptive = ListeningMode.ADAPTIVE
        assertEquals(adaptive, indicatorTarget(adaptive, anc, off))
        assertEquals(anc, indicatorTarget(null, anc, off))
        // Sin confirmar: pendiente desaparece y vuelve al modo confirmado.
        assertEquals(off, indicatorTarget(null, null, off))
        assertNull(indicatorTarget(null, null, null))
    }

    @Test
    fun laPosicionSigueAlDedoYSeQuedaDentroDeLaBarra() {
        // Barra de 400 px y 4 segmentos: centros en 50, 150, 250 y 350.
        assertEquals(0f, segmentPosition(50f, 400f, 4), 0.001f)
        assertEquals(1.5f, segmentPosition(200f, 400f, 4), 0.001f)
        assertEquals(0f, segmentPosition(-80f, 400f, 4), 0.001f)
        assertEquals(3f, segmentPosition(900f, 400f, 4), 0.001f)
        assertEquals(0f, segmentPosition(10f, 0f, 4), 0.001f)
    }

    @Test
    fun enDerechaAIzquierdaElOrdenSeInvierte() {
        assertEquals(3f, segmentPosition(50f, 400f, 4, rtl = true), 0.001f)
    }

    @Test
    fun seEligeElSegmentoMasCercano() {
        assertEquals(1, nearestSegment(1.49f, 4))
        assertEquals(2, nearestSegment(1.51f, 4))
        assertEquals(0, nearestSegment(-2f, 4))
        assertEquals(3, nearestSegment(8f, 4))
    }

    @Test
    fun lasEtiquetasSoloSeReducenSiNoCaben() {
        assertEquals(1f, labelScale(60f, 80f), 0.001f)
        assertEquals(0.8f, labelScale(100f, 80f), 0.001f)
        assertEquals(0.6f, labelScale(500f, 80f), 0.001f)
    }

    @Test
    fun elReboteTieneResistenciaYConservaElSentido() {
        val small = rubberBand(100f, 1000f)
        val large = rubberBand(1000f, 1000f)
        assertTrue(small > 0f && small < 100f)
        assertTrue(large > small && large < 1000f)
        assertEquals(-small, rubberBand(-100f, 1000f), 0.001f)
        assertEquals(0f, rubberBand(100f, 0f), 0.001f)
    }

    @Test
    fun laBateriaAusenteODesconectadaNoMuestraNivel() {
        assertEquals(54, visibleBatteryLevel(BudBattery(54, ChargeStatus.DISCHARGING)))
        assertNull(visibleBatteryLevel(BudBattery(54, ChargeStatus.DISCONNECTED)))
        assertNull(visibleBatteryLevel(BudBattery(127, ChargeStatus.CHARGING)))
        assertNull(visibleBatteryLevel(null))
    }
}
