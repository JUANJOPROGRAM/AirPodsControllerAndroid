package com.juanjoprogram.airpodscontroller.bluetooth

import android.Manifest
import android.bluetooth.BluetoothManager
import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.juanjoprogram.airpodscontroller.diagnostics.DiagnosticLog
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Comprueba que este Android deja crear el socket oculto. No conecta con ningún dispositivo. */
@RunWith(AndroidJUnit4::class)
class L2capSocketFactoryTest {
    @get:Rule
    val permission: GrantPermissionRule = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        GrantPermissionRule.grant(Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        GrantPermissionRule.grant()
    }

    @Test
    fun algunaEstrategiaCreaElSocket() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        assumeNotNull(adapter)
        // Dirección ficticia
        val device = adapter!!.getRemoteDevice("00:11:22:33:44:55")
        val results = L2capSocketFactory(DiagnosticLog()).strategies(adapter, device).associate { strategy ->
            strategy.name to runCatching { strategy.create().close() }
        }
        results.forEach { (name, result) ->
            Log.i("L2capTest", "$name -> ${result.exceptionOrNull() ?: "creado"}")
        }
        assertTrue("Ninguna estrategia pudo crear el socket", results.values.any { it.isSuccess })
    }
}
