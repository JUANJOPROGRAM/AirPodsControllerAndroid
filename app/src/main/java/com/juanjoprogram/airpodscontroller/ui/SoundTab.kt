package com.juanjoprogram.airpodscontroller.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState

/** Sonido: volumen, ecualizador y cuidado de la audición. */
@Composable
internal fun SoundTab(state: AirPodsUiState, contentPadding: PaddingValues) {
    TabPage(stringResource(R.string.tab_sound), contentPadding) {
        HearingSection(Modifier.padding(top = SECTION_SPACING))
    }
}
