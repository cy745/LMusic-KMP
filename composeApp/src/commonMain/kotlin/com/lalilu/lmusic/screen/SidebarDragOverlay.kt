package com.lalilu.lmusic.screen

import com.lalilu.animateThemeColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt

internal const val SidebarMoveMillis = 210
internal val SidebarTravel = CubicBezierEasing(0.22f, 0.76f, 0.24f, 1f)
private const val LandingMillis = 270
private const val OriginFadeMillis = 75
private val Fade = CubicBezierEasing(0.42f, 0f, 0.28f, 1f)

@Composable
internal fun SidebarDragOverlay(state: SidebarDragState, destination: SidebarItem?, selection: SidebarSelection) {
    val landing = state.landing
    val drag = state.drag ?: landing?.drag ?: return
    val progress = remember(landing) { Animatable(0f) }
    if (landing != null) {
        LaunchedEffect(landing) {
            try {
                progress.animateTo(1f, tween(LandingMillis, easing = LinearEasing))
            } finally {
                if (state.landing === landing) state.landing = null
            }
        }
    }
    val t = progress.value
    val elapsed = t * LandingMillis
    val movement = SidebarTravel.transform((elapsed / SidebarMoveMillis).coerceAtMost(1f))
    val lift = 1f - Fade.transform(((t - 0.14f) / 0.86f).coerceIn(0f, 1f))
    val old = drag.item
    val density = LocalDensity.current
    if (landing?.origin != null && old !is SidebarItem.Visit && !old.tile && elapsed < OriginFadeMillis) {
        val rect = landing.origin
        SidebarCell(
            old, SidebarSelection.None, source = true, floatingCell = true,
            modifier = Modifier.offset { rect.topLeft }
                .size(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() })
                .alpha(1f - elapsed / OriginFadeMillis).clearAndSetSemantics {},
        )
    }

    // Keep the pointer at the same relative position while changing between a row and a tile.
    val shape = remember(old.key) { Animatable(if (old.tile) 1f else 0f) }
    val overGrid = drag.gridTarget != null
    LaunchedEffect(overGrid, landing) {
        if (landing == null) shape.animateTo(if (overGrid) 1f else 0f, tween(135, easing = SidebarTravel))
    }
    val slot = if (landing != null && destination != null) state.bounds(destination) else null
    val compact = lerp(shape.value, if (destination?.tile == true) 1f else 0f, movement)
    val side = state.grid.side.toFloat()
    val rowWidth = state.width - with(density) { (if (old.nested && !old.tile) 40.dp else 20.dp).toPx() }
    val rowHeight = with(density) { (old.cellHeight - 4.dp).toPx() }
    val startWidth = lerp(rowWidth, side, shape.value)
    val startHeight = lerp(rowHeight, side, shape.value)
    val start = drag.position - Offset(startWidth * drag.grab.x, startHeight * drag.grab.y)
    val width = if (slot == null) startWidth else lerp(startWidth, slot.width.toFloat(), movement)
    val height = if (slot == null) startHeight else lerp(startHeight, slot.height.toFloat(), movement)
    val offset = if (slot == null) start else Offset(
        lerp(start.x, slot.left.toFloat(), movement), lerp(start.y, slot.top.toFloat(), movement)
    )
    val opacity = when {
        landing != null && slot == null -> 1f - movement
        old is SidebarItem.Visit && drag.marker == null -> 0.67f
        else -> 1f
    }
    SidebarCell(
        old, selection, lift = lift, compact = compact, floatingCell = true,
        modifier = Modifier.zIndex(1f).offset { IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) }
            .size(with(density) { width.toDp() }, with(density) { height.toDp() })
            .alpha(opacity).testTag("sidebar-ghost").clearAndSetSemantics {},
    )
    if (landing == null && drag.marker != null && !overGrid) {
        InsertionHint(state, drag.marker, showLabel = old !is SidebarItem.Group)
    }
}

@Composable
private fun InsertionHint(state: SidebarDragState, marker: SidebarMarker, showLabel: Boolean) {
    val slot = state.list.layoutInfo.visibleItemsInfo.find { it.key == marker.key } ?: return
    if (marker.drop is SidebarDrop.Combine) {
        val bounds = state.bounds(marker.drop.target) ?: return
        CombineHint(bounds.top, bounds.height, marker.drop.target.info.title)
        return
    }
    val y = (slot.offset + slot.size * marker.fraction).roundToInt()
    val group = (marker.drop as? SidebarDrop.Inside)?.group
    val color = animateThemeColor(MaterialTheme.colorScheme.primary).value
    Canvas(Modifier.fillMaxWidth().offset { IntOffset(0, y) }.height(2.dp).testTag("sidebar-insertion")) {
        val start = Offset((if (group == null) 13.dp else 33.dp).toPx(), 0f)
        drawLine(color, start, Offset(size.width - 13.dp.toPx(), 0f), 2.dp.toPx())
        drawCircle(color, 3.5.dp.toPx(), start)
    }
    if (!showLabel) return
    Box(
        Modifier.zIndex(2f).fillMaxWidth().padding(horizontal = 10.dp).offset {
            val half = 10.dp.roundToPx()
            IntOffset(0, (y - half).coerceIn(0, (state.height - 2 * half).coerceAtLeast(0)))
        },
        contentAlignment = Alignment.CenterEnd,
    ) {
        DestinationLabel(group?.title ?: "组外")
    }
}

/** Draw above the floating row, anchored to the target even when the pointer moves sideways. */
@Composable
private fun CombineHint(top: Int, height: Int, targetTitle: String) {
    val density = LocalDensity.current
    val rowHeight = with(density) { height.toDp() }
    val below = top < with(density) { 10.dp.toPx() }
    Box(
        Modifier.zIndex(2f).fillMaxWidth().offset { IntOffset(0, top) }.height(rowHeight)
            .padding(horizontal = 10.dp, vertical = 1.dp)
            .testTag("sidebar-combine"),
        contentAlignment = if (below) Alignment.BottomEnd else Alignment.TopEnd,
    ) {
        // Draw the stroke behind the label that straddles the edge.
        Spacer(Modifier.matchParentSize().border(1.5.dp, animateThemeColor(MaterialTheme.colorScheme.primary).value, RoundedCornerShape(8.dp)))
        DestinationLabel(
            "与此元素组合",
            Modifier.padding(end = 8.dp).offset(y = if (below) 10.dp else (-10).dp),
            targetTitle = targetTitle,
        )
    }
}

@Composable
private fun DestinationLabel(text: String, modifier: Modifier = Modifier, targetTitle: String? = null) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.widthIn(max = if (targetTitle == null) 120.dp else 192.dp).height(20.dp)
            .background(animateThemeColor(colors.primary).value, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text, Modifier.testTag("sidebar-destination"),
            color = animateThemeColor(colors.onPrimary).value, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            lineHeight = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        // A straight vertical drag can completely cover the target's own title.
        if (!targetTitle.isNullOrBlank()) {
            Text(
                " · $targetTitle", Modifier.weight(1f, fill = false),
                color = animateThemeColor(colors.onPrimary).value, fontSize = 11.sp, lineHeight = 20.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
