package com.lalilu.component.scrollbar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.lalilu.WindowWrapper
import com.lalilu.component.BottomSheetScaffold
import com.lalilu.component.BottomSheetState
import com.lalilu.component.BottomSheetValue
import com.lalilu.component.rememberBottomSheetScaffoldState
import com.lalilu.component.rememberBottomSheetState
import com.lalilu.extensions.SharedContext
import com.lalilu.packed.CoverTitleHeader
import com.lalilu.packed.CoverTitleHeaderVisibility
import com.lalilu.preview.preview
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DesktopScrollbarsTest {
    @Composable
    private fun Window(
        direction: LayoutDirection = LayoutDirection.Ltr,
        onDrag: (Boolean) -> Unit = {},
        content: @Composable () -> Unit,
    ) {
        CompositionLocalProvider(LocalDensity provides Density(1f), LocalLayoutDirection provides direction) {
            MaterialTheme(colorScheme = lightColorScheme(onSurface = Color.Black)) {
                ProvideDesktopScrollbars(onDragChanged = onDrag) {
                    Box(Modifier.fillMaxSize().background(Color.White)) { content() }
                }
            }
        }
    }

    private fun ComposeUiTest.inkAt(y: Int): List<Int> {
        val pixels = onRoot().captureToImage().toPixelMap()
        return (0 until pixels.width).filter { pixels[it, y].red < 0.9f }
    }

    @Test
    fun aHostWithoutDesktopScrollbarsLeavesTheContentEdgeInteractive() =
        runDesktopComposeUiTest(width = 200, height = 160) {
            var clicked = -1
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    ScrollbarLazyColumn(Modifier.fillMaxSize().background(Color.White)) {
                        items(100) { index ->
                            Box(Modifier.fillMaxWidth().height(40.dp).clickable { clicked = index })
                        }
                    }
                }
            }
            assertTrue(inkAt(16).isEmpty())
            onRoot().performMouseInput { click(Offset(190f, 16f)) }
            assertEquals(0, clicked)
        }

    @Test
    fun overflowAndHoverChangeOnlyThePaintAndShortContentRemainsClickable() =
        runDesktopComposeUiTest(width = 200, height = 160) {
            val count = mutableStateOf(2)
            var clicks = 0
            setContent {
                Window {
                    ScrollbarLazyColumn(Modifier.fillMaxSize()) {
                        items(count.value) { index ->
                            Box(Modifier.fillMaxWidth().height(40.dp).testTag("row$index").clickable { clicks++ })
                        }
                    }
                }
            }
            val row = onNodeWithTag("row0")
            val original = row.getUnclippedBoundsInRoot()
            assertTrue(inkAt(16).isEmpty())
            onRoot().performMouseInput { click(Offset(190f, 16f)) }
            assertEquals(1, clicks)
            onRoot().performMouseInput { moveTo(Offset(50f, 16f)) }
            runOnIdle { count.value = 100 }
            waitForIdle()
            assertEquals(original, row.getUnclippedBoundsInRoot())
            assertEquals((191..193).toList(), inkAt(16))
            // This point is outside the idle paint and inside the permanent hit area.
            onRoot().performMouseInput { moveTo(Offset(183f, 16f)) }
            waitForIdle()
            assertEquals((186..193).toList(), inkAt(16))
            assertEquals(original, row.getUnclippedBoundsInRoot())
            // The first pixel of the window's resize border is outside the track.
            onRoot().performMouseInput { moveTo(Offset(194f, 16f)) }
            waitForIdle()
            assertEquals((191..193).toList(), inkAt(16))
            runOnIdle { count.value = 2 }
            waitForIdle()
            assertTrue(inkAt(16).isEmpty())
            assertEquals(original, row.getUnclippedBoundsInRoot())
        }

    @Test
    fun compactCoverTracksLazyReuseAndTheActualPaneWidth() =
        runDesktopComposeUiTest(width = 740, height = 300) {
            val width = mutableStateOf(400.dp)
            val header = CoverTitleHeaderVisibility()
            setContent {
                Window {
                    WindowWrapper(Modifier.width(width.value).fillMaxHeight()) {
                        preview {
                            SharedContext {
                                ScrollbarLazyColumn(
                                    Modifier.fillMaxSize().then(header.viewportModifier),
                                    scrollbarVisible = !header.compactCoverVisible,
                                ) {
                                    item { CoverTitleHeader(title = "Album", visibility = header) }
                                    items(100) { Box(Modifier.height(48.dp).fillMaxWidth()) }
                                }
                            }
                        }
                    }
                }
            }
            runOnIdle { assertTrue(header.compactCoverVisible) }
            val list = onNode(hasScrollToIndexAction())
            list.performScrollToIndex(70)
            runOnIdle { assertFalse(header.compactCoverVisible) }
            list.performScrollToIndex(0)
            runOnIdle { assertTrue(header.compactCoverVisible); width.value = 700.dp }
            runOnIdle { assertFalse(header.compactCoverVisible); width.value = 400.dp }
            runOnIdle { assertTrue(header.compactCoverVisible) }
        }

    @Test
    fun fadingThumbPassesClicksThroughAndFadesWhenTheListStopsOverflowing() =
        runDesktopComposeUiTest(width = 200, height = 160) {
            val show = mutableStateOf(true)
            val count = mutableStateOf(100)
            var clicks = 0
            setContent {
                Window {
                    ScrollbarLazyColumn(Modifier.fillMaxSize(), scrollbarVisible = show.value) {
                        items(count.value) {
                            Box(Modifier.fillMaxWidth().height(40.dp).clickable(interactionSource = null, indication = null) { clicks++ })
                        }
                    }
                }
            }
            fun brightness() = onRoot().captureToImage().toPixelMap()[192, 16].red
            val opaque = brightness()
            assertTrue(opaque < 0.8f)
            mainClock.autoAdvance = false
            fun halfway() = mainClock.advanceTimeBy(80)
            fun finish() = mainClock.advanceTimeBy(240)
            fun assertFading() = assertTrue(brightness() in (opaque + 0.01f)..0.99f)
            runOnIdle { show.value = false }
            halfway()
            assertFading()
            onRoot().performMouseInput { click(Offset(192f, 16f)); moveTo(Offset(50f, 16f)) }
            assertEquals(1, clicks)
            finish()
            assertEquals(1f, brightness())
            runOnIdle { show.value = true }
            halfway()
            assertFading()
            finish()
            assertEquals(opaque, brightness())
            runOnIdle { count.value = 2 }
            halfway()
            assertFading()
            finish()
            assertEquals(1f, brightness())
        }

    @Test
    @OptIn(InternalComposeUiApi::class)
    fun trackClearsTheFloatingTitleBarWithoutDoublingExistingTopPadding() =
        runDesktopComposeUiTest(width = 200, height = 200) {
            val padding = mutableStateOf(0.dp)
            setContent {
                val windowInsets = LocalPlatformWindowInsets.current
                val titleBar = object : PlatformWindowInsets by windowInsets {
                    override val statusBars = PlatformInsets(0, 32, 0, 0)
                }
                CompositionLocalProvider(LocalPlatformWindowInsets provides titleBar) {
                    Window {
                        ScrollbarLazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = padding.value)) {
                            items(100) { Box(Modifier.height(40.dp)) }
                        }
                    }
                }
            }
            assertTrue(inkAt(16).isEmpty())
            assertEquals(3, inkAt(40).size)
            runOnIdle { padding.value = 48.dp }
            waitForIdle()
            assertTrue(inkAt(44).isEmpty())
            assertEquals(3, inkAt(56).size)
        }

    @Test
    @OptIn(InternalComposeUiApi::class)
    fun trackFollowsActualViewportAcrossLookaheadPlacementChanges() =
        runDesktopComposeUiTest(width = 200, height = 200) {
            val viewportTop = mutableStateOf(0.dp)
            setContent {
                val titleBar = object : PlatformWindowInsets by LocalPlatformWindowInsets.current {
                    override val statusBars = PlatformInsets(0, 32, 0, 0)
                }
                CompositionLocalProvider(LocalPlatformWindowInsets provides titleBar) {
                    Window {
                        LookaheadScope {
                            // The predicted destination stays at the top while the actual viewport moves.
                            Box(Modifier.fillMaxSize().layout { measurable, constraints ->
                                val child = measurable.measure(constraints)
                                val top = if (isLookingAhead) 0 else viewportTop.value.roundToPx()
                                layout(child.width, child.height) { child.place(0, top) }
                            }) {
                                ScrollbarLazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp)) {
                                    items(100) { Box(Modifier.height(40.dp)) }
                                }
                            }
                        }
                    }
                }
            }
            for (top in listOf(0, 16, 64, 8, 0)) {
                runOnIdle { viewportTop.value = top.dp }
                waitForIdle()
                val trackTop = maxOf(32, top + 8)
                assertTrue(inkAt(trackTop - 1).isEmpty())
                assertEquals(3, inkAt(trackTop + 4).size)
            }
        }

    @Test
    fun resizingAcrossTheOverflowThresholdKeepsTheSameGridColumns() =
        runDesktopComposeUiTest(width = 200, height = 200) {
            val height = mutableStateOf(180.dp)
            setContent {
                Window {
                    ScrollbarLazyVerticalGrid(
                        GridCells.Adaptive(100.dp), Modifier.fillMaxWidth().height(height.value),
                    ) {
                        items(8) { index ->
                            Box(Modifier.height(40.dp).testTag("cell$index"))
                        }
                    }
                }
            }
            val cell = onNodeWithTag("cell1")
            val original = cell.getUnclippedBoundsInRoot()
            assertEquals(100.dp, original.left)
            assertTrue(inkAt(16).isEmpty())
            repeat(3) {
                runOnIdle { height.value = 120.dp }
                waitForIdle()
                assertEquals(3, inkAt(16).size)
                assertEquals(original, cell.getUnclippedBoundsInRoot())
                runOnIdle { height.value = 180.dp }
                waitForIdle()
                assertTrue(inkAt(16).isEmpty())
                assertEquals(original, cell.getUnclippedBoundsInRoot())
            }
        }

    @Test
    fun fastThumbDragStaysInsideExpandedSheet() = dragInsideSheet(16f)

    @Test
    fun fastTrackDragStaysInsideExpandedSheet() = dragInsideSheet(50f)

    private fun dragInsideSheet(startY: Float) = runDesktopComposeUiTest(width = 300, height = 440) {
        val list = LazyListState()
        lateinit var sheet: BottomSheetState
        setContent {
            Window {
                sheet = rememberBottomSheetState(BottomSheetValue.Expanded)
                BottomSheetScaffold(
                    scaffoldState = rememberBottomSheetScaffoldState(sheet),
                    sheetPeekHeight = 0.dp,
                    sheetContent = {
                        ScrollbarLazyColumn(Modifier.fillMaxSize().padding(start = 60.dp), list) {
                            items(710) { Box(Modifier.fillMaxWidth().height(76.dp)) }
                        }
                    },
                ) {}
            }
        }
        val expanded = runOnIdle { sheet.requireOffset() }
        onRoot().performMouseInput {
            moveTo(Offset(292f, startY))
            press()
            moveTo(Offset(292f, 320f), delayMillis = 8L)
            moveTo(Offset(260f, 400f), delayMillis = 8L)
        }
        runOnIdle {
            assertEquals(expanded, sheet.requireOffset(), "Sheet moved before release")
            assertTrue(list.firstVisibleItemIndex > 0)
        }
        onRoot().performMouseInput { release() }
        runOnIdle { assertEquals(expanded, sheet.requireOffset()) }

        // A new press beside the list can still collapse the sheet.
        onRoot().performMouseInput {
            moveTo(Offset(30f, 60f))
            press()
            moveTo(Offset(30f, 390f))
            release()
        }
        runOnIdle { assertTrue(sheet.isCollapsed) }
    }

    @Test
    fun draggingOutsideTrackStaysExpandedAndDisposalReleasesDrag() =
        runDesktopComposeUiTest(width = 200, height = 160) {
            val visible = mutableStateOf(true)
            val transitions = mutableListOf<Boolean>()
            val state = LazyListState()
            setContent {
                Window(onDrag = { transitions.add(it) }) {
                    if (visible.value) ScrollbarLazyColumn(Modifier.fillMaxSize(), state) {
                        items(200) { Box(Modifier.fillMaxWidth().height(40.dp)) }
                    }
                }
            }
            onRoot().performMouseInput {
                moveTo(Offset(183f, 16f))
                press()
                moveTo(Offset(60f, 78f))
            }
            waitForIdle()
            assertEquals(listOf(true), transitions)
            assertTrue(state.firstVisibleItemIndex in 70..115)
            assertEquals(8, inkAt(78).size)
            onRoot().performMouseInput { release() }
            waitForIdle()
            assertEquals(listOf(true, false), transitions)
            assertEquals(3, inkAt(78).size)
            onRoot().performMouseInput {
                moveTo(Offset(183f, 78f))
                press()
                moveTo(Offset(183f, 95f))
            }
            waitForIdle()
            runOnIdle { visible.value = false }
            waitForIdle()
            assertEquals(listOf(true, false, true, false), transitions)
            onRoot().performMouseInput { release() }
        }

    @Test
    fun gridThumbUsesTrailingEdgeInRtlAndCanReachBothEnds() =
        runDesktopComposeUiTest(width = 200, height = 160) {
            val state = LazyGridState()
            setContent {
                Window(LayoutDirection.Rtl) {
                    ScrollbarLazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), state) {
                        items(300) { Box(Modifier.height(40.dp)) }
                    }
                }
            }
            assertEquals((6..8).toList(), inkAt(16))
            onRoot().performMouseInput {
                moveTo(Offset(15f, 12f))
                press()
                moveTo(Offset(15f, 159f))
                release()
            }
            waitForIdle()
            assertFalse(state.canScrollForward)
            onRoot().performMouseInput {
                moveTo(Offset(15f, 144f))
                press()
                moveTo(Offset(15f, 0f))
                release()
            }
            waitForIdle()
            assertFalse(state.canScrollBackward)
        }

    @Test
    fun fullLineStaggeredItemsStillGetADraggableThumbWhenTheLaneEstimateFits() =
        runDesktopComposeUiTest(width = 200, height = 160) {
            val state = LazyStaggeredGridState()
            setContent {
                Window {
                    ScrollbarLazyVerticalStaggeredGrid(StaggeredGridCells.Fixed(3), Modifier.fillMaxSize(), state) {
                        repeat(3) {
                            item(span = StaggeredGridItemSpan.FullLine) { Box(Modifier.height(80.dp)) }
                        }
                    }
                }
            }
            assertTrue(state.canScrollForward)
            assertEquals(3, inkAt(16).size)
            onRoot().performMouseInput {
                moveTo(Offset(184f, 16f))
                press()
                moveTo(Offset(184f, 159f))
                release()
            }
            waitForIdle()
            assertFalse(state.canScrollForward)
        }

    @Test
    fun staggeredGridWithUnequalHeightsCanSeekAndReachBothEnds() =
        runDesktopComposeUiTest(width = 200, height = 200) {
            val state = LazyStaggeredGridState()
            setContent {
                Window {
                    ScrollbarLazyVerticalStaggeredGrid(
                        StaggeredGridCells.Fixed(2), Modifier.fillMaxSize(), state,
                        contentPadding = PaddingValues(vertical = 8.dp),
                    ) {
                        items(496) { Box(Modifier.height((30 + it % 5 * 8).dp)) }
                    }
                }
            }
            fun drag(from: Int, to: Int) {
                onRoot().performMouseInput {
                    moveTo(Offset(183f, from.toFloat()))
                    press()
                    moveTo(Offset(183f, to.toFloat()))
                    release()
                }
                waitForIdle()
            }
            drag(19, 99)
            assertTrue(state.firstVisibleItemIndex in 180..320)
            drag(99, 191)
            assertFalse(state.canScrollForward)
            drag(182, 8)
            assertFalse(state.canScrollBackward)
        }
}
