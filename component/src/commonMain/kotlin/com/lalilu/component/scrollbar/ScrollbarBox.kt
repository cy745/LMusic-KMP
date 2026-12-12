package com.lalilu.component.scrollbar

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.recalculateWindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal val LocalScrollbar = staticCompositionLocalOf<
    (@Composable (state: ScrollableState, modifier: Modifier, reverseLayout: Boolean, enabled: Boolean, visible: Boolean) -> Unit)?
> { null }

/**
 * Places a desktop scrollbar over the trailing edge of [content]. The content alone
 * determines the viewport size, even when the scrollbar appears or expands.
 * Pass the same state to the child and apply its supplied modifier to the scrolling viewport.
 * The vertical parts of [contentPadding] keep the track clear of overlaid app controls.
 * Set [visible] to false to hide the thumb while keeping the content scrollable.
 */
@Composable
fun ScrollbarBox(
    state: ScrollableState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    enabled: Boolean = true,
    reverseLayout: Boolean = false,
    visible: Boolean = true,
    content: @Composable (Modifier) -> Unit,
) {
    val scrollbar = LocalScrollbar.current
    if (scrollbar == null) {
        content(modifier)
        return
    }
    Box(modifier, propagateMinConstraints = true) {
        content(Modifier)
        Box(
            Modifier.matchParentSize().padding(
                top = contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding(),
                // Leave the window's resize grip reachable outside the interactive track.
                end = 6.dp,
            ).recalculateWindowInsets().windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top)),
            contentAlignment = Alignment.CenterEnd,
        ) {
            scrollbar(state, Modifier.fillMaxHeight(), reverseLayout, enabled, visible)
        }
    }
}
