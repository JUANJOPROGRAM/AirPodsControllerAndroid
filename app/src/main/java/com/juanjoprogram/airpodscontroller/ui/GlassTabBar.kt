package com.juanjoprogram.airpodscontroller.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

private val BAR_HEIGHT = 64.dp
private val BAR_MARGIN = 10.dp

/** Hueco que deben dejar las páginas para que la barra no tape su final. */
internal val GlassTabBarSpace = BAR_HEIGHT + BAR_MARGIN + 16.dp

/** Copia viva de lo que hay detrás del cristal. */
internal class GlassBackdrop(val layer: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
}

@Composable
internal fun rememberGlassBackdrop(): GlassBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassBackdrop(layer) }
}

/** Dibuja el contenido con normalidad y lo deja disponible para el cristal. */
internal fun Modifier.glassSource(backdrop: GlassBackdrop): Modifier = this
    .onGloballyPositioned { backdrop.origin = it.positionInRoot() }
    .drawWithContent {
        // Antes de Android 12 no hay desenfoque: no hace falta la copia.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            drawContent()
        } else {
            backdrop.layer.record { this@drawWithContent.drawContent() }
            drawLayer(backdrop.layer)
        }
    }

/** Lente de cápsula común a la barra y a la gota: dobla la luz en el borde y la separa en colores. */
private const val LENS = """
uniform shader content;
uniform float2 center;
uniform float2 extent;
uniform float edge;
uniform float bend;
uniform float dp;

// xy: hacia fuera; z: distancia al borde, negativa dentro.
float3 capsule(float2 q) {
    float radius = extent.y;
    float straight = max(extent.x - radius, 0.0);
    float2 away = q - float2(clamp(q.x, -straight, straight), 0.0);
    float len = max(length(away), 0.001);
    return float3(away / len, len - radius);
}

// Tonos del rojo al violeta, cada uno desviado un poco más que el anterior.
half3 refracted(float2 p, float2 normal, float push, float spread) {
    // En el centro no hay nada que separar.
    if (push * spread < 0.4) return content.eval(p - normal * push).rgb;
    half3 sum = half3(0.0);
    half3 total = half3(0.0);
    for (int i = 0; i < 14; i++) {
        float f = (float(i) + 0.5) / 14.0;
        half3 light = content.eval(p - normal * push * (1.0 + spread * (f * 2.0 - 1.0))).rgb;
        half3 tone = half3(max(1.0 - 2.0 * f, 0.0), 1.0 - abs(2.0 * f - 1.0), max(2.0 * f - 1.0, 0.0));
        sum += light * tone;
        total += tone;
    }
    return sum / total;
}

// Irisación: solo aparece donde hay luz que doblar.
half3 rainbow(float t, half3 light) {
    half3 hue = half3(0.5 + 0.5 * cos(6.2832 * (t * 1.1 + float3(0.0, 0.33, 0.67))));
    return (hue - 0.5) * dot(light, half3(0.299, 0.587, 0.114)) * t * t;
}

// Filo muy fino, algo más claro donde le da la luz.
float rim(float2 normal, float distance) {
    float light = abs(dot(normal, normalize(float2(-0.55, -0.84))));
    return smoothstep(-1.1 * dp, -0.2 * dp, distance) * (0.05 + 0.20 * light * light * light);
}
"""

private const val BAR_SHADER = LENS + """
uniform float dim;
uniform float veil;
uniform float veilTone;

half4 main(float2 p) {
    float3 shape = capsule(p - center);
    float t = clamp(1.0 + shape.z / edge, 0.0, 1.0);
    half3 color = refracted(p, shape.xy, bend * (1.0 - sqrt(1.0 - t * t)), 0.30);
    color += rainbow(t, color) * 0.16;
    half grey = dot(color, half3(0.299, 0.587, 0.114));
    color = mix(half3(grey), color, 1.35);
    // Lo oscuro se ve casi tal cual; lo muy claro se apaga para que se lean los iconos.
    color *= 1.0 - dim * grey;
    color = mix(color, half3(veilTone, veilTone, veilTone + 0.02), veil);
    color += half3(rim(shape.xy, shape.z));
    return half4(clamp(color, 0.0, 1.0), 1.0);
}
"""

