package com.juanjoprogram.airpodscontroller.ui

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.airPodsRepository
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState

class PopupActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            AirPodsTheme {
                val context = LocalContext.current
                val state by airPodsRepository.state.collectAsStateWithLifecycle()
                val outside = remember { MutableInteractionSource() }
                val inside = remember { MutableInteractionSource() }
                var visible by remember { mutableStateOf(false) }

                LaunchedEffect(Unit) {
                    visible = true
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(outside, indication = null) { finish() }
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    AnimatedVisibility(
                        visible = visible,
                        enter = slideInVertically(
                            animationSpec = tween(durationMillis = 300),
                            initialOffsetY = { it },
                        ),
                        exit = slideOutVertically(
                            animationSpec = tween(durationMillis = 200),
                            targetOffsetY = { it },
                        ),
                    ) {
                        Surface(
                            modifier = Modifier
                                .widthIn(max = 420.dp)
                                .fillMaxWidth()
                                .clickable(inside, indication = null) {},
                            shape = RoundedCornerShape(36.dp),
                            color = AirPodsColors.Card,
                        ) {
                            Column(
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 24.dp, vertical = 22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                Text(
                                    text = state.deviceName ?: stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = AirPodsColors.TextPrimary,
                                    textAlign = TextAlign.Center,
                                )

                                val error = state.connection as? ConnectionState.Error
                                if (error != null) {
                                    Text(
                                        text = error.mensaje,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AirPodsColors.Red,
                                        textAlign = TextAlign.Center,
                                    )
                                }

                                AirPodsIllustration(iconSize = 36.dp)

                                BatteryRow(battery = state.battery)

                                ModeSelector(
                                    currentMode = state.currentMode,
                                    pendingMode = state.pendingMode,
                                    unconfirmedMode = state.unconfirmedMode,
                                    enabled = state.connection == ConnectionState.Conectado,
                                    onSelectMode = { airPodsRepository.setMode(it) },
                                )

                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Button(
                                        onClick = { finish() },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp),
                                        shape = RoundedCornerShape(16.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = AirPodsColors.Blue,
                                            contentColor = AirPodsColors.TextPrimary,
                                        ),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.popup_done),
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }

                                    TextButton(
                                        onClick = {
                                            context.safeStartActivity(
                                                Intent(context, MainActivity::class.java)
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                            )
                                            finish()
                                        },
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                        colors = ButtonDefaults.textButtonColors(
                                            contentColor = AirPodsColors.Blue,
                                        ),
                                    ) {
                                        Text(text = stringResource(R.string.popup_open_app))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
