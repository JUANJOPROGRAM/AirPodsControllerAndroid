package com.juanjoprogram.airpodscontroller.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.juanjoprogram.airpodscontroller.R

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
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

/** [pulsing]: latido suave mientras se está conectando. */
@Composable
fun StatusDot(
    color: Color,
    modifier: Modifier = Modifier,
    pulsing: Boolean = false,
) {
    val pulse = if (pulsing && !rememberReduceMotion()) {
        rememberInfiniteTransition(label = "statusDot").animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 700), RepeatMode.Reverse),
            label = "statusDotPulse",
        )
    } else {
        null
    }
    Box(
        modifier = modifier
            .size(8.dp)
            .graphicsLayer { alpha = pulse?.value ?: 1f }
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
fun ChevronIcon(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    color: Color = AirPodsColors.Chevron,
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
        val top = size.height * 0.22f
        val mid = size.height * 0.5f
        val bottom = size.height * 0.78f
        drawLine(color, Offset(left, top), Offset(right, mid), strokeWidth, StrokeCap.Round)
        drawLine(color, Offset(right, mid), Offset(left, bottom), strokeWidth, StrokeCap.Round)
    }
}