private const val DROP_SHADER = LENS + """
uniform float lift;

half4 main(float2 p) {
    float2 q = p - center;
    float3 shape = capsule(q);
    float outside = max(capsule(q - float2(0.0, 3.0 * dp)).z, 0.0);
    float shadow = 0.30 * lift * exp(-outside / (5.0 * dp));
    float cover = clamp(0.5 - shape.z, 0.0, 1.0);
    if (cover <= 0.0) return half4(0.0, 0.0, 0.0, shadow);

    float t = clamp(1.0 + shape.z / edge, 0.0, 1.0);
    float push = bend * lift * (1.0 - sqrt(1.0 - t * t));
    // El centro aumenta un poco y el borde recoge lo que hay alrededor, como una gota de agua.
    float2 from = center + q * (1.0 - 0.12 * lift);
    half3 color = refracted(from, -shape.xy, push, 0.42);
    color += rainbow(t, color) * 0.25 * lift;
    color += half3(0.05 + 0.05 * t * t);
    color += half3(rim(shape.xy, shape.z) * 1.5);
    half4 drop = half4(clamp(color, 0.0, 1.0), 1.0) * cover;
    return (drop + half4(0.0, 0.0, 0.0, shadow * (1.0 - cover))) * smoothstep(0.0, 0.3, lift);
}
"""

/** Los dos cristales ya compilados: solo cambian sus medidas. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class GlassShaders {
    private val bar = RuntimeShader(BAR_SHADER)
    private val drop = RuntimeShader(DROP_SHADER)

    private var barSize = Size.Unspecified
    private var barMaterial: GlassMaterial? = null
    private var barEffect: RenderEffect? = null

    /** El mismo mientras no cambien el tamaño ni el nivel: así Android no recalcula el cristal si nada se mueve. */
    fun bar(size: Size, material: GlassMaterial, dp: Float): RenderEffect {
        barEffect?.let { if (size == barSize && material == barMaterial) return it }
        barSize = size
        barMaterial = material
        val blur = material.blur * dp
        bar.setFloatUniform("dim", material.dim)
        bar.setFloatUniform("veil", material.veil)
        bar.setFloatUniform("veilTone", material.tone)
        bar.lens(Offset(size.width / 2, size.height / 2), Size(size.width / 2, size.height / 2), 22 * dp, 44 * dp * material.power, dp)
        return RenderEffect.createChainEffect(
            RenderEffect.createRuntimeShaderEffect(bar, "content"),
            RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP),
        ).also { barEffect = it }
    }

    fun drop(center: Offset, extent: Size, lift: Float, dp: Float): RenderEffect {
        drop.lens(center, extent, 24 * dp, 34 * dp, dp)
        drop.setFloatUniform("lift", lift)
        return RenderEffect.createRuntimeShaderEffect(drop, "content")
    }

    private fun RuntimeShader.lens(center: Offset, extent: Size, edge: Float, bend: Float, dp: Float) {
        setFloatUniform("center", center.x, center.y)
        setFloatUniform("extent", extent.width, extent.height)
        setFloatUniform("edge", edge)
        setFloatUniform("bend", bend)
        setFloatUniform("dp", dp)
    }
}

/**
 * Barra de pestañas flotante de cristal líquido, como la de iOS. Se toca o, al mantener pulsado,
 * sale una gota que se arrastra de una pestaña a otra. [clarity], de 0 a 100, se lee al dibujar:
 * cambiarla no recompone nada.
 */
