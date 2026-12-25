package com.juanjoprogram.airpodscontroller.ui

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode
import com.juanjoprogram.airpodscontroller.scene.PodPlacement
import com.juanjoprogram.airpodscontroller.update.updateManager
import kotlinx.coroutines.delay

/** Inicio: los audífonos en 3D, su estado, los modos y la batería. */
@Composable
internal fun HomeTab(
    state: AirPodsUiState,
    contentPadding: PaddingValues,
    onRequestPermission: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onConnect: () -> Unit,
    onRetry: () -> Unit,
    onRunDiagnostics: () -> Unit,
    onSelectMode: (ListeningMode) -> Unit,
) {
    val name = state.deviceName ?: stringResource(R.string.app_name)
    val updateState by LocalContext.current.updateManager.state.collectAsStateWithLifecycle()

    // La entrada escalonada solo ocurre la primera vez.
    var appeared by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(700)
        appeared = true
    }

    TabPage(
        title = name,
        contentPadding = contentPadding,
        header = { onTitleBottom ->
            Staggered(0, appeared) { Header(name, state.connection, state.podPlacement(), onTitleBottom) }
        },
    ) {
        ConnectionSection(
            connection = state.connection,
            diagnosticsRunning = state.diagnosticsRunning,
            onRequestPermission = onRequestPermission,
            onOpenBluetoothSettings = onOpenBluetoothSettings,
            onConnect = onConnect,
            onRetry = onRetry,
            onRunDiagnostics = onRunDiagnostics,
        )

        if (updateState.needsAttention()) UpdateCard(Modifier.padding(top = SECTION_SPACING))

        Staggered(1, appeared) {
            Column(Modifier.padding(top = SECTION_SPACING)) {
                SectionTitle(stringResource(R.string.listening_mode_title))
                ModeSelector(
                    currentMode = state.currentMode,
                    pendingMode = state.pendingMode,
                    unconfirmedMode = state.unconfirmedMode,
                    enabled = state.connection == ConnectionState.Conectado,
                    onSelectMode = onSelectMode,
                )
            }
        }

        Staggered(2, appeared) {
            Column(Modifier.padding(top = SECTION_SPACING)) {
                SectionTitle(stringResource(R.string.battery_section_title))
                IosGroup {
                    BatteryRow(
                        battery = state.battery,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(
    name: String,
    connection: ConnectionState,
    placement: PodPlacement,
    onTitleBottom: (Float) -> Unit,
) {
    val context = LocalContext.current
    val dotColor by animateColorAsState(
        targetValue = when (connection) {
            ConnectionState.Conectado -> AirPodsColors.Green
            ConnectionState.Conectando -> AirPodsColors.Yellow
            ConnectionState.Limitado -> AirPodsColors.Amber
            is ConnectionState.Error -> AirPodsColors.Red
            ConnectionState.SinPermiso,
            ConnectionState.BluetoothApagado,
            ConnectionState.SinDispositivo,
            ConnectionState.Desconectado,
            -> AirPodsColors.StatusGray
        },
        label = "statusColor",
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HeaderVisual(placement)
        Text(
            text = name,
            style = MaterialTheme.typography.headlineLarge,
            color = AirPodsColors.TextPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .onGloballyPositioned { onTitleBottom(it.positionInRoot().y + it.size.height) }
                .semantics { heading() },
        )
        Row(
            modifier = Modifier.padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusDot(color = dotColor, pulsing = connection == ConnectionState.Conectando)
            AnimatedContent(
                targetState = connectionText(context, connection),
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
                label = "statusText",
            ) { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AirPodsColors.TextSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private fun ConnectionState.needsCard() =
    this != ConnectionState.Conectando && this != ConnectionState.Conectado

/** Tarjeta de estado; solo existe cuando hay algo que hacer. */
@Composable
private fun ConnectionSection(
    connection: ConnectionState,
    diagnosticsRunning: Boolean,
    onRequestPermission: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onConnect: () -> Unit,
    onRetry: () -> Unit,
    onRunDiagnostics: () -> Unit,
) {
    // Se recuerda el último contenido para que no desaparezca a mitad de la salida.
    var shown by remember { mutableStateOf(connection) }
    if (connection.needsCard()) shown = connection

    AnimatedVisibility(
        visible = connection.needsCard(),
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        AnimatedContent(
            targetState = shown,
            contentKey = { it::class },
            transitionSpec = {
                (fadeIn(tween(220, delayMillis = 90)) togetherWith fadeOut(tween(90)))
                    .using(SizeTransform(clip = false))
            },
            modifier = Modifier.padding(top = SECTION_SPACING),
            label = "connectionCard",
        ) { current ->
            AirPodsCard {
                when (current) {
                    ConnectionState.SinPermiso -> {
                        Explanation(stringResource(R.string.permission_explanation))
                        IosButton(stringResource(R.string.action_allow_bluetooth), onRequestPermission)
                    }

                    ConnectionState.BluetoothApagado -> {
                        Explanation(stringResource(R.string.bluetooth_off_explanation))
                        IosButton(stringResource(R.string.action_open_bluetooth_settings), onOpenBluetoothSettings)
                    }

                    ConnectionState.SinDispositivo -> {
                        Explanation(stringResource(R.string.no_device_instructions))
                        IosButton(stringResource(R.string.action_open_bluetooth_settings), onOpenBluetoothSettings)
                    }

                    ConnectionState.Desconectado -> {
                        Explanation(stringResource(R.string.disconnected_explanation))
                        IosButton(stringResource(R.string.action_connect), onConnect)
                    }

                    is ConnectionState.Error -> {
                        var showDetail by rememberSaveable(current.detalle) { mutableStateOf(false) }
                        Explanation(current.mensaje, AirPodsColors.Red)
                        IosButton(stringResource(R.string.action_retry), onRetry)
                        IosButton(
                            text = stringResource(R.string.action_diagnostics),
                            onClick = onRunDiagnostics,
                            filled = false,
                            enabled = !diagnosticsRunning,
                        )
                        Column(Modifier.clip(RoundedCornerShape(14.dp))) {
                            ExpandablePanel(
                                title = stringResource(R.string.error_technical_detail),
                                text = current.detalle,
                                expanded = showDetail,
                                onToggle = { showDetail = !showDetail },
                            )
                        }
                    }

                    ConnectionState.Limitado -> LimitedContent(onRetry)

                    ConnectionState.Conectando,
                    ConnectionState.Conectado,
                    -> Unit
                }
            }
        }
    }
}

/** El auricular suena, pero este Android no deja abrir el canal de control. */
@Composable
private fun LimitedContent(onRetry: () -> Unit) {
    val tablet = LocalConfiguration.current.smallestScreenWidthDp >= 600
    val samsung = Build.MANUFACTURER.equals("samsung", ignoreCase = true)
    Text(
        text = stringResource(if (tablet) R.string.limited_title_tablet else R.string.limited_title_device),
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.SemiBold,
        color = AirPodsColors.TextPrimary,
        modifier = Modifier.semantics { heading() },
    )
    Explanation(stringResource(if (samsung) R.string.limited_text_samsung else R.string.limited_text))
    IosButton(stringResource(R.string.action_retry), onRetry)
}

@Composable
private fun Explanation(
    text: String,
    color: androidx.compose.ui.graphics.Color = AirPodsColors.TextSecondary,
) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = color)
}
