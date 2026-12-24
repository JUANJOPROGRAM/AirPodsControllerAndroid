package com.juanjoprogram.airpodscontroller.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Hueco de la cabecera a todo el ancho; aquí irá la escena 3D. */
@Composable
internal fun HeaderVisual(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(200.dp),
        contentAlignment = Alignment.Center,
    ) {
        AirPodsIllustration(iconSize = 84.dp)
    }
}
