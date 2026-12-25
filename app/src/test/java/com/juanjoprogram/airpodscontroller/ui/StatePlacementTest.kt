package com.juanjoprogram.airpodscontroller.ui

import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.protocol.BatteryState
import com.juanjoprogram.airpodscontroller.protocol.BudBattery
import com.juanjoprogram.airpodscontroller.protocol.ChargeStatus
import com.juanjoprogram.airpodscontroller.protocol.EarPosition
import com.juanjoprogram.airpodscontroller.protocol.EarState
import com.juanjoprogram.airpodscontroller.protocol.SidePositions
import com.juanjoprogram.airpodscontroller.scene.PodPlacement
import com.juanjoprogram.airpodscontroller.scene.PodSlot
import org.junit.Assert.assertEquals
import org.junit.Test

class StatePlacementTest {
    private val limited = AirPodsUiState(connection = ConnectionState.Limitado)
    private val charging = BatteryState(left = BudBattery(80, ChargeStatus.CHARGING))

    @Test
    fun limitedWithoutDataKeepsThemInTheOpenCase() {
        assertEquals(PodPlacement(open = true), limited.podPlacement())
    }

    @Test
    fun disconnectedIsAClosedCase() {
        val closed = PodPlacement(PodSlot.IN_CASE, PodSlot.IN_CASE, open = false)
        listOf(
            ConnectionState.Desconectado, ConnectionState.BluetoothApagado, ConnectionState.SinDispositivo,
            ConnectionState.SinPermiso, ConnectionState.Error("", ""),
        ).forEach { assertEquals(closed, limited.copy(connection = it).podPlacement()) }
    }

    @Test
    fun connectingKeepsTheCaseAsItWas() {
        assertEquals(PodPlacement(open = null), AirPodsUiState(connection = ConnectionState.Conectando).podPlacement())
    }

    @Test
    fun otherStatesStayUnknown() {
        assertEquals(PodPlacement(), AirPodsUiState(connection = ConnectionState.Conectado).podPlacement())
    }

    @Test
    fun earPositionsDecideOnceResolved() {
        val state = AirPodsUiState(
            connection = ConnectionState.Conectado,
            battery = charging,
            ear = EarState(EarPosition.IN_CASE, EarPosition.IN_EAR),
        )
        // Sin saber cuál es cuál no se mueve nada.
        assertEquals(PodPlacement(), state.podPlacement())
        assertEquals(
            PodPlacement(PodSlot.IN_CASE, PodSlot.OUT),
            state.copy(earPositions = SidePositions(EarPosition.IN_CASE, EarPosition.IN_EAR)).podPlacement(),
        )
    }

    @Test
    fun blePositionsWin() {
        val state = limited.copy(
            battery = charging,
            sidePositions = SidePositions(EarPosition.IN_EAR, EarPosition.IN_CASE),
        )
        assertEquals(PodPlacement(PodSlot.OUT, PodSlot.IN_CASE), state.podPlacement())
    }

    @Test
    fun unknownBleSideFallsBack() {
        val state = limited.copy(
            battery = charging,
            sidePositions = SidePositions(EarPosition.UNKNOWN, EarPosition.UNKNOWN),
        )
        assertEquals(PodPlacement(PodSlot.IN_CASE, PodSlot.UNKNOWN), state.podPlacement())
    }
}
