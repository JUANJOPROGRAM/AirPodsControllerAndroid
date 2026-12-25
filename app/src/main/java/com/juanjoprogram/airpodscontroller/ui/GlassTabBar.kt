package com.juanjoprogram.airpodscontroller.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
import kotlinx.coroutines.launch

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

/**
 * Lente con forma de cápsula: el borde dobla lo que hay detrás, separa un poco los colores
 * y brilla donde le da la luz.
 */
private const val GLASS_SHADER = """
uniform shader content;
uniform float2 size;
uniform float edge;
uniform float bend;

half4 main(float2 p) {
    float radius = size.y * 0.5;
    float2 q = p - size * 0.5;
    float2 axis = float2(clamp(q.x, -(size.x * 0.5 - radius), size.x * 0.5 - radius), 0.0);
    float2 away = q - axis;
    float len = max(length(away), 0.001);
    float2 normal = away / len;
    float depth = radius - len;
    float t = clamp(1.0 - depth / edge, 0.0, 1.0);
    float push = bend * t * t * t;

    half4 mid = content.eval(p - normal * push);
    half red = content.eval(p - normal * push * 0.86).r;
    half blue = content.eval(p - normal * push * 1.14).b;
    half3 color = half3(red, mid.g, blue);

    half grey = dot(color, half3(0.299, 0.587, 0.114));
    color = mix(half3(grey), color, 1.5);
    color = mix(color * 0.74, half3(0.24, 0.24, 0.26), 0.36);
    color += half3(0.05 * (1.0 - p.y / size.y));

    float light = dot(normal, normalize(float2(-0.55, -0.84)));
    float rim = smoothstep(0.90, 1.0, 1.0 - depth / radius);
    color += half3(rim * (0.12 + 0.42 * pow(abs(light), 3.0)));
    return half4(clamp(color, 0.0, 1.0), 1.0);
}
"""

@RequiresApi(Build.VERSION_CODES.S)
private fun glassEffect(size: IntSize, blur: Float, edge: Float, bend: Float): RenderEffect {
    val blurred = RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return blurred
    val shader = RuntimeShader(GLASS_SHADER)
    shader.setFloatUniform("size", size.width.toFloat(), size.height.toFloat())
    shader.setFloatUniform("edge", edge)
    shader.setFloatUniform("bend", bend)
    return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"), blurred)
}

