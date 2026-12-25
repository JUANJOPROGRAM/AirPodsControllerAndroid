package com.juanjoprogram.airpodscontroller.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.audio.SoundMath
import java.text.DecimalFormat
import kotlin.math.abs

private val CHART_HEIGHT = 230.dp
private val PLOT_TOP = 30.dp // sitio para el valor flotante
private val PLOT_BOTTOM = 30.dp // sitio para las frecuencias
private val AXIS = 26.dp // sitio para los dB
private val TOUCH_REACH = 32.dp
private const val DOUBLE_TAP_MS = 300L

/** Nombres cortos bajo el gráfico. */
private val SHORT_NAMES = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

/** «+3», «-1,5» o «0». */
internal fun gainText(gain: Float): String =
    (if (gain > 0f) "+" else "") + DecimalFormat("0.#").format(gain.toDouble())

/** true si al pasar de [old] a [new] se llega a 0 o se cruza. */
internal fun crossesZero(old: Float, new: Float): Boolean = old != new && (new == 0f || old * new < 0f)

/** Curva del ecualizador con 10 puntos que se arrastran en vertical. */
@Composable
internal fun EqualizerChart(
    gains: List<Float>,
    enabled: Boolean,
    onBand: (Int, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = rememberReduceMotion()
    val haptics = LocalHapticFeedback.current
    val measurer = rememberTextMeasurer()
    val latestGains by rememberUpdatedState(gains)
    val latestOnBand by rememberUpdatedState(onBand)
    var dragging by remember { mutableIntStateOf(-1) }

    // Bajo el dedo sigue al instante; al cambiar de preajuste se mueve con muelle.
    val shown = gains.mapIndexed { band, gain ->
        key(band) {
            animateFloatAsState(
                targetValue = gain,
                animationSpec = if (reduceMotion || dragging == band) snap() else spring(0.7f, 260f),
                label = "banda",
            )
        }
    }
    val labelStyle = MaterialTheme.typography.labelSmall.copy(
        color = AirPodsColors.TextSecondary,
        fontSize = 11.sp,
    )
    val valueStyle = labelStyle.copy(color = AirPodsColors.TextPrimary, fontSize = 13.sp)
    val floating = if (dragging >= 0) stringResource(R.string.sound_db, gainText(gains[dragging])) else null

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(CHART_HEIGHT)
            .alpha(if (enabled) 1f else 0.4f)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                var lastTapBand = -1
                var lastTapTime = 0L
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val axis = AXIS.toPx()
                    val column = (size.width - axis) / SoundMath.BANDS.size
                    val band = ((down.position.x - axis) / column).toInt().coerceIn(SoundMath.BANDS.indices)
                    val top = PLOT_TOP.toPx()
                    val half = (size.height - top - PLOT_BOTTOM.toPx()) / 2
                    val start = latestGains[band]
                    val pointY = top + half - start / SoundMath.MAX_GAIN * half
                    // Lejos del punto no se reclama el gesto: la página se desplaza.
                    if (abs(down.position.y - pointY) > TOUCH_REACH.toPx()) return@awaitEachGesture
                    down.consume()
                    var moved = false
                    var value = start
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            if (!moved) {
                                if (band == lastTapBand && change.uptimeMillis - lastTapTime < DOUBLE_TAP_MS) {
                                    if (crossesZero(value, 0f)) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    latestOnBand(band, 0f)
                                    lastTapBand = -1
                                } else {
                                    lastTapBand = band
                                    lastTapTime = change.uptimeMillis
                                }
                            }
                            break
                        }
                        change.consume()
                        val distance = change.position.y - down.position.y
                        if (!moved && abs(distance) < viewConfiguration.touchSlop / 3) continue
                        moved = true
                        dragging = band
                        val next = SoundMath.sanitizeGain(start - distance / half * SoundMath.MAX_GAIN)
                        if (next != value) {
                            if (crossesZero(value, next)) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            value = next
                            latestOnBand(band, next)
                        }
                    }
                    dragging = -1
                }
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val axis = AXIS.toPx()
            val column = (size.width - axis) / SoundMath.BANDS.size
            val top = PLOT_TOP.toPx()
            val bottom = size.height - PLOT_BOTTOM.toPx()
            val half = (bottom - top) / 2
            val middle = top + half
            fun y(gain: Float) = (middle - gain / SoundMath.MAX_GAIN * half).coerceIn(top, bottom)

            listOf(12f, 6f, 0f, -6f, -12f).forEach { level ->
                drawLine(
                    color = if (level == 0f) AirPodsColors.Chevron else AirPodsColors.Separator,
                    start = Offset(axis, y(level)),
                    end = Offset(size.width, y(level)),
                    strokeWidth = 1.dp.toPx(),
                )
                val name = measurer.measure(gainText(level), labelStyle)
                drawText(name, topLeft = Offset(axis - 5.dp.toPx() - name.size.width, y(level) - name.size.height / 2))
            }

            val points = shown.mapIndexed { band, gain -> Offset(axis + column * (band + 0.5f), y(gain.value)) }
            val curve = spline(points, top, bottom)
            val area = Path().apply {
                addPath(curve)
                lineTo(points.last().x, bottom)
                lineTo(points.first().x, bottom)
                close()
            }
            drawPath(
                area,
                Brush.verticalGradient(
                    listOf(AirPodsColors.Blue.copy(alpha = 0.45f), AirPodsColors.Blue.copy(alpha = 0.02f)),
                    startY = top,
                    endY = bottom,
                ),
            )
            drawPath(curve, AirPodsColors.Blue, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))

            points.forEachIndexed { band, point ->
                drawCircle(AirPodsColors.TextPrimary, (if (band == dragging) 10 else 7).dp.toPx(), point)
                val name = measurer.measure(SHORT_NAMES[band], labelStyle)
                drawText(name, topLeft = Offset(point.x - name.size.width / 2, bottom + 10.dp.toPx()))
            }

            if (floating != null && dragging >= 0) {
                val text = measurer.measure(floating, valueStyle)
                val width = text.size.width + 16.dp.toPx()
                val height = text.size.height + 6.dp.toPx()
                val point = points[dragging]
                val left = (point.x - width / 2).coerceIn(0f, size.width - width)
                val boxTop = (point.y - height - 16.dp.toPx()).coerceAtLeast(0f)
                drawRoundRect(
                    AirPodsColors.Chevron,
                    Offset(left, boxTop),
                    Size(width, height),
                    CornerRadius(height / 2),
                )
                drawText(text, topLeft = Offset(left + 8.dp.toPx(), boxTop + 3.dp.toPx()))
            }
        }

        // Una franja invisible por banda para TalkBack; no recibe toques.
        Row(
            Modifier
                .matchParentSize()
                .padding(start = AXIS),
        ) {
            gains.forEachIndexed { band, gain ->
                val hz = SoundMath.BANDS[band].toInt()
                val frequency = if (hz >= 1_000) {
                    stringResource(R.string.sound_khz, (hz / 1_000).toString())
                } else {
                    stringResource(R.string.sound_hz, hz.toString())
                }
                val description = stringResource(
                    R.string.sound_band, frequency, stringResource(R.string.sound_db, gainText(gain)),
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics {
                            contentDescription = description
                            progressBarRangeInfo = ProgressBarRangeInfo(
                                current = gain,
                                range = -SoundMath.MAX_GAIN..SoundMath.MAX_GAIN,
                                steps = (2 * SoundMath.MAX_GAIN / SoundMath.GAIN_STEP).toInt() - 1,
                            )
                            if (enabled) {
                                setProgress {
                                    latestOnBand(band, SoundMath.sanitizeGain(it))
                                    true
                                }
                            } else {
                                disabled()
                            }
                        },
                )
            }
        }
    }
}

/** Curva suave (Catmull-Rom) que pasa por todos los puntos sin salirse del gráfico. */
private fun spline(points: List<Offset>, top: Float, bottom: Float) = Path().apply {
    moveTo(points.first().x, points.first().y)
    for (i in 0 until points.lastIndex) {
        val previous = points[(i - 1).coerceAtLeast(0)]
        val from = points[i]
        val to = points[i + 1]
        val next = points[(i + 2).coerceAtMost(points.lastIndex)]
        cubicTo(
            from.x + (to.x - previous.x) / 6,
            (from.y + (to.y - previous.y) / 6).coerceIn(top, bottom),
            to.x - (next.x - from.x) / 6,
            (to.y - (next.y - from.y) / 6).coerceIn(top, bottom),
            to.x,
            to.y,
        )
    }
}
