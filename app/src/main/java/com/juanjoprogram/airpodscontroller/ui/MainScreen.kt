package com.juanjoprogram.airpodscontroller.ui

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsDevice
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juanjoprogram.airpodscontroller.scene.PodPlacement
import com.juanjoprogram.airpodscontroller.update.updateManager
import kotlinx.coroutines.delay

private val SECTION_SPACING = 22.dp

@Composable
internal fun MainContent(
    state: AirPodsUiState,
    logLines: List<String>,
    canDrawOverlays: Boolean,
    onRequestPermission: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onConnect: () -> Unit,
    onRetry: () -> Unit,
    onRunDiagnostics: () -> Unit,
    onSelectMode: (ListeningMode) -> Unit,
    onSelectDevice: (AirPodsDevice) -> Unit,
    onRequestOverlay: () -> Unit,
    onShareReport: () -> Unit,
) {
    val name = state.deviceName ?: stringResource(R.string.app_name)
    val updateState by LocalContext.current.updateManager.state.collectAsStateWithLifecycle()
    val updateFirst = updateState.needsAttention()
    var titleBottom by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    var barBottom by remember { mutableFloatStateOf(0f) }
    val collapsed = titleBottom <= barBottom

    // La entrada escalonada solo ocurre la primera vez.
    var appeared by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(700)
        appeared = true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AirPodsColors.Background),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(
                    state = rememberScrollState(),
                    overscrollEffect = rememberRubberBandOverscroll(),
                )
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Staggered(0, appeared) {
                    Header(
                        name = name,
                        connection = state.connection,
                        placement = state.podPlacement(),
                        onTitleBottom = { titleBottom = it },
                    )
                }

                ConnectionSection(
                    connection = state.connection,
                    diagnosticsRunning = state.diagnosticsRunning,
                    onRequestPermission = onRequestPermission,
                    onOpenBluetoothSettings = onOpenBluetoothSettings,
                    onConnect = onConnect,
                    onRetry = onRetry,
                    onRunDiagnostics = onRunDiagnostics,
                )

                if (updateFirst) UpdateCard(Modifier.padding(top = SECTION_SPACING))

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

                Staggered(3, appeared) {
                    HearingSection(Modifier.padding(top = SECTION_SPACING))
                }

                AnimatedVisibility(
                    visible = state.candidates.size > 1,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Column(Modifier.padding(top = SECTION_SPACING)) {
                        SectionTitle(stringResource(R.string.candidates_title))
                        CandidatesGroup(state.candidates, onSelectDevice)
                    }
                }

                Staggered(4, appeared) {
                    ControlSection(Modifier.padding(top = SECTION_SPACING))
                }

                Staggered(5, appeared) {
                    Column(
                        Modifier
                            .padding(top = SECTION_SPACING)
                            .animateContentSize(),
                    ) {
                        IosGroup {
                            IosSwitchRow(
                                title = stringResource(R.string.overlay_title),
                                checked = canDrawOverlays,
                                onClick = onRequestOverlay,
                                stateText = stringResource(
                                    if (canDrawOverlays) R.string.overlay_enabled else R.string.overlay_disabled,
                                ),
                            )
                        }
                        if (!canDrawOverlays) SectionFooter(stringResource(R.string.overlay_explanation))
                    }
                }

                if (!updateFirst) UpdateCard(Modifier.padding(top = SECTION_SPACING))

                Staggered(6, appeared) {
                    DiagnosticsSection(
                        running = state.diagnosticsRunning,
                        logLines = logLines,
                        onRunDiagnostics = onRunDiagnostics,
                        onShareReport = onShareReport,
                    )
                }
            }
        }

        CollapsedBar(
            title = name,
            visible = collapsed,
            onBottom = { barBottom = it },
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}

/** Barra superior translúcida que aparece cuando el título grande se oculta. */
@Composable
private fun CollapsedBar(
    title: String,
    visible: Boolean,
    onBottom: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sides = WindowInsetsSides.Top + WindowInsetsSides.Horizontal
    // Referencia de posición siempre presente, aunque la barra esté oculta.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(sides))
            .height(48.dp)
            .onGloballyPositioned { onBottom(it.positionInRoot().y + it.size.height) },
    )
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(200)),
        exit = fadeOut(tween(200)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(AirPodsColors.Background.copy(alpha = 0.88f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(sides))
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = AirPodsColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // TalkBack ya lee el título grande.
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
            RowSeparator()
        }
    }
}

@Composable
private fun Staggered(index: Int, alreadyShown: Boolean, content: @Composable () -> Unit) {
    val reduceMotion = rememberReduceMotion()
    val progress = remember { Animatable(if (alreadyShown || reduceMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) {
            delay(index * 60L)
            progress.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 220f))
        }
    }
    Box(
        modifier = Modifier.graphicsLayer {
            alpha = progress.value.coerceIn(0f, 1f)
            translationY = (1f - progress.value) * 24.dp.toPx()
        },
    ) {
        content()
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

@Composable
private fun CandidatesGroup(
    candidates: List<AirPodsDevice>,
    onSelect: (AirPodsDevice) -> Unit,
) {
    IosGroup {
        candidates.forEachIndexed { index, device ->
            IosRow(
                title = device.name,
                value = stringResource(
                    if (device.isConnected) R.string.candidate_connected else R.string.candidate_disconnected,
                ),
                valueColor = if (device.isConnected) AirPodsColors.Green else AirPodsColors.TextSecondary,
                onClick = { onSelect(device) },
            ) {
                ChevronIcon(expanded = false)
            }
            if (index < candidates.lastIndex) RowSeparator()
        }
    }
}

@Composable
private fun DiagnosticsSection(
    running: Boolean,
    logLines: List<String>,
    onRunDiagnostics: () -> Unit,
    onShareReport: () -> Unit,
) {
    var showLog by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.padding(top = SECTION_SPACING)) {
        SectionTitle(stringResource(R.string.diagnostics_title))
        IosGroup {
            IosRow(
                title = stringResource(
                    if (running) R.string.diagnostics_running else R.string.action_diagnostics,
                ),
                titleColor = AirPodsColors.Blue,
                enabled = !running,
                onClick = onRunDiagnostics,
            ) {
                if (running) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = AirPodsColors.TextSecondary,
                    )
                }
            }
            RowSeparator()
            IosRow(
                title = stringResource(R.string.action_share),
                titleColor = AirPodsColors.Blue,
                enabled = !running,
                onClick = onShareReport,
            )
            RowSeparator()
            ExpandablePanel(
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
        SectionFooter(stringResource(R.string.diagnostics_explanation))
    }
}

/** Fila desplegable con texto monoespaciado. */
@Composable
private fun ExpandablePanel(
    title: String,
    text: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    scrollable: Boolean = false,
) {
    val stateText = stringResource(if (expanded) R.string.panel_expanded else R.string.panel_collapsed)
    IosRow(
        title = title,
        onClick = onToggle,
        modifier = Modifier.semantics { stateDescription = stateText },
    ) {
        ChevronIcon(expanded = expanded)
    }
    AnimatedVisibility(
        visible = expanded,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
                .then(if (scrollable) Modifier.heightIn(max = 300.dp) else Modifier)
                .clip(RoundedCornerShape(16.dp))
                .background(AirPodsColors.CardSecondary)
                .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(12.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = AirPodsColors.TextSecondary,
            )
        }
    }
}
