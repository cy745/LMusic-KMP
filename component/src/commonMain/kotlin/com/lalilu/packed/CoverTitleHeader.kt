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
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutBoundsHolder
import androidx.compose.ui.layout.layoutBounds
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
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
    val adaptiveWidth by layoutTransition.animateDp(label = "Cover width") { wide ->
        if (wide) 250.dp else WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND.dp
    }
    val clipRadius by layoutTransition.animateDp(label = "Cover radius") { wide ->
        if (wide) 12.dp else 0.dp
    }

    val currentTitleContent = rememberUpdatedState(titleContent)
    val currentSubtitleContent = rememberUpdatedState(subtitleContent)
    val currentExtraContent = rememberUpdatedState(extraContent)
    val titleContent = remember {
        movableContentOf { modifier: Modifier, atColumn: Boolean ->
            Column(
                modifier = modifier,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                currentTitleContent.value(
                    Modifier.padding(top = 8.dp)
                        .sharedBoundsV2(key = "TITLE")
                )

                currentSubtitleContent.value(
                    Modifier.sharedBoundsV2("SUBTITLE")
                )

                currentExtraContent.value?.invoke(this, Modifier)
            }
        }
    }

    val atLeastMedium = layoutTransition.targetState

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(top = paddingTop)
                .padding(horizontal = paddingHorizontal),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SharedCoverImage(
                modifier = Modifier
                    .width(adaptiveWidth)
                    .aspectRatio(1f)
                    .then(if (atLeastMedium || visibility == null) Modifier else visibility.coverModifier)
                    .sharedElementV2("COVER")
                    .clip(RoundedCornerShape(clipRadius))
                    .border(
                        width = 1f.dp,
                        color = MaterialTheme.colorScheme.onBackground.copy(0.2f),
                        shape = RoundedCornerShape(clipRadius)
                    ),
                model = coverData,
                contentDescription = null,
                contentScale = ContentScale.Crop
            )
            if (atLeastMedium) {
                titleContent(
                    Modifier.weight(1f)
                        .padding(start = 32.dp),
                    false
                )
            }
        }

        if (!atLeastMedium) {
            titleContent(
                Modifier.fillMaxWidth()
                    .padding(top = 16.dp)
                    .padding(horizontal = 16.dp),
                true
            )
        }
    }
}
