package com.juanjoprogram.airpodscontroller.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.audio.SoundPlan
import com.juanjoprogram.airpodscontroller.audio.SoundPrefs
import com.juanjoprogram.airpodscontroller.audio.SoundPreset
import com.juanjoprogram.airpodscontroller.audio.SoundStatus
import com.juanjoprogram.airpodscontroller.audio.SoundSupport
import com.juanjoprogram.airpodscontroller.audio.soundEngine
import com.juanjoprogram.airpodscontroller.audio.soundSettings
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import kotlin.math.roundToInt

/** Lo que se puede cambiar en la pantalla. */
internal class SoundActions(
    val setEqEnabled: (Boolean) -> Unit = {},
    val setPreset: (SoundPreset) -> Unit = {},
    val setBand: (Int, Float) -> Unit = { _, _ -> },
    val setLeft: (Int) -> Unit = {},
    val setRight: (Int) -> Unit = {},
    val matchEars: () -> Unit = {},
    val setConnectEnabled: (Boolean) -> Unit = {},
    val setConnectPercent: (Int) -> Unit = {},
)

/** Sonido: volumen, ecualizador y cuidado de la audición. */
@Composable
internal fun SoundTab(state: AirPodsUiState, contentPadding: PaddingValues) {
    val context = LocalContext.current
    val settings = remember(context) { context.soundSettings }
    val prefs by settings.state.collectAsStateWithLifecycle()
    val status by context.soundEngine.status.collectAsStateWithLifecycle()
    val actions = remember(settings) {
        SoundActions(
            setEqEnabled = settings::setEqEnabled,
            setPreset = settings::setPreset,
            setBand = settings::setBand,
            setLeft = settings::setLeft,
            setRight = settings::setRight,
            matchEars = settings::matchEars,
            setConnectEnabled = settings::setConnectVolumeEnabled,
            setConnectPercent = settings::setConnectVolumePercent,
        )
    }
    SoundContent(prefs, status, rememberMediaVolume(), actions, contentPadding)
}

/** La pantalla sin estado propio de la app, para poder probarla con datos simulados. */
@Composable
internal fun SoundContent(
    prefs: SoundPrefs,
    status: SoundStatus,
    volume: MediaVolume,
    actions: SoundActions,
    contentPadding: PaddingValues,
) {
    TabPage(stringResource(R.string.tab_sound), contentPadding) {
        SectionFooter(stringResource(statusText(prefs, status)))

        Column(Modifier.padding(top = SECTION_SPACING)) {
            SectionTitle(stringResource(R.string.sound_volume))
            VolumeSlider(volume)
        }

        EarsSection(prefs, status, actions, Modifier.padding(top = SECTION_SPACING))
        EqualizerSection(prefs, actions, Modifier.padding(top = SECTION_SPACING))
        ConnectSection(prefs, actions, Modifier.padding(top = SECTION_SPACING))
        HearingSection(Modifier.padding(top = SECTION_SPACING))
    }
}

/** La frase que resume si se está aplicando algo. */
@StringRes
internal fun statusText(prefs: SoundPrefs, status: SoundStatus): Int {
    val neutral = SoundPlan.from(prefs).isNeutral
    return when {
        status.support == SoundSupport.NONE && !status.active -> R.string.sound_status_unsupported
        !status.connected -> R.string.sound_status_waiting
        neutral -> R.string.sound_status_neutral
        status.sessionsOnly -> R.string.sound_status_apps
        status.active -> R.string.sound_status_applied
        else -> R.string.sound_status_waiting
    }
}

@Composable
private fun EarsSection(
    prefs: SoundPrefs,
    status: SoundStatus,
    actions: SoundActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        SectionTitle(stringResource(R.string.sound_ears))
        EarSlider(stringResource(R.string.sound_left), prefs.left, actions.setLeft)
        EarSlider(stringResource(R.string.sound_right), prefs.right, actions.setRight)
        AnimatedVisibility(
            visible = prefs.left != prefs.right,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            IosButton(
                text = stringResource(R.string.sound_match),
                onClick = actions.matchEars,
                filled = false,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (status.support == SoundSupport.EQUALIZER_ONLY) {
            SectionFooter(stringResource(R.string.sound_status_no_ears))
        }
    }
}

@Composable
private fun EarSlider(label: String, percent: Int, onChange: (Int) -> Unit) {
    val value = stringResource(R.string.hearing_percent, percent)
    Column(Modifier.padding(bottom = 10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = AirPodsColors.TextPrimary)
            Text(value, style = MaterialTheme.typography.bodyLarge, color = AirPodsColors.TextSecondary)
        }
        CapsuleSlider(
            fraction = percent / 100f,
            steps = 100,
            label = label,
            onChange = { onChange((it * 100).roundToInt()) },
        )
    }
}

