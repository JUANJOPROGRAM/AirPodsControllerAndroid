package com.juanjoprogram.airpodscontroller.ui

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode
import kotlinx.coroutines.delay

private data class ModeOption(
    val mode: ListeningMode,
    @param:StringRes val labelRes: Int,
    @param:StringRes val spokenRes: Int,
    @param:DrawableRes val iconRes: Int,
)

private val MODE_OPTIONS = listOf(
    ModeOption(ListeningMode.OFF, R.string.mode_off, R.string.mode_off, R.drawable.ic_mode_off),
    ModeOption(
        ListeningMode.TRANSPARENCY,
        R.string.mode_transparency,
        R.string.mode_transparency,
        R.drawable.ic_mode_transparency,
    ),
    ModeOption(ListeningMode.ADAPTIVE, R.string.mode_adaptive, R.string.mode_adaptive, R.drawable.ic_mode_adaptive),
    ModeOption(
        ListeningMode.NOISE_CANCELLATION,
        R.string.mode_cancellation_selector,
        R.string.mode_cancellation_long,
        R.drawable.ic_mode_cancellation,
    ),
)

private val TRACK_HEIGHT = 64.dp
private val TRACK_PADDING = 3.dp
private const val SLOW_CONFIRM_MS = 600L
private const val REQUEST_HOLD_MS = 300L

