package com.juanjoprogram.airpodscontroller.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.airPodsRepository
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.bluetooth.hasBluetoothPermission
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode
import com.juanjoprogram.airpodscontroller.service.AirPodsService
import kotlinx.coroutines.delay

/**
 * Control rápido: se abre al mantener pulsado el azulejo. Está exportada para que el sistema
 * pueda abrirla, así que no usa nada de lo que traiga el Intent.
 */
class ControlActivity : ComponentActivity() {
    /** Cambia cada vez que se pide el panel de nuevo estando ya abierto. */
    private var openRequest by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            AirPodsTheme {
                val context = LocalContext.current
                val state by airPodsRepository.state.collectAsStateWithLifecycle()
                val volume = rememberMediaVolume()

                LaunchedEffect(state.connection) {
                    if (state.connection == ConnectionState.Conectado || state.connection == ConnectionState.Limitado) {
                        AirPodsService.start(context)
                    }
                }

                SheetScreen(openRequest, window, onClosed = ::finish) {
                    ControlContent(
                        state = state,
                        volume = volume,
                        onSelectMode = { airPodsRepository.setMode(it) },
                        onConnect = {
                            airPodsRepository.connect()
                            AirPodsService.start(context)
                        },
                        onOpenApp = { openApp(context) },
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // El proceso puede acabar de crearse, sin sesión iniciada.
        airPodsRepository.refresh()
        if (!hasBluetoothPermission(this)) return
        if (airPodsRepository.state.value.candidates.none { it.isConnected }) return
        airPodsRepository.connect()
        AirPodsService.start(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openRequest++
    }

    private fun openApp(context: Context) {
        context.safeStartActivity(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        finish()
    }
}

/** El panel sin estado propio: nombre, modos, volumen y batería. */
@Composable
internal fun ControlContent(
    state: AirPodsUiState,
    volume: MediaVolume,
    onSelectMode: (ListeningMode) -> Unit,
    onConnect: () -> Unit,
    onOpenApp: () -> Unit,
) {
    val context = LocalContext.current
    val connection = state.connection
    val withControls = connection == ConnectionState.Conectado ||
        connection == ConnectionState.Limitado ||
        connection == ConnectionState.Conectando

    Column(
        modifier = Modifier
            // Sin efecto de estiramiento: el arrastre sobrante baja la hoja.
            .verticalScroll(rememberScrollState(), overscrollEffect = null)
            .padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = state.deviceName ?: stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
            color = AirPodsColors.TextPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = if (connection == ConnectionState.Conectado) {
                modeText(context, state)
            } else {
                connectionText(context, connection)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = AirPodsColors.TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 2.dp),
        )

        if (withControls) {
            ModeGrid(
                state = state,
                onSelectMode = onSelectMode,
                modifier = Modifier.padding(top = 18.dp),
            )
            if (connection == ConnectionState.Limitado) {
                Note(stringResource(R.string.control_limited))
            }
            VolumeSlider(volume, Modifier.padding(top = 12.dp))
            PopupBattery(state.battery, Modifier.padding(top = 16.dp))
        } else {
            when (connection) {
                ConnectionState.SinPermiso -> {
                    Note(stringResource(R.string.permission_explanation))
                    IosButton(
                        stringResource(R.string.action_allow_bluetooth),
                        onOpenApp,
                        Modifier.padding(top = 16.dp),
                    )
                }
                ConnectionState.BluetoothApagado -> Note(stringResource(R.string.bluetooth_off_explanation))
                ConnectionState.SinDispositivo -> Note(stringResource(R.string.no_device_instructions))
                else -> {
                    if (connection == ConnectionState.Desconectado) {
                        Note(stringResource(R.string.disconnected_explanation))
                    }
                    IosButton(stringResource(R.string.action_connect), onConnect, Modifier.padding(top = 16.dp))
                }
            }
        }

        Box(
            modifier = Modifier
                .padding(top = 8.dp)
                .iosClickable(style = PressStyle.Button, role = Role.Button, onClick = onOpenApp)
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.popup_open_app),
                style = MaterialTheme.typography.bodyMedium,
                color = AirPodsColors.Blue,
            )
        }
    }
}

@Composable
private fun Note(text: String, color: androidx.compose.ui.graphics.Color = AirPodsColors.TextSecondary) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 10.dp),
    )
}

