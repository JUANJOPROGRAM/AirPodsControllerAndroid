package com.juanjoprogram.airpodscontroller.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.airPodsRepository
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.bluetooth.hasBluetoothPermission
import com.juanjoprogram.airpodscontroller.diagnostics.shareReportIntent
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode
import com.juanjoprogram.airpodscontroller.service.AirPodsService

/** Interfaz provisional: la definitiva se hará aparte. */
class MainActivity : ComponentActivity() {
    private val permissionRequest =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { start() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { Screen() } } }
        if (savedInstanceState != null) return
        val permissions = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(Manifest.permission.BLUETOOTH_CONNECT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (permissions.isEmpty()) start() else permissionRequest.launch(permissions.toTypedArray())
    }

    override fun onResume() {
        super.onResume()
        airPodsRepository.refresh()
    }

    private fun start() {
        airPodsRepository.refresh()
        if (!hasBluetoothPermission(this)) return
        val candidates = airPodsRepository.state.value.candidates
        if (candidates.isEmpty()) return
        airPodsRepository.connect()
        // Sin conexión del sistema, el servicio lo arranca BluetoothReceiver.
        if (candidates.any { it.isConnected }) AirPodsService.start(this)
    }

    @androidx.compose.runtime.Composable
    private fun Screen() {
        val context = LocalContext.current
        val state by airPodsRepository.state.collectAsStateWithLifecycle()
        Column(
            modifier = Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(connectionText(context, state.connection))
            Text(modeText(context, state))
            Button(onClick = { start() }) { Text(stringResource(R.string.action_connect)) }
            ListeningMode.entries.forEach { mode ->
                Button(
                    onClick = { airPodsRepository.setMode(mode) },
                    enabled = state.connection == ConnectionState.Conectado,
                ) { Text(modeText(context, mode)) }
            }
            Button(onClick = { airPodsRepository.runDiagnostics() }, enabled = !state.diagnosticsRunning) {
                Text(stringResource(R.string.action_diagnostics))
            }
            Button(
                onClick = { startActivity(shareReportIntent(context, airPodsRepository.log)) },
                enabled = !state.diagnosticsRunning,
            ) { Text(stringResource(R.string.action_share)) }
        }
    }
}
