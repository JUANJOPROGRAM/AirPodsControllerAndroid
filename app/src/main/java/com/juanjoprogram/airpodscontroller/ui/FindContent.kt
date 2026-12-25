package com.juanjoprogram.airpodscontroller.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.location.Age
import com.juanjoprogram.airpodscontroller.location.LastSeen
import com.juanjoprogram.airpodscontroller.location.LocationAccess
import com.juanjoprogram.airpodscontroller.location.Nearness
import com.juanjoprogram.airpodscontroller.location.ageOf
import java.util.Locale
import kotlin.math.roundToInt

/** Estado de «Encontrar cerca». */
internal data class NearbyUi(
    val supported: Boolean = true,
    val searching: Boolean = false,
    val level: Nearness = Nearness.SIN_SENAL,
    val strength: Float = 0f,
    /** No se pudo escuchar (Bluetooth apagado o sin permiso). */
    val failed: Boolean = false,
)

internal data class FindData(
    val deviceName: String,
    val connected: Boolean,
    val access: LocationAccess,
    val saveEnabled: Boolean,
    val lastSeen: LastSeen?,
    val nowMs: Long,
    val address: String? = null,
    val me: MapPoint? = null,
    val distanceM: Double? = null,
    val inCase: Boolean = false,
    val canRing: Boolean = false,
    val ringing: Boolean = false,
    val mediaMuted: Boolean = false,
    val nearby: NearbyUi = NearbyUi(),
)

internal class FindActions(
    val onActivate: () -> Unit = {},
    val onAllowAlways: () -> Unit = {},
    val onToggleSave: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onDirections: () -> Unit = {},
    val onRing: () -> Unit = {},
    val onStopRing: () -> Unit = {},
    val onToggleNearby: () -> Unit = {},
)

/** La página de Buscar sin estado propio (salvo los diálogos). */
@Composable
internal fun FindContent(data: FindData, actions: FindActions, contentPadding: PaddingValues) {
    var warnRing by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val active = data.saveEnabled && data.access != LocationAccess.NINGUNO

    TabPage(stringResource(R.string.tab_find), contentPadding) {
        val seen = data.lastSeen
        if (seen == null) {
            EmptyCard(active, actions, Modifier.padding(top = SECTION_SPACING))
        } else {
            val status = statusText(data.connected, seen.timeMs, data.nowMs)
            MapView(
                target = MapPoint(seen.lat, seen.lon, seen.accuracyM),
                me = data.me,
                icon = if (data.inCase) R.drawable.ic_case else R.drawable.ic_earbud,
                connected = data.connected,
                description = stringResource(
                    R.string.find_map_description,
                    data.address ?: stringResource(R.string.find_unknown_place),
                    status,
                ),
                modifier = Modifier
                    .padding(top = SECTION_SPACING)
                    .fillMaxWidth()
                    .height(320.dp)
                    .clip(RoundedCornerShape(26.dp)),
            )
            PlaceCard(data, status, actions, onRing = { warnRing = true }, Modifier.padding(top = 12.dp))
            if (!active) {
                Column(Modifier.padding(top = SECTION_SPACING)) {
                    IosButton(stringResource(R.string.find_activate), actions.onActivate)
                    SectionFooter(stringResource(R.string.find_paused))
                }
            }
        }
        // Sin ubicación guardada también se puede hacer sonar.
        if (seen == null && (data.canRing || data.ringing)) {
            RingButton(data, actions, onRing = { warnRing = true }, Modifier.padding(top = 12.dp))
        }
        if (active && data.access == LocationAccess.MIENTRAS_SE_USA) {
            Column(Modifier.padding(top = SECTION_SPACING)) {
                IosGroup {
                    IosRow(
                        title = stringResource(R.string.find_allow_always),
                        titleColor = AirPodsColors.Blue,
                        onClick = actions.onAllowAlways,
                    )
                }
                SectionFooter(stringResource(R.string.find_only_in_use))
            }
        }

        NearbySection(data.nearby, actions.onToggleNearby, Modifier.padding(top = SECTION_SPACING))

        Column(Modifier.padding(top = SECTION_SPACING)) {
            SectionTitle(stringResource(R.string.find_settings))
            IosGroup {
                IosSwitchRow(
                    title = stringResource(R.string.find_save_switch),
                    checked = active,
                    onClick = if (data.access == LocationAccess.NINGUNO) actions.onActivate else actions.onToggleSave,
                    stateText = stringResource(if (active) R.string.find_on else R.string.find_off),
                )
                RowSeparator()
                IosRow(
                    title = stringResource(R.string.find_delete),
                    titleColor = AirPodsColors.Red,
                    enabled = seen != null,
                    onClick = { confirmDelete = true },
                )
            }
            SectionFooter(stringResource(R.string.find_privacy))
        }
    }

    if (warnRing) {
        ConfirmDialog(
            title = stringResource(R.string.find_ring_warning_title),
            text = stringResource(R.string.find_ring_warning),
            confirm = stringResource(R.string.find_ring),
            onConfirm = actions.onRing,
            onDismiss = { warnRing = false },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.find_delete_title),
            text = stringResource(R.string.find_delete_text),
            confirm = stringResource(R.string.find_delete_confirm),
            confirmColor = AirPodsColors.Red,
            onConfirm = actions.onDelete,
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
internal fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmColor: Color = AirPodsColors.Blue,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AirPodsColors.CardSecondary,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onConfirm()
                },
            ) { Text(confirm, color = confirmColor, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.find_cancel), color = AirPodsColors.Blue) }
        },
    )
}