@Composable
private fun EqualizerSection(prefs: SoundPrefs, actions: SoundActions, modifier: Modifier = Modifier) {
    Column(modifier) {
        SectionTitle(stringResource(R.string.sound_equalizer))
        IosGroup {
            IosSwitchRow(
                title = stringResource(R.string.sound_equalizer_switch),
                checked = prefs.eqEnabled,
                onClick = { actions.setEqEnabled(!prefs.eqEnabled) },
                stateText = stringResource(
                    if (prefs.eqEnabled) R.string.hearing_enabled else R.string.hearing_disabled,
                ),
            )
            RowSeparator()
            EqualizerChart(
                gains = prefs.gains,
                enabled = prefs.eqEnabled,
                onBand = actions.setBand,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 12.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SoundPreset.entries.forEach { preset ->
                    PresetChip(
                        text = stringResource(presetName(preset)),
                        chosen = prefs.preset == preset,
                        enabled = prefs.eqEnabled,
                        onClick = { actions.setPreset(preset) },
                    )
                }
            }
        }
        SectionFooter(stringResource(R.string.sound_equalizer_footer))
    }
}

@Composable
private fun PresetChip(text: String, chosen: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val container by animateColorAsState(
        targetValue = if (chosen && enabled) AirPodsColors.Blue else AirPodsColors.CardSecondary,
        label = "preset",
    )
    Box(
        modifier = Modifier
            .semantics { selected = chosen }
            .iosClickable(style = PressStyle.Button, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .clip(CircleShape)
            .background(container)
            .defaultMinSize(minHeight = 40.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
            color = if (enabled) AirPodsColors.TextPrimary else AirPodsColors.TextSecondary,
        )
    }
}

@StringRes
private fun presetName(preset: SoundPreset): Int = when (preset) {
    SoundPreset.FLAT -> R.string.sound_preset_flat
    SoundPreset.BASS -> R.string.sound_preset_bass
    SoundPreset.VOICE -> R.string.sound_preset_voice
    SoundPreset.TREBLE -> R.string.sound_preset_treble
    SoundPreset.ROCK -> R.string.sound_preset_rock
    SoundPreset.POP -> R.string.sound_preset_pop
    SoundPreset.ELECTRONIC -> R.string.sound_preset_electronic
    SoundPreset.ACOUSTIC -> R.string.sound_preset_acoustic
    SoundPreset.NIGHT -> R.string.sound_preset_night
    SoundPreset.CUSTOM -> R.string.sound_preset_custom
}

@Composable
private fun ConnectSection(prefs: SoundPrefs, actions: SoundActions, modifier: Modifier = Modifier) {
    // Mientras se arrastra solo cambia la pantalla.
    var dragged by remember { mutableStateOf<Int?>(null) }
    val percent = dragged ?: prefs.connectVolumePercent

    Column(modifier) {
        SectionTitle(stringResource(R.string.sound_connect))
        IosGroup {
            IosSwitchRow(
                title = stringResource(R.string.sound_connect_switch),
                checked = prefs.connectVolumeEnabled,
                onClick = { actions.setConnectEnabled(!prefs.connectVolumeEnabled) },
                stateText = stringResource(
                    if (prefs.connectVolumeEnabled) R.string.hearing_enabled else R.string.hearing_disabled,
                ),
            )
            AnimatedVisibility(
                visible = prefs.connectVolumeEnabled,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Column {
                    RowSeparator()
                    val title = stringResource(R.string.sound_connect_level)
                    val value = stringResource(R.string.hearing_percent, percent)
                    IosRow(title = title, value = value)
                    PercentSlider(
                        percent = percent,
                        label = title,
                        valueText = value,
                        onDrag = { dragged = it },
                        onSelect = {
                            actions.setConnectPercent(it)
                            dragged = null
                        },
                        onCancel = { dragged = null },
                        range = 0..100,
                        step = 5,
                        modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 8.dp),
                    )
                }
            }
        }
        SectionFooter(stringResource(R.string.sound_connect_footer))
    }
}