private class ControlMode(val mode: ListeningMode, @param:StringRes val labelRes: Int)

private val CONTROL_MODES = listOf(
    ControlMode(ListeningMode.OFF, R.string.mode_off),
    ControlMode(ListeningMode.TRANSPARENCY, R.string.mode_transparency),
    ControlMode(ListeningMode.ADAPTIVE, R.string.mode_adaptive),
    ControlMode(ListeningMode.NOISE_CANCELLATION, R.string.mode_cancellation_long),
)

private const val REQUEST_HOLD_MS = 300L

/** Rejilla 2x2 como en el centro de control. */
@Composable
private fun ModeGrid(
    state: AirPodsUiState,
    onSelectMode: (ListeningMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val enabled = state.connection == ConnectionState.Conectado

    // Igual que en ModeSelector: lo tocado se marca ya, hasta que el repositorio responde.
    var requested by remember { mutableStateOf<ListeningMode?>(null) }
    LaunchedEffect(state.currentMode, state.pendingMode, state.unconfirmedMode) { requested = null }
    LaunchedEffect(requested) {
        if (requested != null) {
            delay(REQUEST_HOLD_MS)
            requested = null
        }
    }
    val target = if (enabled) indicatorTarget(requested, state.pendingMode, state.currentMode) else null

    Column(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .alpha(if (enabled) 1f else 0.4f)
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CONTROL_MODES.chunked(2).forEach { row ->
                Row(
                    modifier = Modifier.height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    row.forEach { option ->
                        ModeTile(
                            option = option,
                            selected = state.currentMode == option.mode,
                            highlighted = target == option.mode,
                            pending = state.pendingMode == option.mode,
                            enabled = enabled,
                            onClick = {
                                if (target != option.mode) {
                                    haptics.performHapticFeedback(
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                            HapticFeedbackType.SegmentTick
                                        } else {
                                            HapticFeedbackType.TextHandleMove
                                        },
                                    )
                                }
                                requested = option.mode
                                onSelectMode(option.mode)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                }
            }
        }
        if (enabled && state.unconfirmedMode != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Polite },
                contentAlignment = Alignment.Center,
            ) {
                Note(stringResource(R.string.mode_unconfirmed_warning), AirPodsColors.Yellow)
            }
        }
    }
}

@Composable
private fun ModeTile(
    option: ControlMode,
    selected: Boolean,
    highlighted: Boolean,
    pending: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val pressScale by rememberPressScale(source, pressedScale = 0.94f)
    val label = stringResource(option.labelRes)
    val description = if (pending) stringResource(R.string.mode_pending, label) else label
    val spec = tween<androidx.compose.ui.graphics.Color>(durationMillis = 220)
    val background by animateColorAsState(
        if (highlighted) AirPodsColors.TextPrimary else AirPodsColors.CardSecondary, spec, "tileBackground",
    )
    val circle by animateColorAsState(
        if (highlighted) AirPodsColors.Blue.copy(alpha = 0.16f) else AirPodsColors.TextPrimary.copy(alpha = 0.12f),
        spec,
        "tileCircle",
    )
    val iconColor by animateColorAsState(
        if (highlighted) AirPodsColors.Blue else AirPodsColors.TextPrimary, spec, "tileIcon",
    )
    val textColor by animateColorAsState(
        if (highlighted) AirPodsColors.Background else AirPodsColors.TextPrimary, spec, "tileText",
    )

    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(RoundedCornerShape(26.dp))
            .background(background)
            .selectable(
                selected = selected,
                interactionSource = source,
                indication = null,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = description
                if (pending) liveRegion = LiveRegionMode.Polite
            }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(circle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(modeIcon(option.mode)),
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = iconColor,
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
        )
    }
}
