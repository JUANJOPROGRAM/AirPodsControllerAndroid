package com.juanjoprogram.airpodscontroller.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.juanjoprogram.airpodscontroller.R
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Punto del mapa con su precisión en metros. */
internal data class MapPoint(val lat: Double, val lon: Double, val accuracyM: Float = 0f) {
    override fun toString() = "MapPoint"
}

private val MapBackground = Color(0xFF17191D)
private val MapGrid = Color(0xFF23262B)

// Invierte y gira el tono 180° (el agua sigue azul) y oscurece un poco.
private val DarkMap = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            // Claridad invertida y color apagado, para que destaquen los audífonos.
            0.02f, -0.75f, -0.15f, 0f, 246f,
            -0.38f, -0.35f, -0.15f, 0f, 247f,
            -0.38f, -0.75f, 0.25f, 0f, 251f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

/** Mapa que se arrastra y se amplía, con el marcador de los audífonos. */
@Composable
internal fun MapView(
    target: MapPoint,
    me: MapPoint?,
    @DrawableRes icon: Int,
    connected: Boolean,
    description: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    var camera by remember { mutableStateOf(MapCamera.at(target.lat, target.lon)) }
    var moved by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var revision by remember { mutableIntStateOf(0) }
    val active by rememberResumed()

    // Si llega una ubicación nueva y el usuario no ha movido el mapa, lo sigue.
    LaunchedEffect(target) {
        if (!moved) camera = MapCamera.at(target.lat, target.lon, camera.zoom)
    }

    LaunchedEffect(active, density) {
        if (!active) return@LaunchedEffect
        coroutineScope {
            val jobs = mutableMapOf<TileId, Job>()
            // Reintento suave por si vuelve la red.
            var retry by mutableIntStateOf(0)
            launch {
                while (true) {
                    delay(20_000)
                    retry++
                }
            }
            combine(
                snapshotFlow { visibleTiles(camera, size.width, size.height, density).map { it.id }.toSet() }
                    .distinctUntilChanged(),
                snapshotFlow { retry },
            ) { ids, _ -> ids }.collect { ids ->
                jobs.keys.filter { it !in ids }.forEach { jobs.remove(it)?.cancel() }
                ids.filter { MapTiles.cached(it) == null && jobs[it]?.isActive != true }.forEach { id ->
                    jobs[id] = launch {
                        if (MapTiles.load(context, id) != null) revision++
                    }
                }
            }
        }
    }

    val reduceMotion = rememberReduceMotion()
    val pulse: State<Float>? = if (connected && !reduceMotion && active) {
        rememberInfiniteTransition(label = "halo").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
            label = "pulse",
        )
    } else {
        null
    }
    val painter = painterResource(icon)
    val targetNow by rememberUpdatedState(target)

    Box(
        modifier = modifier
            .clipToBounds()
            .background(MapBackground),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size = it }
                .semantics { contentDescription = description }
                .pointerInput(density) {
                    var lastTapAt = 0L
                    var lastTap = Offset.Zero
                    awaitEachGesture {
                        // Se consume todo para que la página no se desplace con el mapa.
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        var travel = 0f
                        var fingers = 1
                        var upAt = down.uptimeMillis
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.count { it.pressed }
                            fingers = maxOf(fingers, pressed)
                            val pan = event.calculatePan()
                            val zoom = event.calculateZoom()
                            travel += abs(pan.x) + abs(pan.y)
                            if (travel > viewConfiguration.touchSlop || fingers > 1) {
                                val centroid = event.calculateCentroid()
                                var next = camera.panned(pan.x, pan.y, density)
                                if (zoom != 1f && centroid != Offset.Unspecified) {
                                    next = next.zoomed(
                                        zoom.toDouble(),
                                        centroid.x - this@pointerInput.size.width / 2f,
                                        centroid.y - this@pointerInput.size.height / 2f,
                                        density,
                                    )
                                }
                                camera = next
                                moved = true
                            }
                            event.changes.forEach { it.consume() }
                            upAt = event.changes.firstOrNull()?.uptimeMillis ?: upAt
                            if (pressed == 0) break
                        }
                        val tap = fingers == 1 && travel <= viewConfiguration.touchSlop &&
                            upAt - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis
                        if (!tap) {
                            lastTapAt = 0L
                        } else if (down.uptimeMillis - lastTapAt < viewConfiguration.doubleTapTimeoutMillis &&
                            (down.position - lastTap).getDistance() < 48.dp.toPx()
                        ) {
                            camera = camera.zoomed(
                                2.0,
                                down.position.x - this@pointerInput.size.width / 2f,
                                down.position.y - this@pointerInput.size.height / 2f,
                                density,
                            )
                            moved = true
                            lastTapAt = 0L
                        } else {
                            lastTapAt = upAt
                            lastTap = down.position
                        }
                    }
                },
        ) {
            // Leerlo hace que se vuelva a dibujar al llegar una tesela.
            revision
            val grid = 48.dp.toPx()
            var line = grid / 2
            while (line < maxOf(this.size.width, this.size.height)) {
                drawLine(MapGrid, Offset(line, 0f), Offset(line, this.size.height), 1.dp.toPx())
                drawLine(MapGrid, Offset(0f, line), Offset(this.size.width, line), 1.dp.toPx())
                line += grid
            }
            visibleTiles(camera, this.size.width.toInt(), this.size.height.toInt(), density).forEach { tile ->
                val image = MapTiles.cached(tile.id) ?: return@forEach
                // Bordes en píxeles enteros para que no queden rendijas.
                val left = floor(tile.left).toInt()
                val top = floor(tile.top).toInt()
                drawImage(
                    image = image,
                    dstOffset = IntOffset(left, top),
                    dstSize = IntSize(
                        ceil(tile.left + tile.size).toInt() - left,
                        ceil(tile.top + tile.size).toInt() - top,
                    ),
                    colorFilter = DarkMap,
                )
            }

            val world = camera.worldPixels(density)
            fun screen(point: MapPoint): Offset {
                var dx = lonToWorld(point.lon) - camera.x
                if (dx > 0.5) dx -= 1.0 else if (dx < -0.5) dx += 1.0
                return Offset(
                    (this.size.width / 2 + dx * world).toFloat(),
                    (this.size.height / 2 + (latToWorld(point.lat) - camera.y) * world).toFloat(),
                )
            }

            val point = targetNow
            val at = screen(point)
            val halo = (point.accuracyM / metersPerPixel(point.lat, camera.zoom, density)).toFloat()
                .coerceAtLeast(34.dp.toPx())
            drawCircle(AirPodsColors.Blue.copy(alpha = 0.16f), halo, at)
            drawCircle(AirPodsColors.Blue.copy(alpha = 0.45f), halo, at, style = Stroke(1.dp.toPx()))
            pulse?.value?.let {
                drawCircle(AirPodsColors.Blue.copy(alpha = 0.55f * (1f - it)), 22.dp.toPx() + 36.dp.toPx() * it, at)
            }
            me?.let {
                val own = screen(it)
                drawCircle(Color.White, 10.dp.toPx(), own)
                drawCircle(AirPodsColors.Blue, 7.dp.toPx(), own)
            }
            drawCircle(Color.Black.copy(alpha = 0.3f), 24.dp.toPx(), at + Offset(0f, 2.dp.toPx()))
            drawCircle(Color.White, 22.dp.toPx(), at)
            val side = 26.dp.toPx()
            translate(at.x - side / 2, at.y - side / 2) {
                with(painter) { draw(Size(side, side), colorFilter = ColorFilter.tint(Color.Black)) }
            }
        }

        Text(
            text = stringResource(R.string.find_map_credit),
            style = MaterialTheme.typography.labelSmall,
            color = AirPodsColors.TextSecondary,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, bottom = 10.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.6f))
                .padding(horizontal = 8.dp, vertical = 2.dp),
        )
        val recenter = stringResource(R.string.find_recenter)
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp)
                .size(48.dp)
                .iosClickable(style = PressStyle.Button, role = Role.Button) {
                    camera = MapCamera.at(targetNow.lat, targetNow.lon)
                    moved = false
                }
                .clip(CircleShape)
                .background(AirPodsColors.Card.copy(alpha = 0.92f))
                .semantics { contentDescription = recenter },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_tab_find),
                contentDescription = null,
                tint = AirPodsColors.Blue,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
