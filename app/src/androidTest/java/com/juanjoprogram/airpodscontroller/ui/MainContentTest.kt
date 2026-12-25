package com.juanjoprogram.airpodscontroller.ui

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.protocol.BatteryState
import com.juanjoprogram.airpodscontroller.protocol.BudBattery
import com.juanjoprogram.airpodscontroller.protocol.ChargeStatus
import com.juanjoprogram.airpodscontroller.protocol.EarPosition
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode
import com.juanjoprogram.airpodscontroller.protocol.SidePositions
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Dibuja la pantalla con datos simulados de unos audífonos conectados.
 * Para verla: -e holdSeconds 30 la mantiene abierta y usable.
 */
@RunWith(AndroidJUnit4::class)
class MainContentTest {
    private var state by mutableStateOf(
        AirPodsUiState(
            connection = ConnectionState.Conectado,
            deviceName = "AirPods Pro",
            currentMode = ListeningMode.OFF,
            battery = BatteryState(
                left = BudBattery(100, ChargeStatus.CHARGING),
                right = BudBattery(82, ChargeStatus.DISCHARGING),
                caseBattery = BudBattery(18, ChargeStatus.DISCHARGING),
            ),
        ),
    )

    @Test
    fun laPantallaConectadaSeDibuja() = mostrar()

    @Test
    fun elModoLimitadoSeDibuja() {
        state = state.copy(
            connection = ConnectionState.Limitado,
            currentMode = null,
            sidePositions = SidePositions(EarPosition.IN_CASE, EarPosition.OUT_OF_EAR),
        )
        mostrar()
    }

    @Test
    fun lasDemasPestanasSeDibujan() {
        MainTab.entries.filter { it != MainTab.HOME }.forEach(::mostrar)
    }

    private fun mostrar(tab: MainTab = MainTab.HOME) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val hold = InstrumentationRegistry.getArguments().getString("holdSeconds")?.toLong() ?: 1
        val activity = instrumentation.startActivitySync(
            Intent(instrumentation.targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) as MainActivity
        instrumentation.runOnMainSync {
            activity.setContent {
                AirPodsTheme {
                    MainContent(
                        state = state,
                        logLines = listOf("Línea de ejemplo"),
                        canDrawOverlays = true,
                        onRequestPermission = {},
                        onOpenBluetoothSettings = {},
                        onConnect = {},
                        onRetry = {},
                        onRunDiagnostics = {},
                        onSelectMode = { state = state.copy(currentMode = it) },
                        onSelectDevice = {},
                        onRequestOverlay = {},
                        onShareReport = {},
                        initialTab = tab,
                    )
                }
            }
        }
        Thread.sleep(hold * 1000)
        assertFalse(activity.isFinishing)
        instrumentation.runOnMainSync { activity.finish() }
    }
}
