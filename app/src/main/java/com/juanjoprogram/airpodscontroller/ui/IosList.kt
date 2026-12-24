package com.juanjoprogram.airpodscontroller.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/** Título gris fuera del grupo. */
@Composable
internal fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.SemiBold,
        color = AirPodsColors.TextSecondary,
        modifier = Modifier
            .padding(start = 18.dp, end = 18.dp, bottom = 8.dp)
            .semantics { heading() },
    )
}

/** Explicación gris bajo un grupo. */
@Composable
internal fun SectionFooter(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = AirPodsColors.TextSecondary,
        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp),
    )
}

@Composable
internal fun IosGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(AirPodsColors.Card),
        content = content,
    )
}

@Composable
internal fun RowSeparator() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .height(0.7.dp)
            .background(AirPodsColors.Separator),
    )
}

@Composable
internal fun IosRow(
    title: String,
    modifier: Modifier = Modifier,
    titleColor: Color = AirPodsColors.TextPrimary,
    value: String? = null,
    valueColor: Color = AirPodsColors.TextSecondary,
    enabled: Boolean = true,
    role: Role? = Role.Button,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.iosClickable(enabled = enabled, role = role, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .defaultMinSize(minHeight = 52.dp)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) titleColor else AirPodsColors.TextSecondary,
            modifier = Modifier.weight(1f),
        )
        if (value != null) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge,
                color = valueColor,
                textAlign = TextAlign.End,
            )
        }
        trailing()
    }
}

/** Fila con interruptor: toda la fila se pulsa. */
@Composable
internal fun IosSwitchRow(
    title: String,
    checked: Boolean,
    onClick: () -> Unit,
    stateText: String,
) {
    IosRow(
        title = title,
        role = Role.Switch,
        onClick = onClick,
        modifier = Modifier.semantics {
            toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
        },
    ) {
        IosSwitch(checked, stateText)
    }
}

@Composable
private fun IosSwitch(checked: Boolean, stateText: String) {
    val track by animateColorAsState(
        targetValue = if (checked) AirPodsColors.Green else AirPodsColors.SwitchOff,
        label = "switchTrack",
    )
    val thumb by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 500f),
        label = "switchThumb",
    )
    Box(
        modifier = Modifier
            .size(width = 51.dp, height = 31.dp)
            .clip(CircleShape)
            .background(track)
            .semantics { stateDescription = stateText },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset { IntOffset(thumb.roundToPx(), 0) }
                .size(27.dp)
                .clip(CircleShape)
                .background(AirPodsColors.TextPrimary),
        )
    }
}

/** Botón cápsula propio (sin onda). */
@Composable
internal fun IosButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val container = if (filled && enabled) AirPodsColors.Blue else AirPodsColors.CardSecondary
    val content = when {
        !enabled -> AirPodsColors.TextSecondary
        filled -> AirPodsColors.TextPrimary
        else -> AirPodsColors.Blue
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .iosClickable(style = PressStyle.Button, enabled = enabled, role = Role.Button, onClick = onClick)
            .clip(CircleShape)
            .background(container)
            .defaultMinSize(minHeight = 50.dp)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(16.dp),
                strokeWidth = 2.dp,
                color = content,
            )
            Box(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = content,
            textAlign = TextAlign.Center,
        )
    }
}
