package com.lalilu.lmedia.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal fun columnTween() = tween<Float>(180, easing = CubicBezierEasing(.22f, .72f, .17f, 1f))

// Keep the old cells alive while folding. Width-only changes go straight to measure,
// without restarting the transition or recomposing each visible song.
private class PreviousColumns {
    var table: SongTableLayout? = null
    var motion: SongRowLayout? = null
    var initialized = false
}

class SongRowLayout internal constructor(
    internal val fields: List<SongField>,
    internal val table: State<SongTableLayout>,
    private val entering: Map<SongField, Float>,
    private val initialWidths: Map<SongField, Float>,
    private val initialOffsets: Map<SongField, Float>,
    private val initialHeader: Float,
    private val initialCover: Float,
    private val initialSubtitle: Float,
    private val expanded: Boolean,
    private val progress: State<Float>,
) {
    val page = table.value.page
    private val targetSubtitle = !expanded || table.value.showSubtitle
    val showSubtitle = targetSubtitle || initialSubtitle > 0f
    private val target = table.value.fields.takeIf { expanded }.orEmpty()
    private val showCover = !expanded || table.value.cover
    val cover = showCover || initialCover > 0f

    private fun interpolate(from: Float, to: Float) = from + (to - from) * progress.value
    internal fun headerFraction() = interpolate(initialHeader, if (expanded) 1f else 0f)
    internal fun coverFraction() = interpolate(initialCover, if (showCover) 1f else 0f)
    internal fun subtitleFraction() = interpolate(initialSubtitle, if (targetSubtitle) 1f else 0f)
    internal fun opacity(field: SongField) =
        interpolate(entering[field] ?: 0f, if (field in target) 1f else 0f)

    internal fun width(field: SongField): Float {
        val end = if (field in target) table.value.widths.getValue(field).toFloat() else 0f
        return interpolate(initialWidths[field] ?: 0f, end)
    }

    internal fun shift(field: SongField) = interpolate(initialOffsets[field] ?: 0f, 0f)

    internal fun columnWidth(field: SongField, lifted: Boolean = false): Modifier = Modifier.layout { measurable, constraints ->
        val width = constraints.constrainWidth(width(field).dp.roundToPx())
        val cell = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
        layout(cell.width, cell.height) { cell.placeRelative(if (lifted) 0 else shift(field).dp.roundToPx(), 0) }
    }.graphicsLayer { alpha = opacity(field) }

    internal fun headerSize() = Modifier.layout { measurable, constraints ->
        val child = measurable.measure(constraints)
        val visible = (child.height * headerFraction()).toInt()
        layout(child.width, visible) {
            child.placeRelativeWithLayer(0, visible - child.height) { alpha = headerFraction() }
        }
    }

    internal fun coverWidth() = Modifier.layout { measurable, constraints ->
        val cell = measurable.measure(constraints)
        val width = constraints.constrainWidth((44 + 20 * coverFraction()).dp.roundToPx())
        layout(width, cell.height) { cell.placeRelative(width - cell.width, 0) }
    }

    internal fun subtitleHeight() = Modifier.layout { measurable, constraints ->
        val child = measurable.measure(constraints)
        val fraction = subtitleFraction()
        val height = (child.height * fraction).roundToInt()
        layout(child.width, height) {
            // 折叠副标题和上方间距让歌名居中。抵消整组文字的位移，歌手名只下移 4 dp。
            val offset = (height - child.height) / 2f + 4.dp.toPx() * (1f - fraction)
            child.placeRelative(0, offset.roundToInt())
        }
    }
}

@Composable
internal fun rememberSongRowLayout(table: SongTableLayout?): SongRowLayout? {
    val previous = remember { PreviousColumns() }
    val target = table ?: previous.table
    val progress = remember(table?.fields, table?.cover) {
        Animatable(if (previous.initialized) 0f else 1f)
    }
    val settled by remember(progress) { derivedStateOf { progress.value == 1f } }
    LaunchedEffect(progress) {
        if (!settled) progress.animateTo(1f, columnTween())
    }
    val motion = if (target == null || (table == null && settled)) null else {
        val latest = key(progress) { rememberUpdatedState(target) }
        remember(progress, settled) {
            val old = previous.motion.takeUnless { settled }
            val order = target.fields.toMutableList()
            old?.fields?.forEachIndexed { index, field ->
                if (field !in order) order.add(index.coerceAtMost(order.size), field)
            }
            val widths = old?.let { layout -> layout.fields.associateWith { layout.width(it) } }.orEmpty()
            // Both orders have the same total width at t=0. Rebase interrupted moves
            // on their current screen position, including a drag that reverses direction.
            fun start(fields: List<SongField>, field: SongField) =
                fields.takeWhile { it != field }.sumOf { (widths[it] ?: 0f).toDouble() }.toFloat()
            SongRowLayout(
                fields = order,
                table = latest,
                entering = old?.let { it.fields.associateWith(it::opacity) }.orEmpty(),
                initialWidths = widths,
                initialOffsets = old?.let { before -> before.fields.associateWith {
                    before.shift(it) + start(before.fields, it) - start(order, it)
                } }.orEmpty(),
                initialHeader = old?.headerFraction() ?: 0f,
                initialCover = old?.coverFraction() ?: if (settled && !target.cover) 0f else 1f,
                initialSubtitle = old?.subtitleFraction() ?: if (settled && !target.showSubtitle) 0f else 1f,
                expanded = table != null,
                progress = progress.asState()
            )
        }
    }
    SideEffect {
        previous.motion = motion
        previous.table = table ?: if (settled) null else target
        previous.initialized = true
    }
    return motion
}
