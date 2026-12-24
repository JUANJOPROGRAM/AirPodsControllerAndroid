package com.juanjoprogram.airpodscontroller.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.juanjoprogram.airpodscontroller.scene.AirPodsScene
import com.juanjoprogram.airpodscontroller.scene.PodPlacement

/** Cabecera a todo el ancho con el estuche y los audífonos en 3D. */
@Composable
internal fun HeaderVisual(placement: PodPlacement, modifier: Modifier = Modifier) {
    AirPodsScene(
        placement = placement,
        modifier = modifier
            .fillMaxWidth()
            .height(220.dp),
        intro = false,
    )
}
