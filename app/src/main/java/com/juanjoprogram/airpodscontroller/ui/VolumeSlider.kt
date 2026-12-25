package com.juanjoprogram.airpodscontroller.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import com.juanjoprogram.airpodscontroller.R

/** Volumen multimedia: parte llena (0 a 1), número de pasos y cómo cambiarlo. */
internal class MediaVolume(val fraction: Float, val steps: Int, val set: (Float) -> Unit)

private const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"

/** Lee el volumen multimedia y sigue los cambios de fuera mientras se ve. */
@Composable
internal fun rememberMediaVolume(): MediaVolume {
    val context = LocalContext.current
    val audio = remember(context) { context.getSystemService(AudioManager::class.java) }
    val min = remember(audio) { audio.getStreamMinVolume(AudioManager.STREAM_MUSIC) }
    val max = remember(audio) { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }
    var index by remember { mutableStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC)) }

    LifecycleStartEffect(audio) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                index = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            }
        }
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(VOLUME_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        index = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        onStopOrDispose { context.unregisterReceiver(receiver) }
    }

    return MediaVolume(volumeFraction(index, min, max), max - min) { fraction ->
        val wanted = volumeIndex(fraction, min, max)
        if (wanted != audio.getStreamVolume(AudioManager.STREAM_MUSIC)) {
            try {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, wanted, 0)
            } catch (_: SecurityException) {
                // Con «No molestar» el sistema puede negar el cambio.
            }
        }
        index = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
    }
}

/** Cápsula gruesa de iOS: se arrastra en horizontal o se toca. El arrastre vertical queda para la hoja. */
@Composable
internal fun VolumeSlider(volume: MediaVolume, modifier: Modifier = Modifier) {
    CapsuleSlider(
        fraction = volume.fraction,
        steps = volume.steps,
        label = stringResource(R.string.control_volume),
        onChange = volume.set,
        modifier = modifier,
    )
}

/** La cápsula del volumen, para cualquier valor de 0 a 1. */
@Composable
internal fun CapsuleSlider(
    fraction: Float,
    steps: Int,
    label: String,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val latest by rememberUpdatedState(onChange)
    // Mientras se arrastra manda el dedo, no el paso que devuelve el sistema.
    var dragged by remember { mutableStateOf<Float?>(null) }
    val settled by animateFloatAsState(fraction, label = "volume")
    var width by remember { mutableFloatStateOf(0f) }
    val iconColor by animateColorAsState(
        targetValue = if ((dragged ?: fraction) > 0.13f) AirPodsColors.Separator else AirPodsColors.TextPrimary,
        label = "volumeIcon",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(CircleShape)
            .background(AirPodsColors.SwitchOff)
            .drawBehind {
                width = size.width
                val filled = size.width * (dragged ?: settled)
                drawRect(
                    color = AirPodsColors.TextPrimary,
                    topLeft = Offset(if (rtl) size.width - filled else 0f, 0f),
                    size = Size(filled, size.height),
                )
            }
            .pointerInput(rtl) {
                detectTapGestures { latest(sliderFraction(it.x, size.width.toFloat(), rtl)) }
            }
            .pointerInput(rtl) {
                fun follow(x: Float) {
                    val value = sliderFraction(x, size.width.toFloat(), rtl)
                    dragged = value
                    latest(value)
                }
                detectHorizontalDragGestures(
                    onDragStart = { follow(it.x) },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        follow(change.position.x)
                    },
                    onDragEnd = { dragged = null },
                    onDragCancel = { dragged = null },
                )
            }
            .semantics {
                contentDescription = label
                progressBarRangeInfo =
                    ProgressBarRangeInfo(fraction, 0f..1f, (steps - 1).coerceAtLeast(0))
                setProgress {
                    latest(it)
                    true
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_volume),
            contentDescription = null,
            modifier = Modifier
                .padding(start = 18.dp)
                .size(26.dp),
            tint = iconColor,
        )
    }
}
