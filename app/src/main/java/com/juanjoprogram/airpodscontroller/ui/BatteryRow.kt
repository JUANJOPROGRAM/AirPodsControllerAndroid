package com.juanjoprogram.airpodscontroller.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.protocol.BatteryState
import com.juanjoprogram.airpodscontroller.protocol.BudBattery
import com.juanjoprogram.airpodscontroller.protocol.ChargeStatus

@Composable
fun BatteryRow(
    battery: BatteryState,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BatteryIndicator(
            bud = battery.left,
            label = stringResource(R.string.battery_left),
            badge = stringResource(R.string.battery_badge_left),
            modifier = Modifier.weight(1f),
        )
        BatteryIndicator(
            bud = battery.right,
            label = stringResource(R.string.battery_right),
            badge = stringResource(R.string.battery_badge_right),
            modifier = Modifier.weight(1f),
        )
        BatteryIndicator(
            bud = battery.caseBattery,
            label = stringResource(R.string.battery_case),
            badge = null,
            modifier = Modifier.weight(1f),
        )
    }
}

/** [badge] null = estuche, que usa su icono. */
@Composable
private fun BatteryIndicator(
    bud: BudBattery?,
    label: String,
    badge: String?,
    modifier: Modifier = Modifier,
) {
    val level = visibleBatteryLevel(bud)
    val isCharging = bud?.status == ChargeStatus.CHARGING
    val valueText = if (level != null) {
        stringResource(R.string.battery_percent, level)
    } else {
        stringResource(R.string.value_unknown)
    }
    val accessibilityText = if (isCharging) {
        stringResource(R.string.battery_cd_charging, label, valueText)
    } else {
        stringResource(R.string.battery_cd, label, valueText)
    }

    Column(
        modifier = modifier.clearAndSetSemantics { contentDescription = accessibilityText },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BatteryRing(level = level, isCharging = isCharging)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            BatteryBadge(badge)
            // El número sube o baja según cambie el nivel.
            AnimatedContent(
                targetState = level,
                transitionSpec = {
                    val up = (targetState ?: 0) >= (initialState ?: 0)
                    (slideInVertically { if (up) it / 2 else -it / 2 } + fadeIn()) togetherWith
                        (slideOutVertically { if (up) -it / 2 else it / 2 } + fadeOut())
                },
                label = "batteryValue",
            ) { shown ->
                Text(
                    text = if (shown != null) {
                        stringResource(R.string.battery_percent, shown)
                    } else {
                        stringResource(R.string.value_unknown)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = AirPodsColors.TextSecondary,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun BatteryBadge(badge: String?) {
    Box(
        modifier = Modifier
            .size(17.dp)
            .clip(CircleShape)
            .background(AirPodsColors.StatusGray),
        contentAlignment = Alignment.Center,
    ) {
        if (badge != null) {
            // Tamaño fijo: es un distintivo gráfico dentro de un círculo fijo.
            val size = with(LocalDensity.current) { 11.dp.toSp() }
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = size, lineHeight = size),
                fontWeight = FontWeight.Bold,
                color = AirPodsColors.Background,
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_case),
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = AirPodsColors.Background,
            )
        }
    }
}

@Composable
private fun BatteryRing(level: Int?, isCharging: Boolean) {
    val target = (level ?: 0) / 100f
    // Arranca vacío para que se llene al llegar el dato.
    val inspection = LocalInspectionMode.current
    val progress = remember { Animatable(if (inspection) target else 0f) }
    LaunchedEffect(target) {
        progress.animateTo(target, spring(dampingRatio = 0.9f, stiffness = 60f))
    }
    val ringColor by animateColorAsState(
        targetValue = when {
            level != null && level <= 10 -> AirPodsColors.Red
            level != null && level <= 20 -> AirPodsColors.Yellow
            else -> AirPodsColors.Green
        },
        label = "batteryColor",
    )

    Box(
        modifier = Modifier.size(52.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp),
        ) {
            val stroke = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round)
            drawArc(AirPodsColors.CardSecondary, 0f, 360f, useCenter = false, style = stroke)
            if (level != null && progress.value > 0f) {
                drawArc(ringColor, -90f, 360f * progress.value.coerceAtMost(1f), useCenter = false, style = stroke)
            }
        }
        if (isCharging) ChargingBolt(ringColor)
    }
}

@Composable
private fun ChargingBolt(color: androidx.compose.ui.graphics.Color) {
    var shown by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { shown = 1 }
    val entrance by animateFloatAsState(
        targetValue = shown.toFloat(),
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 350f),
        label = "boltEntrance",
    )
    val pulse = if (rememberReduceMotion()) {
        null
    } else {
        rememberInfiniteTransition(label = "bolt").animateFloat(
            initialValue = 1f,
            targetValue = 0.55f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 900), RepeatMode.Reverse),
            label = "boltPulse",
        )
    }
    Icon(
        painter = painterResource(R.drawable.ic_bolt),
        contentDescription = null,
        modifier = Modifier
            .size(22.dp)
            .graphicsLayer {
                scaleX = entrance
                scaleY = entrance
                alpha = pulse?.value ?: 1f
            },
        tint = color,
    )
}
