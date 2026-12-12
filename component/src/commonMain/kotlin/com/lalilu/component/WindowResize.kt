package com.lalilu.component

import androidx.compose.animation.core.Transition
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/** Set by desktop hosts that handle interactive edge resizing. */
val LocalWindowResizeInProgress = staticCompositionLocalOf<MutableState<Boolean>?> { null }

@Composable
fun LazyItemScope.animateDetailItem(coverLayout: Transition<Boolean>): Modifier {
    val resizing = LocalWindowResizeInProgress.current ?: return Modifier.animateItem()
    // The cover may still be changing height after mouse-up. Rows follow its measured
    // height each frame until the last spring settles, then resume normal reorders.
    return if (resizing.value || coverLayout.currentState != coverLayout.targetState || coverLayout.isRunning) {
        Modifier
    } else {
        Modifier.animateItem()
    }
}
