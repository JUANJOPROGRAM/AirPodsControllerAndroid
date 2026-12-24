package com.juanjoprogram.airpodscontroller.bluetooth

import com.juanjoprogram.airpodscontroller.protocol.BatteryState
import com.juanjoprogram.airpodscontroller.protocol.BudBattery
import com.juanjoprogram.airpodscontroller.protocol.ChargeStatus
import com.juanjoprogram.airpodscontroller.protocol.EarPosition.IN_CASE
import com.juanjoprogram.airpodscontroller.protocol.EarPosition.IN_EAR
import com.juanjoprogram.airpodscontroller.protocol.EarPosition.OUT_OF_EAR
import com.juanjoprogram.airpodscontroller.protocol.EarPosition.UNKNOWN
import com.juanjoprogram.airpodscontroller.protocol.EarState
import com.juanjoprogram.airpodscontroller.protocol.Side
import com.juanjoprogram.airpodscontroller.protocol.SidePositions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SideResolverTest {
    private val resolver = SideResolver()
    private val charging = BudBattery(90, ChargeStatus.CHARGING)
    private val free = BudBattery(90, ChargeStatus.DISCHARGING)
    private val bothIn = EarState(IN_CASE, IN_CASE)

    /** El principal pasa a ser el que sale, y la batería lo cuenta un poco después. */
    @Test
    fun elPrincipalAnteriorNoInvierteLosLados() {
        resolver.onEar(bothIn, 0)
        resolver.onBattery(BatteryState(charging, charging, primary = Side.LEFT), 0)
        assertEquals(SidePositions(IN_CASE, IN_CASE), resolver.resolve(0))

        // Sale el derecho: con el principal anterior se habría dibujado el izquierdo.
        resolver.onEar(EarState(IN_EAR, IN_CASE), 10_000)
        assertNull(resolver.resolve(10_000))
        resolver.onBattery(BatteryState(charging, free, primary = Side.RIGHT), 10_700)
        assertEquals(SidePositions(IN_CASE, IN_EAR), resolver.resolve(10_700))
    }

    @Test
    fun laCargaMandaSobreElPrincipal() {
        resolver.onEar(EarState(OUT_OF_EAR, IN_CASE), 0)
        resolver.onBattery(BatteryState(free, charging, primary = Side.RIGHT), 500)
        assertEquals(SidePositions(OUT_OF_EAR, IN_CASE), resolver.resolve(500))
    }

    @Test
    fun laBateriaPuedeLlegarJustoAntes() {
        resolver.onBattery(BatteryState(free, charging), 9_800)
        resolver.onEar(EarState(IN_CASE, OUT_OF_EAR), 10_000)
        assertEquals(SidePositions(OUT_OF_EAR, IN_CASE), resolver.resolve(10_000))
    }

    @Test
    fun unaCargaAntiguaNoDecideDeInmediato() {
        resolver.onBattery(BatteryState(free, charging), 0)
        resolver.onEar(EarState(IN_CASE, OUT_OF_EAR), 10_000)
        assertNull(resolver.resolve(10_000))
    }

    @Test
    fun sinPistasSeUsaElPrincipalTrasEsperar() {
        resolver.onBattery(BatteryState(charging, charging, primary = Side.RIGHT), 0)
        resolver.onEar(EarState(OUT_OF_EAR, IN_CASE), 10_000)
        assertNull(resolver.resolve(10_000 + SideResolver.WAIT_MS - 1))
        assertEquals(SidePositions(IN_CASE, OUT_OF_EAR), resolver.resolve(10_000 + SideResolver.WAIT_MS))
    }

    @Test
    fun unAvisoRepetidoNoReiniciaLaEspera() {
        resolver.onBattery(BatteryState(primary = Side.LEFT), 0)
        resolver.onEar(EarState(OUT_OF_EAR, IN_CASE), 0)
        resolver.onEar(EarState(OUT_OF_EAR, IN_CASE), 3_900)
        assertEquals(SidePositions(OUT_OF_EAR, IN_CASE), resolver.resolve(4_000))
    }

    @Test
    fun losDosFueraNoEsperan() {
        resolver.onEar(EarState(IN_EAR, OUT_OF_EAR), 0)
        assertEquals(SidePositions(IN_EAR, OUT_OF_EAR), resolver.resolve(0))
    }

    @Test
    fun sinDatosSuficientesNoSeInventa() {
        assertNull(resolver.resolve(0))
        resolver.onEar(EarState(UNKNOWN, IN_EAR), 0)
        assertNull(resolver.resolve(60_000))
        resolver.onEar(bothIn, 0)
        resolver.reset()
        assertNull(resolver.resolve(0))
    }
}
