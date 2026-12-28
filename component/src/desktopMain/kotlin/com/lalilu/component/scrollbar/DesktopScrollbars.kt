package com.lalilu.component.scrollbar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.v2.ScrollbarAdapter
import androidx.compose.foundation.v2.maxScrollOffset
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

private val ScrollbarTrackWidth = 14.dp

/** Installs Compose Desktop scrollbars for this window and reports whether any thumb is held. */
@Composable
fun ProvideDesktopScrollbars(
    onDragChanged: (Boolean) -> Unit = {},
    content: @Composable () -> Unit,
) {
    val notify by rememberUpdatedState(onDragChanged)
    val held = remember { mutableSetOf<MutableInteractionSource>() }
    val onDrag = remember {
        { source: MutableInteractionSource, pressed: Boolean ->
            val wasHeld = held.isNotEmpty()
            if (pressed) held.add(source) else held.remove(source)
            if (wasHeld != held.isNotEmpty()) notify(held.isNotEmpty())
        }
    }
    CompositionLocalProvider(LocalScrollbar provides { state, modifier, reverseLayout, enabled, visible ->
        DesktopScrollbar(state, modifier, reverseLayout, enabled, visible, onDrag)
    }, content = content)
}

@Composable
internal fun DesktopScrollbar(
    state: ScrollableState,
    modifier: Modifier,
    reverseLayout: Boolean,
    enabled: Boolean,
    visible: Boolean,
    onDrag: (MutableInteractionSource, Boolean) -> Unit,
) {
    val adapter = when (state) {
        is ScrollState -> rememberScrollbarAdapter(state)
        is LazyListState -> rememberScrollbarAdapter(state)
        is LazyGridState -> rememberScrollbarAdapter(state)
        is LazyStaggeredGridState -> remember(state) { StaggeredGridScrollbarAdapter(state) }
        else -> return
    }
    // Keep the overlay at its final coordinates even when it starts out empty.
    BoxWithConstraints(modifier.width(ScrollbarTrackWidth)) {
        if (maxHeight < 2.dp) return@BoxWithConstraints
        val source = remember { MutableInteractionSource() }
        val hovered by source.collectIsHoveredAsState()
        val dragged by source.collectIsDraggedAsState()
        if (dragged) {
            DisposableEffect(source, onDrag) {
                onDrag(source, true)
                onDispose { onDrag(source, false) }
            }
        }
        val show = enabled && (visible || dragged) && (state.canScrollBackward || state.canScrollForward)
        val visibility = remember { MutableTransitionState(false) }
        visibility.targetState = show
        val minimalHeight = minOf(32.dp, maxHeight / 2)
        AnimatedVisibility(visibleState = visibility, enter = fadeIn(tween(160)), exit = fadeOut(tween(160))) {
            // Keep the last painted thumb for the exit, even when the content now fits.
            // Removing VerticalScrollbar immediately also releases the pointer hit area.
            val lastThumb = rememberGraphicsLayer()
            Box(Modifier.fillMaxSize().drawWithContent {
                if (show) lastThumb.record { this@drawWithContent.drawContent() }
                drawLayer(lastThumb)
            }) {
                if (show) ScrollbarThumb(adapter, reverseLayout, source, hovered || dragged, minimalHeight)
            }
        }
    }
}

@Composable
private fun ScrollbarThumb(
    adapter: ScrollbarAdapter,
    reverseLayout: Boolean,
    source: MutableInteractionSource,
    expanded: Boolean,
    minimalHeight: Dp,
) {
    val width by animateDpAsState(if (expanded) 8.dp else 3.dp, tween(120))
    val color = MaterialTheme.colorScheme.onSurface
    VerticalScrollbar(
        adapter = adapter,
        reverseLayout = reverseLayout,
        interactionSource = source,
        style = LocalScrollbarStyle.current.copy(
            thickness = ScrollbarTrackWidth,
            minimalHeight = minimalHeight,
            unhoverColor = color.copy(alpha = 0.40f),
            hoverColor = color.copy(alpha = 0.75f),
        ),
        modifier = Modifier.fillMaxHeight().pointerInput(Unit) {
            // Main pass runs after the thumb and track, before the enclosing sheet.
            // Track paging leaves moves unconsumed. Keep this press even outside the track.
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                do {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    change.consume()
                } while (change.pressed)
            }
        }.drawWithContent {
            // Transform the paint only. The thumb and track retain their full pointer hit area.
            if (size.width > 0f) {
                val edge = if (layoutDirection == LayoutDirection.Ltr) size.width else 0f
                scale(width.toPx() / size.width, 1f, Offset(edge, 0f)) {
                    this@drawWithContent.drawContent()
                }
            }
        },
    )
}

// Compose supplies progress estimates for staggered grids but no desktop scrollbar adapter.
// Seek nearby offsets in pixels and skip directly to an item on jumps larger than one viewport.
private class StaggeredGridScrollbarAdapter(private val state: LazyStaggeredGridState) : ScrollbarAdapter {
    private val indicator get() = state.scrollIndicatorState
    override val viewportSize get() = indicator?.viewportSize?.toDouble() ?: 0.0
    override val contentSize: Double get() {
        val estimate = indicator?.contentSize?.toDouble() ?: 0.0
        val viewport = viewportSize
        if (estimate > viewport || !(state.canScrollForward || state.canScrollBackward)) {
            return estimate.coerceAtLeast(viewport)
        }
        // Full-line headers occupy every lane. The lane-based estimate can claim that
        // everything fits even while the grid can scroll. Use the measured span in that case.
        val info = state.layoutInfo
        val visible = info.visibleItemsInfo
        if (visible.isEmpty()) return viewport
        val span = visible.maxOf { it.offset.y + it.size.height } - visible.minOf { it.offset.y }
        val measured = span.toDouble() / visible.size * info.totalItemsCount
        return maxOf(viewport + 1.0, measured + info.beforeContentPadding + info.afterContentPadding)
    }
    override val scrollOffset get() = when {
        !state.canScrollBackward -> 0.0
        !state.canScrollForward -> maxScrollOffset
        else -> (indicator?.scrollOffset?.toDouble() ?: 0.0).coerceIn(0.0, maxScrollOffset)
    }

    override suspend fun scrollTo(scrollOffset: Double) {
        val last = state.layoutInfo.totalItemsCount - 1
        val max = maxScrollOffset
        if (last < 0 || max <= 0.0) return
        val target = scrollOffset.coerceIn(0.0, max)
        val delta = target - this.scrollOffset
        when {
            target <= 0.0 -> state.scrollToItem(0)
            target >= max -> state.scrollToItem(last, viewportSize.roundToInt() + state.layoutInfo.afterContentPadding)
            abs(delta) <= viewportSize -> state.scrollBy(delta.toFloat())
            else -> state.scrollToItem((target / contentSize * (last + 1)).toInt().coerceIn(0, last))
        }
    }
}
