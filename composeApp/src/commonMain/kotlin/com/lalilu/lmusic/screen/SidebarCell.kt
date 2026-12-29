package com.lalilu.lmusic.screen

import androidx.compose.animation.core.animateFloatAsState
import com.lalilu.animateThemeColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal enum class SidebarSelection { None, Primary, Subdued }

internal val SidebarItem.inset get() = if (nested) 30.dp else 10.dp
internal val SidebarItem.cellHeight get() = when (this) {
    is SidebarItem.Group -> 40.dp
    is SidebarItem.Pin -> if (info.subtitle == null) 44.dp else 50.dp
    is SidebarItem.Visit -> if (info.subtitle == null) 44.dp else 50.dp
    else -> error("Only navigation rows can be dragged")
}

/** The same content is used at rest, under the pointer, and throughout the landing. */
@Composable
internal fun SidebarCell(
    row: SidebarItem,
    selection: SidebarSelection,
    modifier: Modifier = Modifier,
    source: Boolean = false,
    highlighted: Boolean = false,
    compact: Float = if (row.tile) 1f else 0f,
    floatingCell: Boolean = false,
    bottomGap: Dp = 4.dp,
    onMenu: (() -> Unit)? = null,
    interactions: MutableInteractionSource = remember { MutableInteractionSource() },
    lift: Float = 0f,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val hovered by interactions.collectIsHoveredAsState()
    val accent = !source && selection == SidebarSelection.Primary
    val selectionFill = if (accent) animateThemeColor(colors.primaryContainer) else null
    val selectionInk = if (accent) animateThemeColor(colors.onPrimaryContainer) else null
    val base = when {
        selectionFill != null -> selectionFill.value
        source || selection == SidebarSelection.Subdued -> colors.scrim.copy(alpha = 0.18f)
        compact > 0f -> colors.onSurface.copy(alpha = compact * if (hovered) 0.1f else 0.055f)
        else -> Color.Transparent
    }
    val shape = RoundedCornerShape((7 + lift).dp)
    val floating = colors.onSurface.copy(alpha = 0.06f).compositeOver(colors.surfaceContainerHighest).copy(alpha = 0.93f)
    // A transparent black endpoint would tint the last frames of the landing.
    val fill = if (base == Color.Transparent) floating.copy(alpha = floating.alpha * lift) else lerp(base, floating, lift)
    val decoration = if (lift > 0f) {
        floatingShadow(shape, lift)
            .border(1.dp, colors.onSurface.copy(alpha = 0.09f * lift), shape)
    } else if (compact > 0f && (hovered || accent)) {
        Modifier.border(1.dp, colors.primary.copy(alpha = if (accent) 1f else 0.6f), shape)
    } else Modifier
    val indication = if (source) null else LocalIndication.current
    val interaction = when {
        onClick == null -> Modifier
        row is SidebarItem.Group -> Modifier.clickable(interactionSource = interactions, indication = indication, onClick = onClick)
        else -> Modifier.selectable(
            selected = selection != SidebarSelection.None,
            interactionSource = interactions, indication = indication, onClick = onClick,
        )
    }
    val frame = if (floatingCell || row.tile) Modifier else Modifier.fillMaxWidth()
        .height(row.cellHeight - 4.dp + bottomGap).padding(start = row.inset, end = 10.dp, bottom = bottomGap)
    Row(
        modifier.then(frame).then(decoration).clip(shape).background(fill).then(interaction)
            .padding(horizontal = if (compact == 1f) 0.dp else 10.dp - 5.dp * compact),
        horizontalArrangement = if (compact == 1f) Arrangement.Center else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (row is SidebarItem.Group) {
            val tint = when {
                highlighted -> colors.primary
                source -> colors.onSurfaceVariant.copy(alpha = 0.65f)
                else -> colors.onSurfaceVariant.copy(alpha = 0.84f)
            }
            Text(row.group.title, Modifier.weight(1f).semantics {
                stateDescription = if (row.group.collapsed) "已收起" else "已展开"
            }, style = MaterialTheme.typography.labelMedium, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = tint)
            if (hovered && onMenu != null) {
                Box(Modifier.size(28.dp).clip(RoundedCornerShape(5.dp))
                    .clickable(onClickLabel = "分组选项", onClick = onMenu), contentAlignment = Alignment.Center) {
                    Text("⋯", color = tint, fontSize = 16.sp)
                }
            }
            val angle by animateFloatAsState(if (row.group.collapsed) -90f else 0f)
            Canvas(Modifier.size(16.dp).rotate(angle)) {
                val center = Offset(size.width / 2, size.height * 0.62f)
                val delta = size.width * 0.23f
                for (side in listOf(-1, 1)) {
                    drawLine(tint, center, center + Offset(side * delta, -delta), 1.4.dp.toPx(), StrokeCap.Round)
                }
            }
            return@Row
        }
        val info = when (row) {
            is SidebarItem.Pin -> row.info
            is SidebarItem.Visit -> row.info
            else -> return@Row
        }
        val text = lerp(selectionInk?.value ?: colors.onSurface, colors.onSurface, lift)
        val secondary = lerp(selectionInk?.value ?: colors.onSurfaceVariant, colors.onSurfaceVariant, lift)
        val alpha = if (source) 0.73f else 1f
        if (info.icon != null || info.cover != null || compact > 0f) {
            SidebarArtwork(info, secondary.copy(alpha = alpha), compact)
            if (compact == 1f) return@Row
            Spacer(Modifier.width(5.dp))
        }
        Column(Modifier.weight(1f, fill = false).alpha(1f - compact)) {
            Text(info.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium, color = text.copy(alpha = alpha))
            if (info.subtitle != null) {
                Text(info.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall,
                    fontSize = 9.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal, color = secondary.copy(alpha = alpha * if (accent) 0.88f else 0.60f))
            }
        }
    }
}

@Composable
private fun floatingShadow(shape: RoundedCornerShape, lift: Float): Modifier {
    // An elevation shadow extends under the row and shows through its fading fill.
    // Reuse the lifted shadow, fading only its opacity outside the current outline.
    val context = LocalGraphicsContext.current.shadowContext
    val painter = remember(context) {
        context.createDropShadowPainter(
            RoundedCornerShape(8.dp),
            Shadow(radius = 6.dp, color = Color.Black, offset = DpOffset(0.dp, 2.dp)),
        )
    }
    return Modifier.drawWithCache {
        val outline = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        onDrawBehind {
            clipPath(outline, ClipOp.Difference) {
                with(painter) { draw(size, alpha = 0.36f * lift) }
            }
        }
    }
}