@Composable
private fun statusText(connected: Boolean, seenMs: Long, nowMs: Long): String {
    if (connected) return stringResource(R.string.find_connected_now)
    return when (val age = ageOf(seenMs, nowMs)) {
        Age.Now -> stringResource(R.string.find_seen_now)
        is Age.Minutes -> stringResource(R.string.find_seen_minutes, age.value)
        is Age.Hours -> stringResource(R.string.find_seen_hours, age.value)
        is Age.Days -> pluralStringResource(R.plurals.find_seen_days, age.value, age.value)
    }
}

/** «120 m» o «2,3 km». */
internal fun distanceText(meters: Double, locale: Locale = Locale.getDefault()): String =
    if (meters < 995) {
        "${(meters / 10).roundToInt() * 10} m"
    } else {
        String.format(locale, "%.1f km", meters / 1000)
    }

@Composable
private fun EmptyCard(active: Boolean, actions: FindActions, modifier: Modifier) {
    IosGroup(modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(AirPodsColors.Blue.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_tab_find),
                    contentDescription = null,
                    tint = AirPodsColors.Blue,
                    modifier = Modifier.size(36.dp),
                )
            }
            Text(
                text = stringResource(if (active) R.string.find_waiting_title else R.string.find_empty_title),
                style = MaterialTheme.typography.titleLarge,
                color = AirPodsColors.TextPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(if (active) R.string.find_waiting_text else R.string.find_empty_text),
                style = MaterialTheme.typography.bodyMedium,
                color = AirPodsColors.TextSecondary,
                textAlign = TextAlign.Center,
            )
            if (!active) IosButton(stringResource(R.string.find_activate), actions.onActivate)
        }
    }
}

@Composable
private fun PlaceCard(data: FindData, status: String, actions: FindActions, onRing: () -> Unit, modifier: Modifier) {
    IosGroup(modifier) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(data.deviceName, style = MaterialTheme.typography.titleLarge, color = AirPodsColors.TextPrimary)
            data.address?.let {
                Text(it, style = MaterialTheme.typography.bodyLarge, color = AirPodsColors.TextPrimary)
            }
            val distance = data.distanceM?.let { stringResource(R.string.find_distance, distanceText(it)) }
            Text(
                text = listOfNotNull(status, distance).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = if (data.connected) AirPodsColors.Green else AirPodsColors.TextSecondary,
            )
            if (!data.connected) {
                Text(
                    text = stringResource(R.string.find_phone_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = AirPodsColors.TextSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Row(
                modifier = Modifier.padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IosButton(
                    stringResource(R.string.find_directions),
                    actions.onDirections,
                    modifier = Modifier.weight(1f),
                )
                RingButton(data, actions, onRing, Modifier.weight(1f))
            }
            if (!data.canRing && !data.ringing) {
                Note(stringResource(R.string.find_ring_unavailable))
            } else if (data.ringing && data.mediaMuted) {
                Note(stringResource(R.string.find_ring_muted))
            }
        }
    }
}

@Composable
private fun RingButton(data: FindData, actions: FindActions, onRing: () -> Unit, modifier: Modifier) {
    IosButton(
        text = stringResource(if (data.ringing) R.string.find_ring_stop else R.string.find_ring),
        onClick = if (data.ringing) actions.onStopRing else onRing,
        modifier = modifier,
        filled = data.ringing,
        enabled = data.canRing || data.ringing,
    )
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = AirPodsColors.TextSecondary)
}

@Composable
private fun NearbySection(nearby: NearbyUi, onToggle: () -> Unit, modifier: Modifier) {
    val level = stringResource(
        when (nearby.level) {
            Nearness.MUY_CERCA -> R.string.find_very_near
            Nearness.CERCA -> R.string.find_near
            Nearness.LEJOS -> R.string.find_far
            Nearness.SIN_SENAL -> R.string.find_no_signal
        },
    )
    val color = when (nearby.level) {
        Nearness.MUY_CERCA -> AirPodsColors.Green
        Nearness.SIN_SENAL -> AirPodsColors.StatusGray
        else -> AirPodsColors.Blue
    }
    val reduceMotion = rememberReduceMotion()
    val strength by animateFloatAsState(
        targetValue = if (nearby.searching) nearby.strength else 0f,
        animationSpec = if (reduceMotion) snap() else spring(stiffness = 60f),
        label = "cercania",
    )
    Column(modifier) {
        SectionTitle(stringResource(R.string.find_nearby_title))
        IosGroup {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!nearby.supported) {
                    Note(stringResource(R.string.find_nearby_unsupported))
                } else {
                    if (nearby.searching) {
                        Canvas(Modifier.size(200.dp)) {
                            val radius = size.minDimension / 2
                            for (ring in 3 downTo 1) {
                                drawCircle(color.copy(alpha = 0.08f), radius * ring / 3f)
                            }
                            drawCircle(color.copy(alpha = 0.45f), radius * (0.12f + 0.88f * strength))
                            drawCircle(Color.White, radius * 0.08f)
                        }
                        Text(
                            text = level,
                            style = MaterialTheme.typography.headlineSmall,
                            color = AirPodsColors.TextPrimary,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    if (nearby.failed) Note(stringResource(R.string.find_nearby_failed))
                    IosButton(
                        text = stringResource(
                            if (nearby.searching) R.string.find_nearby_stop else R.string.find_nearby_start,
                        ),
                        onClick = onToggle,
                        filled = !nearby.searching,
                    )
                }
            }
        }
        SectionFooter(stringResource(R.string.find_nearby_note))
    }
}
