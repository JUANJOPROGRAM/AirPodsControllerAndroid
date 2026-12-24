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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.airPodsRepository
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsDevice
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.bluetooth.hasBluetoothPermission
import com.juanjoprogram.airpodscontroller.diagnostics.shareReportIntent
import com.juanjoprogram.airpodscontroller.service.AirPodsService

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
    }

    private fun requiredPermissions(): Array<String> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(Manifest.permission.BLUETOOTH_CONNECT)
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
            if (state.connection == ConnectionState.Conectado) {
                AirPodsService.start(context)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AirPodsColors.Background)
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                HeaderSection(state)

                ConnectionActionCard(
                    connection = state.connection,
                    diagnosticsRunning = state.diagnosticsRunning,
                    onRequestPermission = ::requestBluetoothPermissionOrSettings,
                    onOpenBluetoothSettings = {
                        context.safeStartActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                    },
                    onConnect = ::start,
                    onRetry = { airPodsRepository.connect() },
                    onRunDiagnostics = { airPodsRepository.runDiagnostics() },
                )

                AirPodsCard {
                    CardTitle(stringResource(R.string.battery_section_title))
                    BatteryRow(battery = state.battery)
                }

                AirPodsCard {
                    CardTitle(stringResource(R.string.listening_mode_title))
                    ModeSelector(
                        currentMode = state.currentMode,
                        pendingMode = state.pendingMode,
                        unconfirmedMode = state.unconfirmedMode,
                        enabled = state.connection == ConnectionState.Conectado,
                        onSelectMode = { airPodsRepository.setMode(it) },
                    )
                }

                if (state.candidates.size > 1) {
                    CandidatesCard(
                        candidates = state.candidates,
                        onSelect = { airPodsRepository.connect(it) },
                    )
                }

                OverlayCard(
                    granted = canDrawOverlays,
                    onRequestOverlay = {
                        context.safeStartActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.fromParts("package", context.packageName, null),
                            ),
                        )
                    },
                )

                DiagnosticsCard(
                    running = state.diagnosticsRunning,
                    logLines = logLines,
                    onRunDiagnostics = { airPodsRepository.runDiagnostics() },
                    onShareReport = {
                        context.safeStartActivity(shareReportIntent(context, airPodsRepository.log))
                    },
                )
            }
        }
    }

    private companion object {
        const val KEY_CANNOT_SHOW_DIALOG = "cannot_show_bluetooth_dialog"
    }
}

@Composable
private fun HeaderSection(state: AirPodsUiState) {
    val context = LocalContext.current
    val dotColor = when (state.connection) {
        ConnectionState.Conectado -> AirPodsColors.Green
        ConnectionState.Conectando -> AirPodsColors.Yellow
        is ConnectionState.Error -> AirPodsColors.Red
        ConnectionState.SinPermiso,
        ConnectionState.BluetoothApagado,
        ConnectionState.SinDispositivo,
        ConnectionState.Desconectado,
        -> AirPodsColors.StatusGray
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AirPodsIllustration(iconSize = 40.dp)
        Spacer(Modifier.height(14.dp))
        Text(
            text = state.deviceName ?: stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = AirPodsColors.TextPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusDot(color = dotColor)
            Text(
                text = connectionText(context, state.connection),
                style = MaterialTheme.typography.bodyMedium,
                color = AirPodsColors.TextSecondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ConnectionActionCard(
    connection: ConnectionState,
    diagnosticsRunning: Boolean,
    onRequestPermission: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onConnect: () -> Unit,
    onRetry: () -> Unit,
    onRunDiagnostics: () -> Unit,
) {
    when (connection) {
        ConnectionState.SinPermiso -> AirPodsCard {
            Text(
                text = stringResource(R.string.permission_explanation),
                style = MaterialTheme.typography.bodyMedium,
                color = AirPodsColors.TextSecondary,
            )
            PrimaryActionButton(
                text = stringResource(R.string.action_allow_bluetooth),
                onClick = onRequestPermission,
            )
        }

        ConnectionState.BluetoothApagado -> AirPodsCard {
            Text(
                text = stringResource(R.string.bluetooth_off_explanation),
                style = MaterialTheme.typography.bodyMedium,
                color = AirPodsColors.TextSecondary,
            )
            PrimaryActionButton(
                text = stringResource(R.string.action_open_bluetooth_settings),
                onClick = onOpenBluetoothSettings,
            )
        }

        ConnectionState.SinDispositivo -> AirPodsCard {
            Text(
                text = stringResource(R.string.no_device_instructions),
                style = MaterialTheme.typography.bodyMedium,
                color = AirPodsColors.TextSecondary,
            )
            PrimaryActionButton(
                text = stringResource(R.string.action_open_bluetooth_settings),
                onClick = onOpenBluetoothSettings,
            )
        }

        ConnectionState.Desconectado -> AirPodsCard {
            Text(
                text = stringResource(R.string.disconnected_explanation),
                style = MaterialTheme.typography.bodyMedium,
                color = AirPodsColors.TextSecondary,
            )
            PrimaryActionButton(
                text = stringResource(R.string.action_connect),
                onClick = onConnect,
            )
        }

        is ConnectionState.Error -> {
            var showDetail by rememberSaveable(connection.detalle) { mutableStateOf(false) }
            AirPodsCard {
                Text(
                    text = connection.mensaje,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AirPodsColors.Red,
                )
                PrimaryActionButton(
                    text = stringResource(R.string.action_retry),
                    onClick = onRetry,
                )
                SecondaryActionButton(
                    text = stringResource(R.string.action_diagnostics),
                    enabled = !diagnosticsRunning,
                    onClick = onRunDiagnostics,
                )
                ExpandableMonospacePanel(
                    title = stringResource(R.string.error_technical_detail),
                    text = connection.detalle,
                    expanded = showDetail,
                    onToggle = { showDetail = !showDetail },
                )
            }
        }

        ConnectionState.Conectando,
        ConnectionState.Conectado,
        -> Unit
    }
}

@Composable
private fun CandidatesCard(
    candidates: List<AirPodsDevice>,
    onSelect: (AirPodsDevice) -> Unit,
) {
    AirPodsCard {
        CardTitle(stringResource(R.string.candidates_title))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(AirPodsColors.CardSecondary),
        ) {
            candidates.forEachIndexed { index, device ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable { onSelect(device) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = device.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = AirPodsColors.TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(
                            if (device.isConnected) R.string.candidate_connected else R.string.candidate_disconnected,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (device.isConnected) AirPodsColors.Green else AirPodsColors.TextSecondary,
                    )
                }
                if (index < candidates.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = AirPodsColors.Separator,
                    )
                }
            }
        }
    }
}

@Composable
private fun OverlayCard(
    granted: Boolean,
    onRequestOverlay: () -> Unit,
) {
    AirPodsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardTitle(stringResource(R.string.overlay_title))
            if (granted) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusDot(color = AirPodsColors.Green)
                    Text(
                        text = stringResource(R.string.overlay_enabled),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = AirPodsColors.Green,
                    )
                }
            }
        }
        if (!granted) {
            Text(
                text = stringResource(R.string.overlay_explanation),
                style = MaterialTheme.typography.bodyMedium,
                color = AirPodsColors.TextSecondary,
            )
            SecondaryActionButton(
                text = stringResource(R.string.overlay_action),
                onClick = onRequestOverlay,
            )
        }
    }
}