@Composable
internal fun GlassTabBar(
    tabs: List<MainTab>,
    selected: MainTab,
    backdrop: GlassBackdrop,
    clarity: () -> Int,
    onSelect: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = rememberGraphicsLayer()
    val bar = rememberGraphicsLayer()
    val drop = rememberGraphicsLayer()
    val shaders = remember { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) GlassShaders() else null }
    val haptics = LocalHapticFeedback.current
    val reduceMotion = rememberReduceMotion()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var origin by remember { mutableStateOf(Offset.Zero) }
    var dragging by remember { mutableStateOf(false) }
    val latestSelect by rememberUpdatedState(onSelect)
    val index = tabs.indexOf(selected)
    val motion = remember { DropMotion(index.toFloat()) }
    var finger by remember { mutableFloatStateOf(index.toFloat()) }
    // Derivados: la barra no se recompone en cada fotograma.
    val nearest by remember { derivedStateOf { motion.position.roundToInt() } }
    val travelling by remember(index) { derivedStateOf { abs(motion.position - index) > 0.04f } }
    val lift by animateFloatAsState(
        targetValue = if (dragging || (travelling && !reduceMotion)) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.55f, stiffness = 420f),
        label = "lift",
    )

    LaunchedEffect(index, dragging, reduceMotion) {
        if (reduceMotion) {
            snapshotFlow { if (dragging) finger else index.toFloat() }.collect { motion.snap(it) }
        }
        var last = withFrameNanos { it }
        do {
            val now = withFrameNanos { it }
            val arrived = motion.step(if (dragging) finger else index.toFloat(), (now - last) / 1e9f, dragging)
            last = now
        } while (dragging || !arrived)
    }

    Box(
        modifier = modifier
            .padding(horizontal = 20.dp)
            .padding(bottom = BAR_MARGIN)
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .height(BAR_HEIGHT)
            .graphicsLayer {}
            .onGloballyPositioned { origin = it.positionInRoot() }
            .drawWithContent {
                if (shaders == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    drawContent()
                    return@drawWithContent
                }
                bar.record { this@drawWithContent.drawContent() }
                drawLayer(bar)
                if (lift > 0.01f) {
                    val shape = dropShape(motion.position, motion.velocity, lift, tabs.size, rtl)
                    drawDrop(drop, bar, backdrop, origin, shaders, shape, lift)
                }
            }
            .pointerInput(tabs, rtl) {
                fun tabAt(x: Float): Float {
                    val inset = PILL_INSET.toPx()
                    val step = (size.width - 2 * inset) / tabs.size
                    val fromStart = if (rtl) size.width - x else x
                    return ((fromStart - inset) / step - 0.5f).coerceIn(0f, tabs.lastIndex.toFloat())
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    // Un toque corto lo atiende la propia pestaña.
                    val released = withTimeoutOrNull(HOLD_MS) {
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                .firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) return@withTimeoutOrNull true
                            if (abs(change.position.x - down.position.x) > viewConfiguration.touchSlop) break
                        }
                        false
                    }
                    if (released == true) return@awaitEachGesture

                    finger = tabAt(down.position.x)
                    var passed = finger.roundToInt()
                    dragging = true
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    try {
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                .firstOrNull { it.id == down.id } ?: break
                            // Consumido antes de llegar a la pestaña: no cuenta además como toque.
                            change.consume()
                            if (!change.pressed) {
                                latestSelect(tabs[passed])
                                break
                            }
                            finger = tabAt(change.position.x)
                            if (finger.roundToInt() != passed) {
                                passed = finger.roundToInt()
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    } finally {
                        dragging = false
                    }
                }
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .shadow(elevation = 8.dp, shape = CircleShape, clip = true)
                .drawBehind {
                    drawGlass(glass, backdrop, origin, shaders, GlassMaterial.at(clarity()))
                    // Con cristal, al levantarse la sustituye la gota.
                    val rest = if (shaders == null) 1f else (1f - lift).coerceIn(0f, 1f)
                    val shape = dropShape(motion.position, motion.velocity, lift, tabs.size, rtl)
                    drawPill(shape, rest, lift, outlined = shaders == null)
                }
                .padding(horizontal = PILL_INSET)
                .selectableGroup(),
            horizontalArrangement = Arrangement.Start,
        ) {
            tabs.forEachIndexed { tabIndex, tab ->
                TabItem(
                    tab = tab,
                    selected = tab == selected,
                    highlighted = nearest == tabIndex,
                    onClick = {
                        if (tab != selected) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(tab)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
        }
    }
}

private val PILL_INSET = 4.dp

/** Cuánto puede sobresalir la gota (y su sombra) de la barra. */
private val DROP_MARGIN = 28.dp
private const val HOLD_MS = 130L

private fun DrawScope.drawGlass(
    glass: GraphicsLayer,
    backdrop: GlassBackdrop,
    origin: Offset,
    shaders: GlassShaders?,
    material: GlassMaterial,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        drawRect(AirPodsColors.CardSecondary.copy(alpha = 0.96f))
        drawRim(Rect(Offset.Zero, size), alpha = 0.14f)
        return
    }
    val lens = shaders != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    glass.renderEffect = if (lens) {
        shaders.bar(size, material, dp = 1.dp.toPx())
    } else {
        (5 + material.blur).dp.toPx().let { RenderEffect.createBlurEffect(it, it, Shader.TileMode.CLAMP) }
    }.asComposeRenderEffect()
    glass.clip = true
    glass.record(size = IntSize(size.width.roundToInt(), size.height.roundToInt())) {
        drawRect(AirPodsColors.Background)
        translate(backdrop.origin.x - origin.x, backdrop.origin.y - origin.y) { drawLayer(backdrop.layer) }
    }
    drawLayer(glass)
    if (!lens) {
        drawRect(AirPodsColors.CardSecondary.copy(alpha = material.plainVeil))
        drawRim(Rect(Offset.Zero, size), alpha = 0.16f)
    }
}