/** Barra de pestañas flotante de cristal líquido, como la de iOS. Se toca o se arrastra. */
@Composable
internal fun GlassTabBar(
    tabs: List<MainTab>,
    selected: MainTab,
    backdrop: GlassBackdrop,
    onSelect: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = rememberGraphicsLayer()
    val haptics = LocalHapticFeedback.current
    val reduceMotion = rememberReduceMotion()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    var origin by remember { mutableStateOf(Offset.Zero) }
    var width by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    val latestSelect by rememberUpdatedState(onSelect)
    val index = tabs.indexOf(selected)
    // Posición de la cápsula, en pestañas.
    val position = remember { Animatable(index.toFloat()) }
    val lift by animateFloatAsState(
        targetValue = if (dragging) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "lift",
    )

    LaunchedEffect(index, dragging) {
        if (dragging) return@LaunchedEffect
        if (reduceMotion) {
            position.snapTo(index.toFloat())
        } else {
            position.animateTo(index.toFloat(), spring(dampingRatio = 0.72f, stiffness = 320f))
        }
    }

    Box(
        modifier = modifier
            .padding(horizontal = 20.dp)
            .padding(bottom = BAR_MARGIN)
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .height(BAR_HEIGHT)
            .shadow(elevation = 14.dp, shape = CircleShape, clip = true)
            .onGloballyPositioned {
                origin = it.positionInRoot()
                width = it.size.width
            }
            .drawBehind { drawGlass(glass, backdrop, origin) }
            .drawBehind { drawPill(position.value, position.velocity, lift, tabs.size, rtl) }
            .pointerInput(tabs, rtl) {
                fun tabAt(x: Float): Float {
                    val inset = PILL_INSET.toPx()
                    val step = (size.width - 2 * inset) / tabs.size
                    val fromStart = if (rtl) size.width - x else x
                    return ((fromStart - inset) / step - 0.5f).coerceIn(0f, tabs.lastIndex.toFloat())
                }
                var passed = -1
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragging = true
                        passed = position.value.roundToInt()
                    },
                    onDragEnd = {
                        latestSelect(tabs[position.value.roundToInt()])
                        dragging = false
                    },
                    onDragCancel = { dragging = false },
                ) { change, _ ->
                    change.consume()
                    val target = tabAt(change.position.x)
                    if (target.roundToInt() != passed) {
                        passed = target.roundToInt()
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    scope.launch { position.snapTo(target) }
                }
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = PILL_INSET)
                .selectableGroup(),
            horizontalArrangement = Arrangement.Start,
        ) {
            tabs.forEachIndexed { tabIndex, tab ->
                TabItem(
                    tab = tab,
                    selected = tab == selected,
                    highlighted = position.value.roundToInt() == tabIndex,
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

private fun DrawScope.drawGlass(glass: GraphicsLayer, backdrop: GlassBackdrop, origin: Offset) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        drawRect(AirPodsColors.CardSecondary.copy(alpha = 0.96f))
        drawRim(0f, 0f, size, alpha = 0.18f)
        return
    }
    val area = IntSize(size.width.roundToInt(), size.height.roundToInt())
    glass.renderEffect = glassEffect(
        size = area,
        blur = 4.dp.toPx(),
        edge = 26.dp.toPx(),
        bend = 34.dp.toPx(),
    ).asComposeRenderEffect()
    glass.clip = true
    glass.record(size = area) {
        drawRect(AirPodsColors.Background)
        translate(backdrop.origin.x - origin.x, backdrop.origin.y - origin.y) { drawLayer(backdrop.layer) }
    }
    drawLayer(glass)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        drawRect(AirPodsColors.CardSecondary.copy(alpha = 0.62f))
        drawRim(0f, 0f, size, alpha = 0.22f)
    }
}

/** Gota que marca la pestaña: se estira con la velocidad y crece al arrastrarla. */
private fun DrawScope.drawPill(position: Float, velocity: Float, lift: Float, count: Int, rtl: Boolean) {
    val inset = PILL_INSET.toPx()
    val step = (size.width - 2 * inset) / count
    val stretch = (abs(velocity) * 0.018f).coerceAtMost(0.22f)
    val width = step * (1f + stretch) + 6.dp.toPx() * lift
    val height = (size.height - 2 * inset) * (1f - stretch * 0.35f) + 3.dp.toPx() * lift
    val logical = inset + step * (position + 0.5f)
    val half = width / 2
    val center = (if (rtl) size.width - logical else logical)
        .coerceIn(half + 1.dp.toPx(), size.width - half - 1.dp.toPx())
    val topLeft = Offset(center - half, (size.height - height) / 2)
    val pill = Size(width, height)
    drawRoundRect(
        brush = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.20f + 0.05f * lift), Color.White.copy(alpha = 0.11f + 0.05f * lift)),
            startY = topLeft.y,
            endY = topLeft.y + height,
        ),
        topLeft = topLeft,
        size = pill,
        cornerRadius = CornerRadius(height / 2),
    )
    drawRim(topLeft.x, topLeft.y, pill, alpha = 0.22f + 0.2f * lift)
}

/** Filo de luz: más claro arriba a la izquierda y abajo a la derecha. */
private fun DrawScope.drawRim(x: Float, y: Float, area: Size, alpha: Float) {
    val stroke = 1.dp.toPx()
    drawRoundRect(
        brush = Brush.linearGradient(
            0f to Color.White.copy(alpha = alpha),
            0.5f to Color.White.copy(alpha = alpha * 0.2f),
            1f to Color.White.copy(alpha = alpha * 0.8f),
            start = Offset(x, y),
            end = Offset(x + area.width, y + area.height),
        ),
        topLeft = Offset(x + stroke / 2, y + stroke / 2),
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
