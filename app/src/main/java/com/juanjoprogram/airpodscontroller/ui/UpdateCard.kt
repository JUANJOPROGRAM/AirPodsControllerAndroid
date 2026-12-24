package com.juanjoprogram.airpodscontroller.ui

import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.update.UpdateRetry
import com.juanjoprogram.airpodscontroller.update.UpdateState
import com.juanjoprogram.airpodscontroller.update.updateManager
import kotlin.math.roundToInt

private const val NOTES_MAX_LINES = 6

@Composable
fun UpdateCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val manager = context.updateManager
    val state by manager.state.collectAsStateWithLifecycle()

    AirPodsCard(modifier = modifier.animateContentSize()) {
        Text(
            text = stringResource(R.string.update_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = AirPodsColors.TextPrimary,
        )
        SecondaryText(stringResource(R.string.update_installed_version, manager.installedVersion))

        when (val current = state) {
            UpdateState.Idle -> CheckButton(manager::check)

            UpdateState.Checking -> Row(
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spinner()
                Spacer(Modifier.width(10.dp))
                SecondaryText(stringResource(R.string.update_checking))
            }

            is UpdateState.UpToDate -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(color = AirPodsColors.Green)
                    Spacer(Modifier.width(8.dp))
                    SecondaryText(stringResource(R.string.update_up_to_date))
                }
                CheckButton(manager::check)
            }

            is UpdateState.Available -> {
                Headline(stringResource(R.string.update_available, current.version))
                if (current.notes.isNotEmpty()) Notes(current.notes)
                if (current.sizeBytes > 0) {
                    SecondaryText(
                        stringResource(
                            R.string.update_size,
                            Formatter.formatShortFileSize(context, current.sizeBytes),
                        ),
                    )
                }
                val manualUrl = current.manualUrl
                if (manualUrl == null) {
                    UpdateButton(stringResource(R.string.update_download), manager::downloadAndInstall)
                } else {
                    SecondaryText(stringResource(R.string.update_manual_explanation))
                    UpdateButton(stringResource(R.string.update_open_page), { context.openPage(manualUrl) })
                }
            }

            is UpdateState.Downloading -> {
                Headline(stringResource(R.string.update_downloading, current.version))
                ProgressBar(current.progress)
                SecondaryText(
                    stringResource(R.string.update_percent, (current.progress * 100).roundToInt()),
                )
                CancelButton(manager::cancel)
            }

            is UpdateState.ReadyToInstall -> {
                Headline(stringResource(R.string.update_ready, current.version))
                UpdateButton(stringResource(R.string.update_install), manager::downloadAndInstall)
                CancelButton(manager::cancel)
            }

            is UpdateState.NeedsPermission -> {
                Headline(stringResource(R.string.update_ready, current.version))
                SecondaryText(stringResource(R.string.update_permission_explanation))
                UpdateButton(stringResource(R.string.update_allow), manager::downloadAndInstall)
                CancelButton(manager::cancel)
            }

            is UpdateState.Installing -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spinner()
                    Spacer(Modifier.width(10.dp))
                    Headline(stringResource(R.string.update_installing, current.version))
                }
                CancelButton(manager::cancel)
            }

            is UpdateState.Failed -> {
                Text(
                    text = current.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AirPodsColors.Red,
                )
                UpdateButton(
                    stringResource(R.string.update_retry),
                    if (current.retry == UpdateRetry.CHECK) manager::check else manager::downloadAndInstall,
                )
            }
        }
    }
}

@Composable
private fun Notes(notes: String) {
    var expanded by rememberSaveable(notes) { mutableStateOf(false) }
    var overflows by rememberSaveable(notes) { mutableStateOf(false) }

    Text(
        text = notes,
        style = MaterialTheme.typography.bodyMedium,
        color = AirPodsColors.TextSecondary,
        maxLines = if (expanded) Int.MAX_VALUE else NOTES_MAX_LINES,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
    )
    if (overflows) {
        Box(
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { expanded = !expanded },
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = stringResource(if (expanded) R.string.update_notes_less else R.string.update_notes_more),
                style = MaterialTheme.typography.bodyMedium,
                color = AirPodsColors.Blue,
            )
        }
    }
}

@Composable
private fun ProgressBar(progress: Float) {
    val animated by animateFloatAsState(targetValue = progress, label = "updateProgress")
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(CircleShape)
            .background(AirPodsColors.CardSecondary)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animated.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(AirPodsColors.Blue),
        )
    }
}

@Composable
private fun Headline(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Medium,
        color = AirPodsColors.TextPrimary,
    )
}

@Composable
private fun SecondaryText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = AirPodsColors.TextSecondary,
    )
}

@Composable
private fun Spinner() {
    CircularProgressIndicator(
        modifier = Modifier.size(18.dp),
        strokeWidth = 2.dp,
        color = AirPodsColors.TextSecondary,
    )
}

@Composable
private fun CheckButton(onClick: () -> Unit) {
    UpdateButton(stringResource(R.string.update_check), onClick, secondary = true)
}

@Composable
private fun CancelButton(onClick: () -> Unit) {
    UpdateButton(stringResource(R.string.update_cancel), onClick, secondary = true)
}

@Composable
private fun UpdateButton(text: String, onClick: () -> Unit, secondary: Boolean = false) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (secondary) AirPodsColors.CardSecondary else AirPodsColors.Blue,
            contentColor = if (secondary) AirPodsColors.Blue else AirPodsColors.TextPrimary,
        ),
    ) {
        Text(text = text, fontWeight = FontWeight.SemiBold)
    }
}

private fun Context.openPage(url: String) {
    // Sin navegador no hay nada que abrir.
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
}
