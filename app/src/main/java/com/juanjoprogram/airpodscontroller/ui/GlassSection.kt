package com.juanjoprogram.airpodscontroller.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juanjoprogram.airpodscontroller.R

/** Nivel del cristal de la barra. Antes de Android 12 la barra es lisa y no hay nada que ajustar. */
@Composable
internal fun GlassSection(modifier: Modifier = Modifier) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val settings = LocalContext.current.glassSettings
    val clarity by settings.clarity.collectAsStateWithLifecycle()

    Column(modifier) {
        SectionTitle(stringResource(R.string.glass_title))
        IosGroup {
            val title = stringResource(R.string.glass_level)
            val name = stringResource(
                when {
                    clarity < 34 -> R.string.glass_opaque
                    clarity < 67 -> R.string.glass_balanced
                    else -> R.string.glass_clear
                },
            )
            val value = stringResource(R.string.glass_value, name, clarity)
            IosRow(title = title, value = value)
            PercentSlider(
                percent = clarity,
                label = title,
                valueText = value,
                onDrag = settings::preview,
                onSelect = settings::set,
                onCancel = settings::restore,
                modifier = Modifier.padding(horizontal = 18.dp),
                range = 0..100,
                step = 1,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                listOf(R.string.glass_min, R.string.glass_max).forEach {
                    Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = AirPodsColors.TextSecondary)
                }
            }
        }
        SectionFooter(stringResource(R.string.glass_explanation))
    }
}
