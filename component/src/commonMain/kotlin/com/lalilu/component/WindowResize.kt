package com.lalilu.component

import androidx.compose.animation.core.Transition
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/** False only when the host is hidden or minimized. Losing focus still permits animation. */
val LocalWindowActive = androidx.compose.runtime.compositionLocalOf { true }

/** Set by desktop hosts that handle interactive edge resizing. */
val LocalWindowResizeInProgress = staticCompositionLocalOf<MutableState<Boolean>?> { null }

@Composable
fun rememberGridPlacementEnabled(width: Int): Boolean {
    // 最大化或侧栏变化也能触发换列，此时没有窗口拖拽信号。
    var previousWidth by remember { mutableIntStateOf(width) }
    if (LocalWindowResizeInProgress.current?.value == true) return false
    if (width == previousWidth) return true
    SideEffect { previousWidth = width }
    return false
}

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
