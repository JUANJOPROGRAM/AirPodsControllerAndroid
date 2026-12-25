package com.juanjoprogram.airpodscontroller.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.audio.VolumeLimit
import com.juanjoprogram.airpodscontroller.audio.hearingSettings
import kotlin.math.roundToInt

private val THUMB_SIZE = 28.dp

/** Límite y aviso de volumen mientras se usan los AirPods. */
@Composable
internal fun HearingSection(modifier: Modifier = Modifier) {
    val settings = LocalContext.current.hearingSettings
    val limit by settings.limit.collectAsStateWithLifecycle()
    // Mientras se arrastra solo cambia la pantalla: el volumen no se toca hasta soltar.
    var dragged by remember { mutableStateOf<Int?>(null) }
    val percent = dragged ?: limit.percent

    Column(modifier) {
        SectionTitle(stringResource(R.string.hearing_title))
        IosGroup {
            IosSwitchRow(
                title = stringResource(R.string.hearing_limit_switch),
                checked = limit.enabled,
                onClick = { settings.setEnabled(!limit.enabled) },
                stateText = stringResource(
                    if (limit.enabled) R.string.hearing_enabled else R.string.hearing_disabled,
                ),
            )
            AnimatedVisibility(
                visible = limit.enabled,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Column {
                    RowSeparator()
                    val title = stringResource(R.string.hearing_max_volume)
                    val value = stringResource(R.string.hearing_percent, percent)
                    IosRow(title = title, value = value)
                    PercentSlider(
                        percent = percent,
                        label = title,
                        valueText = value,
                        onDrag = { dragged = it },
                        onSelect = {
                            settings.setPercent(it)
                            dragged = null
                        },
                        onCancel = { dragged = null },
                        modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 8.dp),
                    )
                }
            }
            RowSeparator()
            IosSwitchRow(
                title = stringResource(R.string.hearing_alert_switch),
                checked = limit.warnLoud,
                onClick = { settings.setWarnLoud(!limit.warnLoud) },
                stateText = stringResource(
                    if (limit.warnLoud) R.string.hearing_enabled else R.string.hearing_disabled,
                ),
            )
        }
        SectionFooter(
            stringResource(R.string.hearing_explanation) + " " + stringResource(R.string.hearing_alert_footer),
        )
    }
}

/** Deslizador al estilo iOS: se puede tocar o arrastrar en horizontal. */
@Composable
internal fun PercentSlider(
    percent: Int,
    label: String,
    valueText: String,
    onDrag: (Int) -> Unit,
    onSelect: (Int) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    range: IntRange = VolumeLimit.MIN_PERCENT..VolumeLimit.MAX_PERCENT,
    step: Int = VolumeLimit.STEP_PERCENT,
) {
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentOnCancel by rememberUpdatedState(onCancel)

    /** El valor del rango y del paso más cercano. */
    fun snap(value: Float): Int {
        val inRange = value.coerceIn(range.first.toFloat(), range.last.toFloat())
        return range.first + ((inRange - range.first) / step).roundToInt() * step
    }

    /** Porcentaje que corresponde a una posición horizontal. */
    fun percentAt(x: Float, width: Int, thumb: Float): Int {
        val fraction = ((x - thumb / 2) / (width - thumb)).coerceIn(0f, 1f)
        return snap(range.first + fraction * (range.last - range.first))
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                stateDescription = valueText
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = percent.toFloat(),
                    range = range.first.toFloat()..range.last.toFloat(),
                    steps = (range.last - range.first) / step - 1,
                )
                setProgress { target ->
                    currentOnSelect(snap(target))
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { currentOnSelect(percentAt(it.x, size.width, THUMB_SIZE.toPx())) }
            }
            // Solo reclama el gesto si es horizontal: el desplazamiento vertical sigue funcionando.
            .pointerInput(Unit) {
                var last = 0
                detectHorizontalDragGestures(
                    onDragStart = {
                        last = percentAt(it.x, size.width, THUMB_SIZE.toPx())
                        currentOnDrag(last)
                    },
                    onDragEnd = { currentOnSelect(last) },
                    onDragCancel = { currentOnCancel() },
                ) { change, _ ->
                    change.consume()
                    last = percentAt(change.position.x, size.width, THUMB_SIZE.toPx())
                    currentOnDrag(last)
                }
            },
        contentAlignment = AbsoluteAlignment.CenterLeft,
    ) {
        val start = (maxWidth - THUMB_SIZE) * ((percent - range.first).toFloat() / (range.last - range.first))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(CircleShape)
                .background(AirPodsColors.CardSecondary),
        )
        Box(
            modifier = Modifier
                .width(start + THUMB_SIZE / 2)
                .height(4.dp)
                .clip(CircleShape)
                .background(AirPodsColors.Blue),
        )
        Box(
            modifier = Modifier
                .absoluteOffset(x = start)
                .size(THUMB_SIZE)
                .shadow(elevation = 4.dp, shape = CircleShape)
                .background(AirPodsColors.TextPrimary, CircleShape),
        )
    }
}