/** Gota de agua: una lente sobre la barra, sus iconos y lo que haya detrás. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun DrawScope.drawDrop(
    drop: GraphicsLayer,
    bar: GraphicsLayer,
    backdrop: GlassBackdrop,
    origin: Offset,
    shaders: GlassShaders,
    shape: Rect,
    lift: Float,
) {
    val margin = DROP_MARGIN.toPx()
    drop.renderEffect = shaders.drop(
        center = shape.center + Offset(margin, margin),
        extent = Size(shape.width / 2, shape.height / 2),
        lift = lift.coerceIn(0f, 1f),
        dp = 1.dp.toPx(),
    ).asComposeRenderEffect()
    drop.clip = true
    drop.record(size = IntSize((size.width + 2 * margin).roundToInt(), (size.height + 2 * margin).roundToInt())) {
        drawRect(AirPodsColors.Background)
        translate(margin + backdrop.origin.x - origin.x, margin + backdrop.origin.y - origin.y) {
            drawLayer(backdrop.layer)
        }
        translate(margin, margin) { drawLayer(bar) }
    }
    translate(-margin, -margin) { drawLayer(drop) }
}

/** Forma de la gota: se estira con la velocidad y, levantada, sobresale de la barra. */
private fun DrawScope.dropShape(position: Float, velocity: Float, lift: Float, count: Int, rtl: Boolean): Rect {
    val inset = PILL_INSET.toPx()
    val step = (size.width - 2 * inset) / count
    val stretch = (abs(velocity) * 0.03f).coerceAtMost(0.28f)
    val width = (step + 12.dp.toPx() * lift) * (1f + stretch)
    val height = (size.height - 2 * inset + 22.dp.toPx() * lift) * (1f - stretch * 0.45f)
    val logical = inset + step * (position + 0.5f)
    val center = Offset(if (rtl) size.width - logical else logical, size.height / 2)
    return Rect(center - Offset(width / 2, height / 2), Size(width, height))
}

/** Cápsula en reposo. */
private fun DrawScope.drawPill(shape: Rect, alpha: Float, lift: Float, outlined: Boolean) {
    if (alpha <= 0f) return
    val light = if (outlined) 0.16f + 0.05f * lift else 0.13f
    drawRoundRect(
        color = Color.White.copy(alpha = light * alpha),
        topLeft = shape.topLeft,
        size = shape.size,
        cornerRadius = CornerRadius(shape.height / 2),
    )
    if (outlined) drawRim(shape, alpha = 0.14f + 0.14f * lift)
}

/** Filo de luz: más claro arriba a la izquierda y abajo a la derecha. */
private fun DrawScope.drawRim(area: Rect, alpha: Float) {
    val stroke = 0.75.dp.toPx()
    drawRoundRect(
        brush = Brush.linearGradient(
            0f to Color.White.copy(alpha = alpha),
            0.5f to Color.White.copy(alpha = alpha * 0.2f),
            1f to Color.White.copy(alpha = alpha * 0.8f),
            start = area.topLeft,
            end = area.bottomRight,
        ),
        topLeft = area.topLeft + Offset(stroke / 2, stroke / 2),
        size = Size(area.width - stroke, area.height - stroke),
        cornerRadius = CornerRadius(area.height / 2),
        style = Stroke(stroke),
    )
}

@Composable
private fun TabItem(
    tab: MainTab,
    selected: Boolean,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val color by animateColorAsState(
        targetValue = if (highlighted) AirPodsColors.Blue else AirPodsColors.TextPrimary,
        label = "tabColor",
    )
    Column(
        modifier = modifier.selectable(
            selected = selected,
            interactionSource = source,
            indication = null,
            role = Role.Tab,
            onClick = onClick,
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        Icon(painterResource(tab.icon), contentDescription = null, tint = color, modifier = Modifier.size(25.dp))
        Text(
            text = stringResource(tab.label),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 13.sp),
            fontWeight = FontWeight.SemiBold,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
