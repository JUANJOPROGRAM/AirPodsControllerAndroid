package com.juanjoprogram.airpodscontroller.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsDevice
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState

/** Ajustes: dispositivos, centro de control, ventana, cristal, actualizaciones y diagnóstico. */
@Composable
internal fun SettingsTab(
    state: AirPodsUiState,
    logLines: List<String>,
    canDrawOverlays: Boolean,
    contentPadding: PaddingValues,
    onSelectDevice: (AirPodsDevice) -> Unit,
    onRequestOverlay: () -> Unit,
    onRunDiagnostics: () -> Unit,
    onShareReport: () -> Unit,
) {
    TabPage(stringResource(R.string.tab_settings), contentPadding) {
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

        ControlSection(Modifier.padding(top = SECTION_SPACING))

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

        GlassSection(Modifier.padding(top = SECTION_SPACING))

        UpdateCard(Modifier.padding(top = SECTION_SPACING))

        DiagnosticsSection(
            running = state.diagnosticsRunning,
            logLines = logLines,
            onRunDiagnostics = onRunDiagnostics,
            onShareReport = onShareReport,
        )
    }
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
internal fun ExpandablePanel(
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
