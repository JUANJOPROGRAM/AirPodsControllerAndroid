package com.juanjoprogram.airpodscontroller.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState

/** Buscar: última ubicación conocida de los audífonos y cercanía. */
@Composable
internal fun FindTab(state: AirPodsUiState, contentPadding: PaddingValues) {
    TabPage(stringResource(R.string.tab_find), contentPadding) {}
}