@Composable
private fun DiagnosticsCard(
    running: Boolean,
    logLines: List<String>,
    onRunDiagnostics: () -> Unit,
    onShareReport: () -> Unit,
) {
    var showLog by rememberSaveable { mutableStateOf(false) }

    AirPodsCard {
        CardTitle(stringResource(R.string.diagnostics_title))
        Text(
            text = stringResource(R.string.diagnostics_explanation),
            style = MaterialTheme.typography.bodyMedium,
            color = AirPodsColors.TextSecondary,
        )
        Button(
            onClick = onRunDiagnostics,
            enabled = !running,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = AirPodsColors.Blue,
                contentColor = AirPodsColors.TextPrimary,
                disabledContainerColor = AirPodsColors.CardSecondary,
                disabledContentColor = AirPodsColors.TextSecondary,
            ),
        ) {
            if (running) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = AirPodsColors.TextSecondary,
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.diagnostics_running))
            } else {
                Text(
                    text = stringResource(R.string.action_diagnostics),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        SecondaryActionButton(
            text = stringResource(R.string.action_share),
            enabled = !running,
            onClick = onShareReport,
        )
        ExpandableMonospacePanel(
            title = stringResource(R.string.diagnostics_log_toggle),
            text = if (logLines.isEmpty()) {
                stringResource(R.string.diagnostics_log_empty)
            } else {
                logLines.joinToString("\n")
            },
            expanded = showLog,
            onToggle = { showLog = !showLog },
            scrollable = true,
        )
    }
}

@Composable
private fun ExpandableMonospacePanel(
    title: String,
    text: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    scrollable: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = AirPodsColors.TextSecondary,
        )
        ChevronIcon(expanded = expanded)
    }
    AnimatedVisibility(visible = expanded) {
        val boxModifier = Modifier
            .fillMaxWidth()
            .then(if (scrollable) Modifier.heightIn(max = 300.dp) else Modifier)
            .clip(RoundedCornerShape(14.dp))
            .background(AirPodsColors.CardSecondary)
            .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .padding(12.dp)
        Box(modifier = boxModifier) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = AirPodsColors.TextSecondary,
            )
        }
    }
}

@Composable
private fun CardTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = AirPodsColors.TextPrimary,
    )
}

@Composable
private fun PrimaryActionButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = AirPodsColors.Blue,
            contentColor = AirPodsColors.TextPrimary,
            disabledContainerColor = AirPodsColors.CardSecondary,
            disabledContentColor = AirPodsColors.TextSecondary,
        ),
    ) {
        Text(text = text, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SecondaryActionButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = AirPodsColors.CardSecondary,
            contentColor = AirPodsColors.Blue,
            disabledContainerColor = AirPodsColors.CardSecondary,
            disabledContentColor = AirPodsColors.TextSecondary,
        ),
    ) {
        Text(text = text, fontWeight = FontWeight.Medium)
    }
}
