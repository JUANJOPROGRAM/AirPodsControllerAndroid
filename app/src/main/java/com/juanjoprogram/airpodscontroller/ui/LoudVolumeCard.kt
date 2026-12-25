package com.juanjoprogram.airpodscontroller.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.juanjoprogram.airpodscontroller.R
import kotlinx.coroutines.launch

/** Cartel «Volumen alto», como un aviso de iOS. Entra y sale por arriba. */
@Composable
internal fun LoudVolumeCard(
    visible: Boolean,
    onLower: () -> Unit,
    onDismiss: () -> Unit,
    onGone: () -> Unit,
) {
    val reduceMotion = rememberReduceMotion()
    // 0 = escondido arriba, 1 = en su sitio.
    val shown = remember { Animatable(0f) }
    val drag = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnGone by rememberUpdatedState(onGone)

    LaunchedEffect(visible) {
        val target = if (visible) 1f else 0f
        if (reduceMotion) {
            shown.snapTo(target)
        } else {
            shown.animateTo(target, spring(dampingRatio = if (visible) 0.78f else 1f, stiffness = 380f))
        }
        if (!visible) currentOnGone()
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            // Se cierra deslizando hacia arriba.
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (drag.value < -24.dp.toPx()) {
                            currentOnDismiss()
                        } else {
                            scope.launch { drag.animateTo(0f, spring()) }
                        }
                    },
                    onDragCancel = { scope.launch { drag.animateTo(0f, spring()) } },
                ) { change, amount ->
                    change.consume()
                    scope.launch { drag.snapTo((drag.value + amount).coerceAtMost(0f)) }
                }
            }
            // Hueco para la sombra.
            .padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 16.dp),
    ) {
        val shape = RoundedCornerShape(26.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    translationY = (shown.value - 1f) * (size.height + 24.dp.toPx()) + drag.value
                    alpha = shown.value.coerceIn(0f, 1f)
                }
                .shadow(elevation = 10.dp, shape = shape)
                .background(AirPodsColors.Card, shape)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    dismiss { currentOnDismiss(); true }
                }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(AirPodsColors.Amber, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_loud_volume),
                        contentDescription = null,
                        tint = AirPodsColors.TextPrimary,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.hearing_alert_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = AirPodsColors.TextPrimary,
                    )
                    Text(
                        text = stringResource(R.string.hearing_alert_text),
                        style = MaterialTheme.typography.bodyMedium,
                        color = AirPodsColors.TextSecondary,
                    )
                }
            }
            IosButton(text = stringResource(R.string.hearing_alert_lower), onClick = onLower)
        }
    }
}
