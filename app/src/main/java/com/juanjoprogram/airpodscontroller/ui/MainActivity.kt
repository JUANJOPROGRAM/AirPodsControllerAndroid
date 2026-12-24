package com.juanjoprogram.airpodscontroller.ui

import android.Manifest
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juanjoprogram.airpodscontroller.airPodsRepository
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.bluetooth.hasBluetoothPermission
import com.juanjoprogram.airpodscontroller.diagnostics.shareReportIntent
import com.juanjoprogram.airpodscontroller.service.AirPodsService
import com.juanjoprogram.airpodscontroller.update.updateManager

class MainActivity : ComponentActivity() {
    private var canDrawOverlays by mutableStateOf(false)
    private var cannotShowBluetoothDialog = false

    private val permissionRequest =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !hasBluetoothPermission(this)) {
                cannotShowBluetoothDialog =
                    !shouldShowRequestPermissionRationale(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                cannotShowBluetoothDialog = false
            }
            start()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        canDrawOverlays = Settings.canDrawOverlays(this)
        cannotShowBluetoothDialog = savedInstanceState?.getBoolean(KEY_CANNOT_SHOW_DIALOG, false) == true

        setContent {
            AirPodsTheme {
                Screen()
            }
        }

        updateManager.checkAutomatically()
        if (savedInstanceState != null) return
        val permissions = requiredPermissions()
        if (permissions.isEmpty()) start() else permissionRequest.launch(permissions)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_CANNOT_SHOW_DIALOG, cannotShowBluetoothDialog)
    }

    override fun onResume() {
        super.onResume()
        canDrawOverlays = Settings.canDrawOverlays(this)
        if (hasBluetoothPermission(this)) cannotShowBluetoothDialog = false
        airPodsRepository.refresh()
        updateManager.onResume()
    }

    private fun requiredPermissions(): Array<String> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_CONNECT)
            // Mismo grupo «Dispositivos cercanos»; sin él solo se pierde la lectura BLE.
            add(Manifest.permission.BLUETOOTH_SCAN)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    private fun start() {
        airPodsRepository.refresh()
        if (!hasBluetoothPermission(this)) return
        val candidates = airPodsRepository.state.value.candidates
        if (candidates.isEmpty()) return
        airPodsRepository.connect()
        // Sin conexión del sistema, el servicio lo arranca BluetoothReceiver.
        if (candidates.any { it.isConnected }) AirPodsService.start(this)
    }

    private fun requestBluetoothPermissionOrSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val canShowRationale = shouldShowRequestPermissionRationale(Manifest.permission.BLUETOOTH_CONNECT)
            if (cannotShowBluetoothDialog && !canShowRationale) {
                safeStartActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", packageName, null),
                    ),
                )
                return
            }
            val permissions = requiredPermissions()
            if (permissions.isNotEmpty()) permissionRequest.launch(permissions) else start()
        } else {
            start()
        }
    }

    @Composable
    private fun Screen() {
        val context = LocalContext.current
        val state by airPodsRepository.state.collectAsStateWithLifecycle()
        val logLines by airPodsRepository.log.lines.collectAsStateWithLifecycle()

        LaunchedEffect(state.connection) {
            if (state.connection == ConnectionState.Conectado || state.connection == ConnectionState.Limitado) {
                AirPodsService.start(context)
            }
        }

        MainContent(
            state = state,
            logLines = logLines,
            canDrawOverlays = canDrawOverlays,
            onRequestPermission = ::requestBluetoothPermissionOrSettings,
            onOpenBluetoothSettings = {
                context.safeStartActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            },
            onConnect = ::start,
            onRetry = { airPodsRepository.connect() },
            onRunDiagnostics = { airPodsRepository.runDiagnostics() },
            onSelectMode = { airPodsRepository.setMode(it) },
            onSelectDevice = { airPodsRepository.connect(it) },
            onRequestOverlay = {
                context.safeStartActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.fromParts("package", context.packageName, null),
                    ),
                )
            },
            onShareReport = {
                context.safeStartActivity(shareReportIntent(context, airPodsRepository.log))
            },
        )
    }

    private companion object {
        const val KEY_CANNOT_SHOW_DIALOG = "cannot_show_bluetooth_dialog"
    }
}
