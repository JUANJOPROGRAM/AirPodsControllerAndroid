package com.juanjoprogram.airpodscontroller.ui

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.airPodsRepository
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.scene.AirPodsScene
import kotlinx.coroutines.delay

class PopupActivity : ComponentActivity() {
    /** Cambia cada vez que se pide la ventana de nuevo estando ya abierta. */
    private var openRequest by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            AirPodsTheme {
                val state by airPodsRepository.state.collectAsStateWithLifecycle()
                PopupScreen(state, openRequest, window, onClosed = ::finish)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openRequest++
    }
}

/** Tiempo para ver cómo se cierra el estuche antes de bajar la hoja. */
private const val CLOSE_AFTER_DISCONNECT_MS = 1_700L

@Composable
internal fun PopupScreen(
    state: AirPodsUiState,
    openRequest: Int,
    window: Window,
    onClosed: () -> Unit,
) {
    SheetScreen(openRequest, window, onClosed) { close ->
        val gone = when (state.connection) {
            ConnectionState.Desconectado, ConnectionState.BluetoothApagado, ConnectionState.SinDispositivo -> true
            else -> false
        }
        // Al cerrar el estuche los audífonos se desconectan: la hoja se va sola.
        LaunchedEffect(gone, openRequest) {
            if (gone) {
                delay(CLOSE_AFTER_DISCONNECT_MS)
                close()
            }
        }
        PopupContent(state, openRequest, close, onClosed)
    }
}

/** Como la hoja del iPhone: nombre, ✕, el modelo 3D y la batería. Al tocarla se abre la app. */
@Composable
private fun PopupContent(
    state: AirPodsUiState,
    openRequest: Int,
    onClose: () -> Unit,
    onOpenedApp: () -> Unit,
) {
    val context = LocalContext.current
    val openApp = {
        context.safeStartActivity(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        onOpenedApp()
    }
    val openLabel = stringResource(R.string.popup_open_app)

    Box(
        modifier = Modifier
            .pointerInput(Unit) { detectTapGestures { openApp() } }
            .semantics { onClick(openLabel) { openApp(); true } },
    ) {
        Column(
            modifier = Modifier
                // Sin efecto de estiramiento: el arrastre sobrante baja la hoja.
                .verticalScroll(rememberScrollState(), overscrollEffect = null)
                .padding(top = 30.dp, bottom = 34.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = state.deviceName ?: stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 28.sp, lineHeight = 34.sp),
                fontWeight = FontWeight.SemiBold,
                color = AirPodsColors.TextPrimary,
                textAlign = TextAlign.Center,
                // Deja libre la esquina de la ✕.
                modifier = Modifier.padding(horizontal = 56.dp),
            )

            val error = state.connection as? ConnectionState.Error
            if (error != null) {
                Text(
                    text = error.mensaje,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AirPodsColors.TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 6.dp),
                )
            }

            // Cada conexión repite la entrada: estuche cerrado, se abre y salen los audífonos.
            key(openRequest) {
                AirPodsScene(
                    placement = state.podPlacement(),
                    modifier = Modifier
                        .padding(top = 14.dp, bottom = 10.dp)
                        .fillMaxWidth()
                        .aspectRatio(1.55f),
                )
            }

            PopupBattery(state.battery, Modifier.padding(horizontal = 16.dp))
        }

        CloseButton(onClose, Modifier.align(Alignment.TopEnd).padding(8.dp))
    }
}

/** ✕ redonda de iOS: 30 dp a la vista, 48 dp para el dedo. */
@Composable
private fun CloseButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.popup_close)
    Box(
        modifier = modifier
            .size(48.dp)
            .iosClickable(style = PressStyle.Button, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(30.dp)) {
            drawCircle(AirPodsColors.SwitchOff)
            val arm = 5.dp.toPx()
            val stroke = 2.2.dp.toPx()
            drawLine(AirPodsColors.TextSecondary, center - Offset(arm, arm), center + Offset(arm, arm), stroke, StrokeCap.Round)
            drawLine(AirPodsColors.TextSecondary, center - Offset(arm, -arm), center + Offset(arm, -arm), stroke, StrokeCap.Round)
        }
    }
}
