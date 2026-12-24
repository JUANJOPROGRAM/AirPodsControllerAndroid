package com.juanjoprogram.airpodscontroller.ui

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.airPodsRepository
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.scene.AirPodsScene
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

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

/** Posición de la hoja en píxeles (0 = abierta), con sus muelles. */
private class SheetMotion(private val scope: CoroutineScope, private val hidden: Float) {
    var offset by mutableFloatStateOf(hidden)
        private set
    var height = 0
    private var job: Job? = null
    private var closing = false

    /** Cuánto se ve la hoja, de 0 a 1. */
    val visibility: Float
        get() = if (height > 0) (1f - offset / height).coerceIn(0f, 1f) else 0f

    fun open() {
        closing = false
        // Que la entrada empiece justo bajo la hoja, no al fondo de la pantalla.
        if (height > 0) offset = offset.coerceAtMost(height * 1.15f)
        settle(0f, 0f, stiffness = 280f, damping = 0.86f)
    }

    fun close(velocity: Float = 0f, onClosed: () -> Unit) {
        if (closing) return
        closing = true
        val target = if (height > 0) height * 1.15f else hidden
        settle(target, velocity, stiffness = 420f, damping = 1f, onClosed)
    }

    /** Devuelve la parte del arrastre que mueve la hoja. */
    fun drag(delta: Float): Float {
        if (closing) return 0f
        val next = (offset + delta).coerceAtLeast(0f)
        val used = next - offset
        if (used != 0f) {
            job?.cancel()
            offset = next
        }
        return used
    }

    /** Al soltar: cierra si se ha bajado bastante o con impulso. */
    fun release(velocity: Float, onClosed: () -> Unit) {
        if (offset > height * 0.3f || velocity > 1200f) close(velocity, onClosed) else open()
    }

    private fun settle(
        target: Float,
        velocity: Float,
        stiffness: Float,
        damping: Float,
        onEnd: () -> Unit = {},
    ) {
        job?.cancel()
        job = scope.launch {
            animate(
                initialValue = offset,
                targetValue = target,
                initialVelocity = velocity,
                animationSpec = spring(dampingRatio = damping, stiffness = stiffness, visibilityThreshold = 1f),
            ) { value, _ -> offset = value }
            onEnd()
        }
    }
}

@Composable
internal fun PopupScreen(
    state: AirPodsUiState,
    openRequest: Int,
    window: Window,
    onClosed: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val windowHeight = LocalWindowInfo.current.containerSize.height
    val fallbackHeight = with(LocalDensity.current) { 900.dp.toPx() }
    val motion = remember {
        SheetMotion(scope, if (windowHeight > 0) windowHeight.toFloat() else fallbackHeight)
    }
    val close = { motion.close(onClosed = onClosed) }
    val dragToClose = remember(motion, onClosed) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Al volver hacia arriba se recoloca la hoja antes de desplazar el contenido.
                if (source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
                return Offset(0f, motion.drag(available.y))
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                return Offset(0f, motion.drag(available.y))
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (motion.offset <= 0f) return Velocity.Zero
                motion.release(available.y, onClosed)
                return available
            }
        }
    }

    LaunchedEffect(openRequest) {
        // Un fotograma para que la hoja ya esté medida.
        withFrameNanos { }
        motion.open()
    }
    // El oscurecido del fondo acompaña a la hoja.
    LaunchedEffect(window) {
        snapshotFlow { motion.visibility }.collect { window.setDimAmount(DIM * it) }
    }
    BackHandler { close() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { close() } }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .onSizeChanged { motion.height = it.height }
                .graphicsLayer { translationY = motion.offset }
                // Los toques dentro de la hoja no la cierran.
                .pointerInput(Unit) { detectTapGestures { } }
                .nestedScroll(dragToClose),
            shape = RoundedCornerShape(42.dp),
            color = AirPodsColors.Card,
        ) {
            PopupContent(state, openRequest, close, onClosed)
        }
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

private const val DIM = 0.6f
