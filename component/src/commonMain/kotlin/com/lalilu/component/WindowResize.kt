package com.lalilu.component

import androidx.compose.animation.core.Transition
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/** Set by desktop hosts that handle interactive edge resizing. */
val LocalWindowResizeInProgress = staticCompositionLocalOf<MutableState<Boolean>?> { null }

@Composable
fun LazyItemScope.animateDetailItem(coverLayout: Transition<Boolean>): Modifier =
    if (followCoverResize(coverLayout)) Modifier else Modifier.animateItem()

@Composable
fun LazyGridItemScope.animateDetailItem(coverLayout: Transition<Boolean>?): Modifier =
    if (followCoverResize(coverLayout)) Modifier else Modifier.animateItem()

@Composable
private fun followCoverResize(coverLayout: Transition<Boolean>?): Boolean {
    val resizing = LocalWindowResizeInProgress.current ?: return false
    // The cover may still be changing height after mouse-up. Rows follow its measured
    // height each frame until the last spring settles, then resume normal reorders.
    return resizing.value || (coverLayout != null &&
        (coverLayout.currentState != coverLayout.targetState || coverLayout.isRunning))
}