@Composable
fun ModeSelector(
    currentMode: ListeningMode?,
    pendingMode: ListeningMode?,
    unconfirmedMode: ListeningMode?,
    enabled: Boolean,
    onSelectMode: (ListeningMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = MODE_OPTIONS.size
    val haptics = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    // Puente hasta que el repositorio publica pendingMode, para que no haya retroceso.
    var requested by remember { mutableStateOf<ListeningMode?>(null) }
    LaunchedEffect(currentMode, pendingMode, unconfirmedMode) { requested = null }
    LaunchedEffect(requested) {
        if (requested != null) {
            delay(REQUEST_HOLD_MS)
            requested = null
        }
    }

    var dragPosition by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(enabled) { if (!enabled) dragPosition = null }

    val target = indicatorTarget(requested, pendingMode, currentMode)
    val targetIndex = MODE_OPTIONS.indexOfFirst { it.mode == target }
    val highlighted = dragPosition?.let { nearestSegment(it, count) } ?: targetIndex

    // El muelle conserva la velocidad al cambiar de destino, así que se puede interrumpir.
    val indicator = remember { Animatable(targetIndex.coerceAtLeast(0).toFloat()) }
    var placed by remember { mutableStateOf(targetIndex >= 0) }
    val destination = dragPosition ?: targetIndex.takeIf { it >= 0 }?.toFloat()
    val dragging = dragPosition != null
    LaunchedEffect(destination, dragging) {
        if (destination == null) {
            placed = false
            return@LaunchedEffect
        }
        if (!placed) {
            indicator.snapTo(destination)
            placed = true
        } else {
            indicator.animateTo(
                destination,
                if (dragging) {
                    spring(dampingRatio = 0.9f, stiffness = 1200f)
                } else {
                    spring(dampingRatio = 0.8f, stiffness = 380f)
                },
            )
        }
    }
    val indicatorAlpha by animateFloatAsState(
        targetValue = if (destination != null) 1f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "modeIndicatorAlpha",
    )
    val indicatorScale by animateFloatAsState(
        targetValue = if (dragging) 1.07f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "modeIndicatorScale",
    )

    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(pendingMode) {
        slow = false
        if (pendingMode != null) {
            delay(SLOW_CONFIRM_MS)
            slow = true
        }
    }

    fun tick() {
        haptics.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                HapticFeedbackType.SegmentTick
            } else {
                HapticFeedbackType.TextHandleMove
            },
        )
    }

    fun select(index: Int) {
        val mode = MODE_OPTIONS[index].mode
        requested = mode
        onSelectMode(mode)
    }

    val latestOnSelect by rememberUpdatedState(onSelectMode)
    val latestTargetIndex by rememberUpdatedState(targetIndex)

    Column(modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else 0.4f),
        ) {
            val segmentWidth = (maxWidth - TRACK_PADDING * 2).coerceAtLeast(0.dp) / count

            // Todas las etiquetas comparten tamaño: el necesario para no partir ninguna palabra.
            val measurer = rememberTextMeasurer()
            val labelStyle = MaterialTheme.typography.bodySmall
            val boldStyle = labelStyle.copy(fontWeight = FontWeight.SemiBold)
            val words = MODE_OPTIONS.flatMap { stringResource(it.labelRes).split(' ', '\n') }
            val widest = words.maxOf { measurer.measure(it, boldStyle, maxLines = 1).size.width }
            val available = with(LocalDensity.current) { (segmentWidth - 4.dp).toPx() }
            val scale = labelScale(widest.toFloat(), available)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TRACK_HEIGHT)
                    .clip(CircleShape)
                    .background(AirPodsColors.CardSecondary)
                    .padding(TRACK_PADDING),
            ) {
                if (indicatorAlpha > 0f && segmentWidth > 0.dp) {
                    Box(
                        modifier = Modifier
                            .width(segmentWidth)
                            .fillMaxHeight()
                            .graphicsLayer {
                                translationX = indicator.value * size.width * if (rtl) -1f else 1f
                                scaleX = indicatorScale
                                scaleY = indicatorScale
                                alpha = indicatorAlpha
                            }
                            .clip(CircleShape)
                            .background(AirPodsColors.Indicator),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TRACK_PADDING)
                    .pointerInput(enabled, rtl) {
                        if (!enabled) return@pointerInput
                        // Solo reclama el gesto si es horizontal: el vertical sigue desplazando la página.
                        var last = -1
                        fun follow(x: Float) {
                            val position = segmentPosition(x, size.width.toFloat(), count, rtl)
                            dragPosition = position
                            val nearest = nearestSegment(position, count)
                            if (nearest != last) {
                                last = nearest
                                tick()
                            }
                        }
                        detectHorizontalDragGestures(
                            onDragStart = { start ->
                                last = latestTargetIndex
                                follow(start.x)
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                follow(change.position.x)
                            },
                            onDragEnd = {
                                dragPosition?.let {
                                    val mode = MODE_OPTIONS[nearestSegment(it, count)].mode
                                    requested = mode
                                    latestOnSelect(mode)
                                }
                                dragPosition = null
                            },
                            onDragCancel = { dragPosition = null },
                        )
                    }
                    .selectableGroup(),
            ) {
                MODE_OPTIONS.forEachIndexed { index, option ->
                    ModeSegment(
                        option = option,
                        selected = currentMode == option.mode,
                        highlighted = highlighted == index,
                        pending = pendingMode == option.mode,
                        slow = slow && pendingMode == option.mode,
                        enabled = enabled,
                        labelScale = scale,
                        onClick = {
                            if (index != targetIndex) tick()
                            select(index)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = unconfirmedMode != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Text(
                text = stringResource(R.string.mode_unconfirmed_warning),
                style = MaterialTheme.typography.bodySmall,
                color = AirPodsColors.Yellow,
                modifier = Modifier
                    .padding(top = 10.dp, start = 4.dp, end = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun ModeSegment(
    option: ModeOption,
    selected: Boolean,
    highlighted: Boolean,
    pending: Boolean,
    slow: Boolean,
    enabled: Boolean,
    labelScale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val pressScale by rememberPressScale(source, pressedScale = 0.92f)
    val label = stringResource(option.labelRes)
    val spoken = stringResource(option.spokenRes)
    val description = if (pending) stringResource(R.string.mode_pending, spoken) else spoken
    val iconColor by animateColorAsState(
        targetValue = if (highlighted) AirPodsColors.TextPrimary else AirPodsColors.IconIdle,
        animationSpec = tween(durationMillis = 200),
        label = "modeIconColor",
    )
    val weight by animateIntAsState(
        targetValue = if (highlighted) FontWeight.SemiBold.weight else FontWeight.Medium.weight,
        animationSpec = tween(durationMillis = 200),
        label = "modeLabelWeight",
    )

    Column(
        modifier = modifier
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
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(TRACK_HEIGHT),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(option.iconRes),
                contentDescription = null,
                modifier = Modifier
                    .size(32.dp)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    },
                tint = iconColor,
            )
            if (slow) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 10.dp, end = 8.dp)
                        .size(10.dp)
                        .clearAndSetSemantics {},
                    strokeWidth = 1.5.dp,
                    color = AirPodsColors.TextSecondary,
                )
            }
        }
        val style = MaterialTheme.typography.bodySmall
        Text(
            text = label,
            style = style.copy(
                fontSize = style.fontSize * labelScale,
                lineHeight = style.lineHeight * labelScale,
            ),
            fontWeight = FontWeight(weight),
            color = AirPodsColors.TextPrimary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier
                .padding(top = 8.dp, start = 2.dp, end = 2.dp, bottom = 2.dp)
                .clearAndSetSemantics {},
        )
    }
}
