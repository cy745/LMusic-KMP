package com.lalilu.packed

import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutBoundsHolder
import androidx.compose.ui.layout.layoutBounds
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import com.lalilu.atLeastMedium
import com.lalilu.extensions.SharedContextScope
import com.lalilu.extensions.SharedCoverImage

/** Attach [viewportModifier] to the scrolling viewport containing the header. */
class CoverTitleHeaderVisibility {
    private val viewport = LayoutBoundsHolder()
    val viewportModifier = Modifier.layoutBounds(viewport)
    var compactCoverVisible by mutableStateOf(false)
        private set

    internal val coverModifier = Modifier.onVisibilityChanged(minFractionVisible = 0f, viewportBounds = viewport) {
        compactCoverVisible = it
    }
}

@Composable
fun rememberCoverLayoutTransition(): Transition<Boolean> =
    updateTransition(currentWindowAdaptiveInfo().windowSizeClass.atLeastMedium(), label = "Cover layout")

@Composable
fun SharedContextScope.CoverTitleHeader(
    modifier: Modifier = Modifier,
    coverData: Any? = null,
    title: String = "",
    subtitle: String? = null,
    visibility: CoverTitleHeaderVisibility? = null,
    layoutTransition: Transition<Boolean> = rememberCoverLayoutTransition(),
    wideHorizontalPadding: Dp = 40.dp,
    titleContent: @Composable (Modifier) -> Unit = {
        Text(
            modifier = it,
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.onBackground,
        )
    },
    subtitleContent: @Composable (Modifier) -> Unit = {
        if (subtitle != null) {
            Text(
                modifier = it,
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onBackground),
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    },
    extraContent: (@Composable ColumnScope.(Modifier) -> Unit)? = null
) {
    val statusBar = WindowInsets.statusBars.asPaddingValues()
    val paddingTop by layoutTransition.animateDp(label = "Cover top padding") { wide ->
        if (wide) statusBar.calculateTopPadding() + 16.dp else 0.dp
    }
    val paddingHorizontal by layoutTransition.animateDp(label = "Cover horizontal padding") { wide ->
        if (wide) wideHorizontalPadding else 0.dp
    }
    val wideCoverWidth = 250.dp
    val adaptiveWidth by layoutTransition.animateDp(label = "Cover width") { wide ->
        if (wide) wideCoverWidth else WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND.dp
    }
    val clipRadius by layoutTransition.animateDp(label = "Cover radius") { wide ->
        if (wide) 12.dp else 0.dp
    }

    Layout(
        modifier = modifier.fillMaxWidth().clipToBounds(),
        content = {
            SharedCoverImage(
                modifier = Modifier
                    .then(if (layoutTransition.targetState || visibility == null) Modifier else visibility.coverModifier)
                    .sharedElementV2("COVER")
                    .clip(RoundedCornerShape(clipRadius))
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.onBackground.copy(0.2f),
                        shape = RoundedCornerShape(clipRadius)
                    ),
                model = coverData,
                contentDescription = null,
                contentScale = ContentScale.Crop
            )
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                titleContent(Modifier.padding(top = 8.dp).sharedBoundsV2(key = "TITLE"))
                subtitleContent(Modifier.sharedBoundsV2("SUBTITLE"))
                extraContent?.invoke(this, Modifier)
            }
        }
    ) { (cover, details), constraints ->
        val wide = layoutTransition.targetState
        val width = constraints.maxWidth
        val top = paddingTop.roundToPx()
        val start = paddingHorizontal.roundToPx()
        val size = minOf(adaptiveWidth.roundToPx(), width - 2 * start).coerceAtLeast(0)
        val image = cover.measure(Constraints.fixed(size, size))

        // 封面收窄时按最终列宽测量标题，让文字随封面移入，避免逐字换行把歌曲挤出视口。
        val inset = 16.dp.roundToPx()
        val gap = 32.dp.roundToPx()
        val reserved = if (wide) {
            2 * wideHorizontalPadding.roundToPx() + wideCoverWidth.roundToPx() + gap
        } else {
            2 * inset
        }
        val text = details.measure(Constraints.fixedWidth((width - reserved).coerceAtLeast(0)))
        val height = if (wide) maxOf(image.height, text.height) else image.height + inset + text.height
        layout(width, constraints.constrainHeight(top + height)) {
            if (wide) {
                image.placeRelative(start, top + (height - image.height) / 2)
                text.placeRelative(start + image.width + gap, top + (height - text.height) / 2)
            } else {
                image.placeRelative(start, top)
                text.placeRelative(inset, top + image.height + inset)
            }
        }
    }
}
