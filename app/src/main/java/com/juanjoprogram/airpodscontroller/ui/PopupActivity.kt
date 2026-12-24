package com.juanjoprogram.airpodscontroller.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.airPodsRepository

/** Ventana provisional que aparece al conectar. Se cierra al tocar fuera. */
class PopupActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                val context = LocalContext.current
                val state by airPodsRepository.state.collectAsStateWithLifecycle()
                val outside = remember { MutableInteractionSource() }
                val inside = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(outside, indication = null) { finish() }
                        .safeDrawingPadding()
                        .padding(24.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Surface(
                        modifier = Modifier.clickable(inside, indication = null) {},
                        shape = MaterialTheme.shapes.extraLarge,
                        tonalElevation = 6.dp,
                        shadowElevation = 6.dp,
                    ) {
                        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(state.deviceName ?: stringResource(R.string.app_name))
                            Text(connectionText(context, state.connection))
                            Text(modeText(context, state))
                        }
                    }
                }
            }
        }
    }
}
