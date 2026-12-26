package com.lalilu.lhome.screen

import androidx.compose.animation.animateBounds
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import com.lalilu.component.AdaptiveLookaheadScope
import com.lalilu.component.LocalAdaptiveLayoutParent
import com.lalilu.component.LocalWindowResizeInProgress
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AdaptiveLookaheadTest {
    @Test fun layoutTransitionsRunDuringDragAndDoNotRestartOnRelease() = runDesktopComposeUiTest {
        val resizing = mutableStateOf(false)
        val offset = mutableStateOf(20.dp)
        setContent {
            CompositionLocalProvider(LocalWindowResizeInProgress provides resizing) {
                AdaptiveLookaheadScope {
                    val scope = this
                    Row {
                        Spacer(Modifier.width(offset.value))
                        Box(Modifier.animateBounds(scope, Modifier.width(40.dp))
                            .height(20.dp).testTag("entry"))
                        Box(Modifier.testTag("card").animateContentSize()
                            .width(40.dp).height(offset.value))
                    }
                }
            }
        }
        val entry = onNodeWithTag("entry")
        val card = onNodeWithTag("card")
        entry.assertLeftPositionInRootIsEqualTo(20.dp)
        mainClock.autoAdvance = false
        resizing.value = true
        offset.value = 120.dp
        mainClock.advanceTimeBy(64)
        val left = entry.getUnclippedBoundsInRoot().left
        val height = card.getUnclippedBoundsInRoot().let { it.bottom - it.top }
        assertTrue(height > 20.dp && height < 120.dp, "Expected size transition during resize, got $height")
        assertTrue(left > 20.dp && left < 120.dp, "Expected movement during resize, got $left")
        mainClock.advanceTimeBy(1000)
        entry.assertLeftPositionInRootIsEqualTo(120.dp).assertWidthIsEqualTo(40.dp)
        card.assertHeightIsEqualTo(120.dp)
        resizing.value = false
        repeat(6) {
            mainClock.advanceTimeByFrame()
            entry.assertLeftPositionInRootIsEqualTo(120.dp)
            card.assertHeightIsEqualTo(120.dp)
        }
    }

    @Test fun boundsAnimationsSurviveRepeatedMovesBetweenDetachedSheetParents() = runDesktopComposeUiTest {
        val wide = mutableStateOf(false)
        val width = mutableStateOf(180.dp)
        setContent {
            // A shared-transition root merges nested lookahead scopes, as in App.
            LookaheadScope {
                val page = remember {
                    movableContentOf<Boolean> { parent ->
                        CompositionLocalProvider(LocalAdaptiveLayoutParent provides parent) {
                            AdaptiveLookaheadScope {
                                Text("retained page", Modifier.width(width.value).animateBounds(this))
                            }
                        }
                    }
                }
                key(wide.value) {
                    Box(Modifier.layout { measurable, constraints ->
                        val child = measurable.measure(constraints)
                        layout(child.width, child.height) {
                            withMotionFrameOfReferencePlacement { child.place(0, 0) }
                        }
                    }) { page(wide.value) }
                }
            }
        }
        repeat(6) {
            runOnIdle { width.value = if (it % 2 == 0) 260.dp else 180.dp }
            waitForIdle()
            runOnIdle { wide.value = !wide.value }
            onNodeWithText("retained page").assertIsDisplayed()
        }
    }
}
