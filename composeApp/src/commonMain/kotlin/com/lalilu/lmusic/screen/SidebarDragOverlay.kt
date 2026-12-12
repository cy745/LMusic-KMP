package com.lalilu.lmusic.screen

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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import kotlin.math.abs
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
    if (landing?.originY != null && old !is SidebarItem.Visit && elapsed < OriginFadeMillis) {
        SidebarCell(
            old, SidebarSelection.None, source = true,
            modifier = Modifier.offset { IntOffset(0, landing.originY) }
                .alpha(1f - elapsed / OriginFadeMillis).clearAndSetSemantics {},
        )
    }

    // layoutInfo gives the final slot, independent of the placement animation on its neighbours.
    val slot = if (landing == null) null else state.list.layoutInfo.visibleItemsInfo.find { it.key == landing.targetKey }
    val inset = old.inset + ((destination?.inset ?: old.inset) - old.inset) * movement
    val offset = if (slot == null) drag.offset else Offset(
        lerp(drag.offset.x, 0f, movement), lerp(drag.offset.y, slot.offset.toFloat(), movement)
    )
    var contentWidth by remember { mutableIntStateOf(0) }
    val opacity = when {
        landing != null && slot == null -> 1f - movement
        old is SidebarItem.Visit && drag.marker == null -> 0.67f
        else -> 1f
    }
    SidebarCell(
        old, selection, lift = lift, inset = inset,
        modifier = Modifier.offset { offset.round() }.alpha(opacity).testTag("sidebar-ghost").clearAndSetSemantics {},
        onContentWidth = { contentWidth = it },
    )
    if (landing == null && drag.marker != null) {
        InsertionHint(state, drag, drag.marker, contentWidth)
    }
}

@Composable
private fun InsertionHint(state: SidebarDragState, drag: SidebarDrag, marker: SidebarMarker, contentWidth: Int) {
    val slot = state.list.layoutInfo.visibleItemsInfo.find { it.key == marker.key } ?: return
    val y = slot.offset + slot.size * marker.fraction
    if (marker.drop is SidebarDrop.Combine) {
        CombineHint(slot.offset, slot.size, marker.drop.target.info.title)
        return
    }
    val group = (marker.drop as? SidebarDrop.Inside)?.group
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val left = drag.offset.x + with(density) { (drag.item.inset + 7.dp).toPx() }
    val right = left + contentWidth + with(density) { 12.dp.toPx() }
    val intersects = with(density) {
        abs(y - drag.offset.y - drag.item.cellHeight.toPx() / 2) < (drag.item.cellHeight / 2 - 8.dp).toPx()
    }
    Canvas(Modifier.fillMaxWidth().offset { IntOffset(0, y.roundToInt()) }.height(2.dp).testTag("sidebar-insertion")) {
        val start = (if (group == null) 13.dp else 33.dp).toPx()
        val end = size.width - 13.dp.toPx()
        fun line(from: Float, to: Float) {
            if (to > from) drawLine(colors.primary, Offset(from, 0f), Offset(to, 0f), 2.dp.toPx())
        }
        // Keep the insertion cue out of the moving icon and text.
        if (intersects) {
            line(start, minOf(end, left))
            line(maxOf(start, right), end)
        } else line(start, end)
        val radius = 3.5.dp.toPx()
        if (!intersects || start !in (left - radius)..(right + radius)) {
            drawCircle(colors.primary, radius, Offset(start, 0f))
        }
    }
    if (drag.item is SidebarItem.Group) return
    var badgeWidth by remember { mutableIntStateOf(0) }
    val flip = intersects && right > state.width - badgeWidth - with(density) { 12.dp.toPx() }
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp).offset {
            val half = 10.dp.roundToPx()
            val top = if (flip && left < badgeWidth + half) {
                if (drag.offset.y > 2 * half) drag.offset.y.roundToInt() - 2 * half
                else drag.offset.y.roundToInt() + drag.item.cellHeight.roundToPx()
            } else y.roundToInt() - half
            IntOffset(0, top.coerceIn(0, (state.height - 2 * half).coerceAtLeast(0)))
        },
        contentAlignment = if (flip) Alignment.CenterStart else Alignment.CenterEnd,
    ) {
        DestinationLabel(group?.title ?: "组外", Modifier.onSizeChanged { badgeWidth = it.width })
    }
}

/** Draw above the floating row, anchored to the target even when the pointer moves sideways. */
@Composable
private fun CombineHint(top: Int, height: Int, targetTitle: String) {
    val density = LocalDensity.current
    val rowHeight = with(density) { height.toDp() }
    val below = top < with(density) { 10.dp.toPx() }
    Box(
        Modifier.fillMaxWidth().offset { IntOffset(0, top) }.height(rowHeight)
            .padding(horizontal = 10.dp, vertical = 1.dp)
            .testTag("sidebar-combine"),
        contentAlignment = if (below) Alignment.BottomEnd else Alignment.TopEnd,
    ) {
        // Draw the stroke behind the label that straddles the edge.
        Spacer(Modifier.matchParentSize().border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)))
        DestinationLabel(
            "与此元素组合",
            Modifier.padding(end = 8.dp).offset(y = if (below) 10.dp else (-10).dp),
            targetTitle = targetTitle,
        )
    }
}

@Composable
private fun DestinationLabel(text: String, modifier: Modifier, targetTitle: String? = null) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.widthIn(max = if (targetTitle == null) 120.dp else 192.dp).height(20.dp)
            .background(colors.primary, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text, Modifier.testTag("sidebar-destination"),
            color = colors.onPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            lineHeight = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        // A straight vertical drag can completely cover the target's own title.
        if (!targetTitle.isNullOrBlank()) {
            Text(
                " · $targetTitle", Modifier.weight(1f, fill = false),
                color = colors.onPrimary, fontSize = 11.sp, lineHeight = 20.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
