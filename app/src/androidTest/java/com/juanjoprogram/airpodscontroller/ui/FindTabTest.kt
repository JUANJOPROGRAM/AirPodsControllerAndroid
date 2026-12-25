package com.juanjoprogram.airpodscontroller.ui

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.juanjoprogram.airpodscontroller.location.LastSeen
import com.juanjoprogram.airpodscontroller.location.LocationAccess
import com.juanjoprogram.airpodscontroller.location.SeenEvent
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Dibuja «Buscar» con una ubicación simulada (la Torre Eiffel).
 * Para verla: -e holdSeconds 30 la mantiene abierta y usable.
 */
@RunWith(AndroidJUnit4::class)
class FindTabTest {
    private val now = System.currentTimeMillis()
    private val connected = FindData(
        deviceName = "AirPods Pro",
        connected = true,
        access = LocationAccess.SIEMPRE,
        saveEnabled = true,
        lastSeen = LastSeen(48.8584, 2.2945, 30f, now, SeenEvent.EN_USO),
        nowMs = now,
        address = "Avenue Gustave Eiffel, París",
        canRing = true,
    )

    @Test
    fun conectadosSeDibuja() = mostrar(connected)

    @Test
    fun desconectadosSeDibuja() = mostrar(
        connected.copy(
            connected = false,
            canRing = false,
            access = LocationAccess.MIENTRAS_SE_USA,
            lastSeen = connected.lastSeen?.copy(timeMs = now - 12 * 60_000, event = SeenEvent.DESCONECTADO),
            me = MapPoint(48.8575, 2.2960),
            distanceM = 150.0,
        ),
    )

    @Test
    fun sinUbicacionSeDibuja() = mostrar(
        connected.copy(
            connected = false,
            canRing = false,
            access = LocationAccess.NINGUNO,
            saveEnabled = false,
            lastSeen = null,
            address = null,
        ),
    )

    private fun mostrar(data: FindData) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val hold = InstrumentationRegistry.getArguments().getString("holdSeconds")?.toLong() ?: 1
        val activity = instrumentation.startActivitySync(
            Intent(instrumentation.targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) as MainActivity
        instrumentation.runOnMainSync {
            activity.setContent {
                AirPodsTheme { FindContent(data, FindActions(), PaddingValues()) }
            }
        }
        Thread.sleep(hold * 1000)
        assertFalse(activity.isFinishing)
        instrumentation.runOnMainSync { activity.finish() }
    }
}
