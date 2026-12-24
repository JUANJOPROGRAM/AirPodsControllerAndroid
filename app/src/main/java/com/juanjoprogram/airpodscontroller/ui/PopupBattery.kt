package com.juanjoprogram.airpodscontroller.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.protocol.BatteryState
import com.juanjoprogram.airpodscontroller.protocol.BudBattery
import com.juanjoprogram.airpodscontroller.protocol.ChargeStatus

/** Batería como en la hoja de iOS: porcentaje y pila. Lo que no se conoce no se muestra. */
@Composable
internal fun PopupBattery(battery: BatteryState, modifier: Modifier = Modifier) {
    Row(
        // Alto reservado: la hoja no cambia de tamaño cuando llegan los datos.
        modifier = modifier.fillMaxWidth().heightIn(min = 24.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Level(battery.left, stringResource(R.string.battery_left), stringResource(R.string.battery_badge_left))
        Level(battery.right, stringResource(R.string.battery_right), stringResource(R.string.battery_badge_right))
        Level(battery.caseBattery, stringResource(R.string.battery_case), badge = null)
    }
}

@Composable
private fun Level(bud: BudBattery?, label: String, badge: String?) {
    val level = visibleBatteryLevel(bud) ?: return
    val charging = bud?.status == ChargeStatus.CHARGING
    val percent = stringResource(R.string.battery_percent, level)
    val description = stringResource(
        if (charging) R.string.battery_cd_charging else R.string.battery_cd, label, percent,
    )
    Row(
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (badge != null) {
            Text(badge, style = MaterialTheme.typography.bodyMedium, color = AirPodsColors.TextSecondary)
        }
        Text(
            text = percent,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = AirPodsColors.TextPrimary,
            maxLines = 1,
            softWrap = false,
        )
        BatteryGlyph(level, charging)
    }
}

@Composable
private fun BatteryGlyph(level: Int, charging: Boolean) {
    val fill = when {
        charging -> AirPodsColors.Green
        level <= 20 -> AirPodsColors.Red
        else -> AirPodsColors.TextPrimary
    }
    Canvas(Modifier.size(width = 27.dp, height = 13.dp)) {
        val line = 1.dp.toPx()
        val body = Size(size.width - 3.dp.toPx(), size.height)
        val outline = AirPodsColors.TextPrimary.copy(alpha = 0.4f)
        drawRoundRect(
            color = outline,
            topLeft = Offset(line / 2, line / 2),
            size = Size(body.width - line, body.height - line),
            cornerRadius = CornerRadius(4.dp.toPx()),
            style = Stroke(line),
        )
        // Borne de la pila.
        drawArc(
            color = outline,
            startAngle = -90f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(body.width - 0.5.dp.toPx(), size.height / 2 - 2.dp.toPx()),
            size = Size(3.dp.toPx(), 4.dp.toPx()),
        )
        val inset = 2.dp.toPx()
        drawRoundRect(
            color = fill,
            topLeft = Offset(inset, inset),
            size = Size((body.width - 2 * inset) * level.coerceIn(6, 100) / 100f, body.height - 2 * inset),
            cornerRadius = CornerRadius(2.5.dp.toPx()),
        )
        if (charging) {
            val x = body.width / 2
            val y = size.height / 2
            val u = 1.dp.toPx()
            val bolt = Path().apply {
                moveTo(x + 1f * u, y - 5f * u)
                lineTo(x - 3.2f * u, y + 0.8f * u)
                lineTo(x - 0.3f * u, y + 0.8f * u)
                lineTo(x - 1f * u, y + 5f * u)
                lineTo(x + 3.2f * u, y - 0.8f * u)
                lineTo(x + 0.3f * u, y - 0.8f * u)
                close()
            }
            drawPath(bolt, AirPodsColors.TextPrimary)
        }
    }
}
