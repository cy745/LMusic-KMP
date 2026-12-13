package com.lalilu.lmusic.screen

import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import com.lalilu.component.PointerPopupPositionProvider
import kotlinx.coroutines.delay

@Composable
internal fun SidebarGrid(
    row: SidebarItem.Grid,
    geometry: SidebarGridGeometry,
    slot: Int?,
    sourceKey: String?,
    landingKey: String?,
    showTooltips: Boolean,
    selection: (SidebarItem.Pin) -> SidebarSelection,
    open: (SidebarPin) -> Unit,
    menu: (SidebarItem.Pin) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val side = with(density) { geometry.side.toDp() }
    val preview = remember(row.group, slot, sourceKey) {
        slot?.let { row.group.gridPreview(sourceKey?.removePrefix("pin:"), it) }
    }
    val positions = remember(preview) { preview?.mapIndexed { index, pin -> pin?.key to index }?.toMap() }
    val height = with(density) { geometry.height(preview?.size ?: row.tiles.size).toDp() }
    Box(modifier.fillMaxWidth().height((height - 4.dp).coerceAtLeast(0.dp)).testTag("sidebar-${row.key}")) {
        if (slot != null) {
            Spacer(Modifier.offset { geometry.offset(slot) }.size(side).testTag("sidebar-slot")
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), RoundedCornerShape(7.dp)))
        }
        row.tiles.forEachIndexed { index, tile ->
            key(tile.key) {
                val landing = tile.key == landingKey
                val hidden = landing || slot != null && tile.key == sourceKey
                // The overlay owns the landing animation. Keep the invisible hit target
                // at its final cell so it cannot intercept a click on a neighbour.
                val target = geometry.offset(positions?.get(tile.key) ?: index)
                val offset = if (landing) null else animateIntOffsetAsState(target, tween(180, easing = SidebarTravel))
                val interactions = remember { MutableInteractionSource() }
                val hovered by interactions.collectIsHoveredAsState()
                val cursor = remember { mutableStateOf(IntOffset.Zero) }
                Box(Modifier.offset { offset?.value ?: target }.size(side).alpha(if (hidden) 0f else 1f).trackTooltipPointer(cursor)) {
                    SidebarCell(
                        tile, selection(tile), source = tile.key == sourceKey, interactions = interactions,
                        modifier = Modifier.fillMaxSize().testTag("sidebar-${tile.key}").semantics {
                            contentDescription = listOfNotNull(tile.info.title, tile.info.subtitle).joinToString(" · ")
                            onLongClick("更多操作") { menu(tile); true }
                        },
                        onClick = { open(tile.pin) },
                    )
                    if (showTooltips && hovered && !hidden) {
                        SidebarTooltip(tile.info, cursor)
                    }
                }
            }
        }
    }
}

private fun Modifier.trackTooltipPointer(cursor: MutableState<IntOffset>): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            // Observe without consuming the sidebar's drag, click or long-press gestures.
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Enter || event.type == PointerEventType.Move) {
                event.changes.firstOrNull()?.let { cursor.value = it.position.round() }
            }
        }
    }
}

@Composable
private fun SidebarTooltip(info: SidebarRowInfo, cursor: State<IntOffset>) {
    var visible by remember(info) { mutableStateOf(false) }
    LaunchedEffect(info) {
        delay(400)
        visible = true
    }
    if (visible) {
        val density = LocalDensity.current
        val position = remember(density, cursor) {
            with(density) {
                PointerPopupPositionProvider(
                    gap = IntOffset(8.dp.roundToPx(), 16.dp.roundToPx()),
                    margin = 4.dp.roundToPx(),
                ) { cursor.value }
            }
        }
        Popup(popupPositionProvider = position) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(7.dp), shadowElevation = 4.dp,
                modifier = Modifier.widthIn(max = 256.dp).testTag("sidebar-tooltip"),
            ) { SidebarItemDescription(info, Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) }
        }
    }
}

@Composable
internal fun SidebarItemDescription(info: SidebarRowInfo, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(info.title, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
        info.subtitle?.let {
            Text(it, fontSize = 11.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun SidebarAddHome(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.testTag("sidebar-add-home").height(38.dp).clip(RoundedCornerShape(7.dp))
            .background(colors.onSurface.copy(alpha = 0.06f)).clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text("+", color = colors.onSurfaceVariant, fontSize = 16.sp)
        Text("添加首页", color = colors.onSurfaceVariant, fontSize = 13.sp)
    }
}
