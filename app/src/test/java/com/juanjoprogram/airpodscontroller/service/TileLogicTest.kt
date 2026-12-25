package com.juanjoprogram.airpodscontroller.service

import android.service.quicksettings.Tile
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TileLogicTest {
    private val others = listOf(
        ConnectionState.SinPermiso,
        ConnectionState.BluetoothApagado,
        ConnectionState.SinDispositivo,
        ConnectionState.Desconectado,
        ConnectionState.Conectando,
        ConnectionState.Error("x", "y"),
    )

    @Test
    fun elToqueDependeDeLaConexion() {
        assertEquals(TileAction.CAMBIAR_MODO, tileAction(ConnectionState.Conectado))
        assertEquals(TileAction.ABRIR_PANEL, tileAction(ConnectionState.Limitado))
        others.forEach { assertEquals(TileAction.CONECTAR, tileAction(it)) }
    }

    @Test
    fun soloConectadoSeVeEncendido() {
        assertEquals(Tile.STATE_ACTIVE, tileState(ConnectionState.Conectado))
        assertEquals(Tile.STATE_INACTIVE, tileState(ConnectionState.Limitado))
        others.forEach { assertEquals(Tile.STATE_INACTIVE, tileState(it)) }
    }

    @Test
    fun laRotacionRecorreTresModos() {
        assertEquals(ListeningMode.TRANSPARENCY, nextTileMode(ListeningMode.NOISE_CANCELLATION))
        assertEquals(ListeningMode.ADAPTIVE, nextTileMode(ListeningMode.TRANSPARENCY))
        assertEquals(ListeningMode.NOISE_CANCELLATION, nextTileMode(ListeningMode.ADAPTIVE))
        assertEquals(ListeningMode.NOISE_CANCELLATION, nextTileMode(ListeningMode.OFF))
        assertEquals(ListeningMode.NOISE_CANCELLATION, nextTileMode(null))
    }

    @Test
    fun seMuestraElModoPendienteAntesQueElActual() {
        val state = AirPodsUiState(
            connection = ConnectionState.Conectado,
            currentMode = ListeningMode.OFF,
        )
        assertEquals(ListeningMode.OFF, tileMode(state))
        assertEquals(ListeningMode.ADAPTIVE, tileMode(state.copy(pendingMode = ListeningMode.ADAPTIVE)))
        assertNull(tileMode(state.copy(connection = ConnectionState.Limitado)))
    }
}
