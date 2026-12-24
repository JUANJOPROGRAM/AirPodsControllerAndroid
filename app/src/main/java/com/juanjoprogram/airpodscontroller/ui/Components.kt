package com.juanjoprogram.airpodscontroller.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.protocol.BatteryState
import com.juanjoprogram.airpodscontroller.protocol.BudBattery
import com.juanjoprogram.airpodscontroller.protocol.ChargeStatus
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode

private data class ModeOption(
    val mode: ListeningMode,
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val iconRes: Int,
)

private val MODE_OPTIONS = listOf(
    ModeOption(ListeningMode.OFF, R.string.mode_off, R.drawable.ic_mode_off),
    ModeOption(ListeningMode.TRANSPARENCY, R.string.mode_transparency, R.drawable.ic_mode_transparency),
    ModeOption(ListeningMode.ADAPTIVE, R.string.mode_adaptive, R.drawable.ic_mode_adaptive),
    ModeOption(ListeningMode.NOISE_CANCELLATION, R.string.mode_cancellation, R.drawable.ic_mode_cancellation),
)

@Composable
fun ModeSelector(
    currentMode: ListeningMode?,
    pendingMode: ListeningMode?,
    unconfirmedMode: ListeningMode?,
    enabled: Boolean,
    onSelectMode: (ListeningMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeIndex = currentMode?.let { mode -> MODE_OPTIONS.indexOfFirst { it.mode == mode } } ?: -1
    var lastActiveIndex by remember { mutableIntStateOf(-1) }
    var holdIndex by remember { mutableIntStateOf(0) }
    val targetIndex = if (activeIndex >= 0) activeIndex else holdIndex
    val animatedIndex by animateFloatAsState(
        targetValue = targetIndex.toFloat(),
        animationSpec = if (activeIndex >= 0 && lastActiveIndex >= 0) {
            tween(durationMillis = 250)
        } else {
            snap()
        },
        label = "modeIndicatorIndex",
    )
    val indicatorAlpha by animateFloatAsState(
        targetValue = if (activeIndex >= 0) 1f else 0f,
        animationSpec = tween(durationMillis = 250),
        label = "modeIndicatorAlpha",
    )
    SideEffect {
        if (activeIndex >= 0) holdIndex = activeIndex
        lastActiveIndex = activeIndex
    }

    Column(modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else 0.4f),
        ) {
            val trackPadding = 4.dp
            val segmentWidth = (maxWidth - trackPadding * 2).coerceAtLeast(0.dp) / MODE_OPTIONS.size

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(AirPodsColors.CardSecondary)
                    .padding(trackPadding),
            ) {
                if (indicatorAlpha > 0f && segmentWidth > 0.dp) {
                    Box(
                        modifier = Modifier
                            .offset(x = segmentWidth * animatedIndex)
                            .width(segmentWidth)
                            .fillMaxHeight()
                            .alpha(indicatorAlpha)
                            .clip(RoundedCornerShape(14.dp))
                            .background(AirPodsColors.Blue),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = trackPadding)
                    .selectableGroup(),
            ) {
                MODE_OPTIONS.forEach { option ->
                    val isSelected = currentMode == option.mode
                    val isPending = pendingMode == option.mode
                    val label = stringResource(option.labelRes)
                    val accessibilityDescription = if (isPending) {
                        stringResource(R.string.mode_pending, label)
                    } else {
                        label
                    }
                    val contentColor = if (isSelected) AirPodsColors.TextPrimary else AirPodsColors.TextSecondary

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .selectable(
                                selected = isSelected,
                                enabled = enabled,
                                role = Role.RadioButton,
                                onClick = { onSelectMode(option.mode) },
                            )
                            .semantics(mergeDescendants = true) {
                                contentDescription = accessibilityDescription
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(option.iconRes),
                                contentDescription = null,
                                modifier = Modifier.size(22.dp),
                                tint = contentColor,
                            )
                            if (isPending) {
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 6.dp, end = 8.dp)
                                        .size(12.dp),
                                    strokeWidth = 1.8.dp,
                                    color = AirPodsColors.TextPrimary,
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = unconfirmedMode != null) {
            Text(
                text = stringResource(R.string.mode_unconfirmed_warning),
                style = MaterialTheme.typography.bodySmall,
                color = AirPodsColors.Yellow,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
fun BatteryRow(
    battery: BatteryState,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BatteryIndicator(
            bud = battery.left,
            label = stringResource(R.string.battery_left),
            modifier = Modifier.weight(1f),
        )
        BatteryIndicator(
            bud = battery.right,
            label = stringResource(R.string.battery_right),
            modifier = Modifier.weight(1f),
        )
        BatteryIndicator(
            bud = battery.caseBattery,
            label = stringResource(R.string.battery_case),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun BatteryIndicator(
    bud: BudBattery?,
    label: String,
    modifier: Modifier = Modifier,
) {
    val validLevel = bud?.level?.takeIf { bud.status != ChargeStatus.DISCONNECTED && it in 0..100 }
    val isCharging = bud?.status == ChargeStatus.CHARGING
    val targetProgress = (validLevel ?: 0) / 100f
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 300),
        label = "batteryRing",
    )
    val ringColor = when {
        validLevel == null -> AirPodsColors.CardSecondary
        validLevel <= 10 -> AirPodsColors.Red
        validLevel <= 20 -> AirPodsColors.Yellow
        else -> AirPodsColors.Green
    }
    val boltColor = if (validLevel != null && validLevel <= 20) ringColor else AirPodsColors.Green
    val valueText = if (validLevel != null) {
        stringResource(R.string.battery_percent, validLevel)
    } else {
        stringResource(R.string.value_unknown)
    }
    val accessibilityText = if (isCharging) {
        stringResource(R.string.battery_cd_charging, label, valueText)
    } else {
        stringResource(R.string.battery_cd, label, valueText)
    }

    Column(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = accessibilityText
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(68.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp),
            ) {
                val strokeWidth = 5.5.dp.toPx()
                val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                drawArc(
                    color = AirPodsColors.CardSecondary,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = stroke,
                )
                if (validLevel != null && animatedProgress > 0f) {
                    drawArc(
                        color = ringColor,
                        startAngle = -90f,
                        sweepAngle = 360f * animatedProgress,
                        useCenter = false,
                        style = stroke,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (validLevel != null) AirPodsColors.TextPrimary else AirPodsColors.TextSecondary,
                )
                if (isCharging) {
                    Icon(
                        painter = painterResource(R.drawable.ic_bolt),
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = boltColor,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = AirPodsColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun AirPodsIllustration(
    modifier: Modifier = Modifier,
    iconSize: Dp = 32.dp,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_earbud),
            contentDescription = null,
            modifier = Modifier.size(iconSize),
            tint = AirPodsColors.TextPrimary,
        )
        Icon(
            painter = painterResource(R.drawable.ic_earbud),
            contentDescription = null,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer { scaleX = -1f },
            tint = AirPodsColors.TextPrimary,
        )
        Icon(
            painter = painterResource(R.drawable.ic_case),
            contentDescription = null,
            modifier = Modifier.size(iconSize),
            tint = AirPodsColors.TextSecondary,
        )
    }
}

@Composable
fun AirPodsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = AirPodsColors.Card,
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
fun StatusDot(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
fun ChevronIcon(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    color: Color = AirPodsColors.TextSecondary,
) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "chevronRotation",
    )
    Canvas(
        modifier = modifier
            .size(16.dp)
            .graphicsLayer { rotationZ = rotation },
    ) {
        val strokeWidth = 2.dp.toPx()
        val left = size.width * 0.35f
        val right = size.width * 0.65f
        val top = size.height * 0.25f
        val mid = size.height * 0.5f
        val bottom = size.height * 0.75f
        drawLine(color, Offset(left, top), Offset(right, mid), strokeWidth, StrokeCap.Round)
        drawLine(color, Offset(right, mid), Offset(left, bottom), strokeWidth, StrokeCap.Round)
    }
}
