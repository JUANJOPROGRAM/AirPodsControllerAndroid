package com.juanjoprogram.airpodscontroller.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

internal val SECTION_SPACING = 22.dp

/**
 * Página de una pestaña: desplazamiento con rebote y barra superior que aparece cuando el título
 * grande se oculta. [header] recibe dónde avisar de la posición del título.
 */
@Composable
internal fun TabPage(
    title: String,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    header: @Composable (onTitleBottom: (Float) -> Unit) -> Unit = { LargeTitle(title, it) },
    content: @Composable ColumnScope.() -> Unit,
) {
    var titleBottom by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    var barBottom by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AirPodsColors.Background),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(
                    state = rememberScrollState(),
                    overscrollEffect = rememberRubberBandOverscroll(),
                )
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(contentPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                header { titleBottom = it }
                content()
            }
        }
        CollapsedBar(
            title = title,
            visible = titleBottom <= barBottom,
            onBottom = { barBottom = it },
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}

/** Título grande de iOS, alineado a la izquierda. */
@Composable
private fun LargeTitle(text: String, onTitleBottom: (Float) -> Unit) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineLarge,
        color = AirPodsColors.TextPrimary,
        modifier = Modifier
            .padding(start = 4.dp, top = 28.dp)
            .onGloballyPositioned { onTitleBottom(it.positionInRoot().y + it.size.height) }
            .semantics { heading() },
    )
}

/** Barra superior translúcida que aparece cuando el título grande se oculta. */
@Composable
private fun CollapsedBar(
    title: String,
    visible: Boolean,
    onBottom: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sides = WindowInsetsSides.Top + WindowInsetsSides.Horizontal
    // Referencia de posición siempre presente, aunque la barra esté oculta.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(sides))
            .height(48.dp)
            .onGloballyPositioned { onBottom(it.positionInRoot().y + it.size.height) },
    )
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(200)),
        exit = fadeOut(tween(200)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(AirPodsColors.Background.copy(alpha = 0.88f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(sides))
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = AirPodsColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // TalkBack ya lee el título grande.
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
            RowSeparator()
        }
    }
}

@Composable
internal fun Staggered(index: Int, alreadyShown: Boolean, content: @Composable () -> Unit) {
    val reduceMotion = rememberReduceMotion()
    val progress = remember { Animatable(if (alreadyShown || reduceMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) {
            delay(index * 60L)
            progress.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 220f))
        }
    }
    Box(
        modifier = Modifier.graphicsLayer {
            alpha = progress.value.coerceIn(0f, 1f)
            translationY = (1f - progress.value) * 24.dp.toPx()
        },
    ) {
        content()
    }
}
