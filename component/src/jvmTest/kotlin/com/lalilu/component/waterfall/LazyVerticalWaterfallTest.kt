package com.lalilu.component.waterfall

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.lalilu.component.scrollbar.ProvideDesktopScrollbars
import com.lalilu.component.scrollbar.ScrollbarBox
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class LazyVerticalWaterfallTest {
    private data class Entry(val id: Int, val title: String)

    private val entries = List(500) { index ->
        Entry(id = index, title = if (index == 0) "A long multi-line title ".repeat(9) else "Entry $index")
    }

    @Composable
    private fun Fixture(data: List<Entry>, width: Int) {
        CompositionLocalProvider(LocalDensity provides Density(1f)) {
            LookaheadScope {
                LazyVerticalWaterfall(
                    items = data,
                    key = { it.id },
                    columns = { if (it >= 600.dp) 3 else 2 },
                    modifier = Modifier.width(width.dp).height(720.dp).background(Color.Black),
                    spacing = 8.dp,
                ) { entry ->
                    Column(Modifier.fillMaxWidth().testTag("id${entry.id}")) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Color.White))
                        BasicText(entry.title)
                    }
                }
            }
        }
    }

    private fun ComposeUiTest.bounds(id: Int): Rect =
        onNodeWithTag("id$id").fetchSemanticsNode().boundsInRoot

    @Test
    fun mixedHeightLanesStayStableAcrossSinglePixelResizesAndVirtualize() =
        runDesktopComposeUiTest(width = 700, height = 740) {
            val width = mutableStateOf(480)
            setContent { Fixture(entries, width.value) }
            for (pixels in listOf(480, 481, 482, 483, 482, 481, 480)) {
                runOnIdle { width.value = pixels }
                val tall = bounds(0)
                val short = bounds(1)
                assertEquals(tall.left, bounds(2).left)
                assertEquals(short.left, bounds(3).left)
                assertEquals(tall.bottom + 8f, bounds(2).top)
                assertEquals(short.bottom + 8f, bounds(3).top)
                assertTrue(bounds(2).top > bounds(3).top)
            }
            onNodeWithTag("id499").assertDoesNotExist()
            onNode(hasScrollAction()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) {
                it(0f, 20000f)
            }
            waitForIdle()
            onNodeWithTag("id0").assertDoesNotExist()
            val composed = onAllNodes(SemanticsMatcher("item") {
                it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.startsWith("id") == true
            }).fetchSemanticsNodes()
            assertTrue(composed.size in 2..50, "composed=" + composed.size)
            val anchor = composed.first { it.boundsInRoot.left == 0f && it.boundsInRoot.height > 20 }
            val tag = anchor.config[androidx.compose.ui.semantics.SemanticsProperties.TestTag]
            val originalBottom = anchor.boundsInRoot.bottom
            runOnIdle { width.value = 483 }
            val newBottom = onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.bottom
            assertTrue(abs(originalBottom - newBottom) <= 5, "scroll anchor=$tag $originalBottom -> $newBottom")
        }

    @Test
    fun draggingDesktopScrollbarReachesDistantItemsAndReturnsToTheStart() =
        runDesktopComposeUiTest(width = 640, height = 360) {
            val state = ScrollState(0)
            val ids = (0 until 496).toList()
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    ProvideDesktopScrollbars {
                        ScrollbarBox(state, Modifier.fillMaxSize().testTag("albums"), PaddingValues(vertical = 16.dp)) { viewport ->
                            LazyVerticalWaterfall(
                                items = ids, key = { it }, state = state,
                                columns = { 4 }, estimateItemHeight = { 90.dp },
                                modifier = viewport.fillMaxSize(),
                            ) { id -> Box(Modifier.fillMaxWidth().height(90.dp).testTag("album$id")) }
                        }
                    }
                }
            }
            val track = onNodeWithTag("albums")
            fun drag(fromY: Float, toY: Float) {
                track.performMouseInput {
                    moveTo(Offset(width - 10f, 16f + fromY))
                    press()
                    moveTo(Offset(width - 10f, 16f + toY))
                    release()
                }
                waitForIdle()
            }
            val height = track.fetchSemanticsNode().size.height - 32f
            drag(8f, height / 2)
            assertTrue(state.value.toFloat() / state.maxValue in 0.45f..0.55f)
            onNodeWithTag("album0").assertDoesNotExist()
            drag(height / 2, height - 1)
            onNodeWithTag("album495").assertIsDisplayed()
            assertEquals(state.maxValue, state.value)
            drag(height - 8f, 0f)
            onNodeWithTag("album0").assertIsDisplayed()
            assertEquals(0, state.value)
        }

    @Test
    fun scrollingWithinTheMeasuredRangeMovesCardsWithoutRemeasuringTheWaterfall() =
        runDesktopComposeUiTest(width = 660, height = 360) {
            val width = mutableStateOf(650)
            val scroll = ScrollState(0)
            val ids = (0 until 496).toList()
            var measurePasses = 0
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    LookaheadScope {
                        LazyVerticalWaterfall(
                            items = ids, key = { it }, state = scroll,
                            modifier = Modifier.size(width.value.dp, 360.dp),
                            columns = { if (it >= 640.dp) 4 else 3 },
                            spacing = 8.dp,
                            estimateItemHeight = {
                                measurePasses++
                                it + 42.dp
                            },
                        ) { id ->
                            Column(Modifier.fillMaxWidth().testTag("album$id")) {
                                Box(Modifier.fillMaxWidth().aspectRatio(1f))
                                val title = if (id % 5 == 0) "A longer album title that wraps over two lines" else "Album $id"
                                BasicText(title, Modifier.padding(vertical = 10.dp))
                            }
                        }
                    }
                }
            }
            fun visibleAlbums(): Map<String, Float> =
                onAllNodes(SemanticsMatcher("visible album") { node ->
                    val y = node.positionInRoot.y
                    node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)
                        ?.startsWith("album") == true && y < 360 && y + node.size.height > 0
                }).fetchSemanticsNodes().associate {
                    it.config[androidx.compose.ui.semantics.SemanticsProperties.TestTag] to it.positionInRoot.y
                }
            fun scrollFrames(label: String, steps: Int, pixels: Int) {
                var previous = visibleAlbums()
                val initialPasses = measurePasses
                repeat(steps) { frame ->
                    val consumed = runOnIdle { scroll.dispatchRawDelta(pixels.toFloat()) }
                    mainClock.advanceTimeByFrame()
                    val current = visibleAlbums()
                    assertTrue(previous.keys.any { it in current })
                    for ((album, top) in current) {
                        val old = previous[album] ?: continue
                        assertEquals(old - consumed, top, "$label frame=$frame $album")
                    }
                    previous = current
                }
                val passes = measurePasses - initialPasses
                assertTrue(passes < steps / 2, "$label: $passes measure passes in $steps frames")
            }
            mainClock.autoAdvance = false
            scrollFrames("from top", 40, 31)
            scrollFrames("back over measured rows", 24, -23)
            val anchor = visibleAlbums().entries.first { it.value <= 0 }
            runOnIdle { width.value = 630 }
            mainClock.advanceTimeBy(400)
            assertEquals(anchor.value, visibleAlbums()[anchor.key])
        }

    @Test
    fun resizingDeepInTheListKeepsTheSameAlbumAtTheViewportEdge() =
        runDesktopComposeUiTest(width = 780, height = 600) {
            val width = mutableStateOf(722)
            val scroll = ScrollState(0)
            val ids = (0 until 600).toList()
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    LookaheadScope {
                        LazyVerticalWaterfall(
                            items = ids, key = { it }, state = scroll,
                            columns = { if (it >= 720.dp) 4 else 3 },
                            modifier = Modifier.size(width.value.dp, 600.dp),
                            spacing = 4.dp,
                            estimateItemHeight = { it + 30.dp },
                            header = { Box(Modifier.height(37.dp)) },
                        ) { id ->
                            Column(Modifier.fillMaxWidth().testTag("id$id")) {
                                Box(Modifier.fillMaxWidth().aspectRatio(1f))
                                Spacer(Modifier.height((20 + id % 5 * 5).dp))
                            }
                        }
                    }
                }
            }
            repeat(6) {
                runOnIdle { scroll.dispatchRawDelta(4800f) }
                waitForIdle()
            }
            val atTop = onAllNodes(SemanticsMatcher("album crossing the viewport edge") {
                val tag = it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)
                val y = it.positionInRoot.y
                tag?.startsWith("id") == true && y <= 0 && y + it.size.height + 4 > 0
            }).fetchSemanticsNodes().sortedBy { it.positionInRoot.x }
            assertEquals(4, atTop.size)
            val album = atTop.first()
            val tag = album.config[androidx.compose.ui.semantics.SemanticsProperties.TestTag]
            val viewportY = album.positionInRoot.y
            val neighbours = atTop.associate { it.config[androidx.compose.ui.semantics.SemanticsProperties.TestTag] to it.positionInRoot.y }
            assertTrue(tag.removePrefix("id").toInt() > 400)
            mainClock.autoAdvance = false
            for (pixels in listOf(723, 724, 725, 726, 725, 724, 723, 722)) {
                runOnIdle { width.value = pixels }
                mainClock.advanceTimeByFrame()
                for ((id, original) in neighbours) {
                    val y = onNodeWithTag(id).fetchSemanticsNode().positionInRoot.y
                    assertTrue(abs(y - original) <= 3f, "same columns, width=$pixels, $id moved $original -> $y")
                }
            }
            repeat(3) {
                for (pixels in listOf(723, 726, 722, 719, 718, 721, 719, 722)) {
                    runOnIdle { width.value = pixels }
                    mainClock.advanceTimeByFrame()
                    val node = onNodeWithTag(tag).fetchSemanticsNode()
                    assertTrue(abs(node.positionInRoot.y - viewportY) <= 2f,
                        "width=$pixels, $tag expected $viewportY, got ${node.positionInRoot.y}")
                }
            }
            mainClock.advanceTimeBy(400)
            assertEquals(viewportY, onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.y)
            for ((id, original) in neighbours) {
                val y = onNodeWithTag(id).fetchSemanticsNode().positionInRoot.y
                assertTrue(abs(y - original) <= 3f, "round trip, $id moved $original -> $y")
            }
            runOnIdle { scroll.dispatchRawDelta(-1000f) }
            mainClock.advanceTimeByFrame()
            assertTrue(onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.y > viewportY + 990)
        }

    @Test
    fun lastViewportSurvivesAColumnRoundTripAndClampsWhenAlbumsAreRemoved() =
        runDesktopComposeUiTest(width = 500, height = 400) {
            val width = mutableStateOf(400)
            val data = mutableStateOf((0 until 360).toList())
            val scroll = ScrollState(0)
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    LazyVerticalWaterfall(
                        items = data.value, key = { it }, state = scroll,
                        columns = { if (it >= 400.dp) 4 else 3 },
                        modifier = Modifier.size(width.value.dp, 400.dp),
                        contentPadding = PaddingValues(bottom = 20.dp),
                    ) { id -> Box(Modifier.fillMaxWidth().aspectRatio(1f).testTag("id$id")) }
                }
            }
            runOnIdle { scroll.dispatchRawDelta(scroll.maxValue.toFloat()) }
            onNodeWithTag("id359").assertIsDisplayed()
            repeat(3) {
                runOnIdle { width.value = 399 }
                onNodeWithTag("id344").assertIsDisplayed()
                runOnIdle { width.value = 400 }
                onNodeWithTag("id359").assertIsDisplayed()
                runOnIdle { assertEquals(scroll.maxValue, scroll.value) }
            }
            runOnIdle { data.value = data.value.take(40) }
            onNodeWithTag("id39").assertIsDisplayed()
            runOnIdle { scroll.dispatchRawDelta(-scroll.value.toFloat()) }
            onNodeWithTag("id0").assertIsDisplayed()
        }

    @Test
    fun wideResizeUsesTheNewColumnCountOnItsFirstFrame() =
        runDesktopComposeUiTest(width = 700, height = 740) {
            val width = mutableStateOf(452)
            setContent { Fixture(entries, width.value) }
            val oldTop = bounds(2).top
            mainClock.autoAdvance = false
            runOnIdle { width.value = 680 }
            var previousTop = oldTop
            repeat(16) {
                mainClock.advanceTimeByFrame()
                val top = bounds(2).top
                assertTrue(top <= previousTop + 1f, "wrong-way move at frame $it: $previousTop -> $top")
                previousTop = top
            }
            assertEquals(bounds(0).top, bounds(2).top)
        }

    @Test
    fun aColumnChangeCanReverseFromItsDisplayedPosition() =
        runDesktopComposeUiTest(width = 700, height = 740) {
            val width = mutableStateOf(599)
            setContent { Fixture(entries, width.value) }
            val origin = bounds(2)
            mainClock.autoAdvance = false
            runOnIdle { width.value = 601 }
            mainClock.advanceTimeBy(80)
            val outward = bounds(2)
            assertTrue(outward.left in 1f..320f && outward.top < origin.top, "outward=$outward")
            runOnIdle { width.value = 599 }
            mainClock.advanceTimeByFrame()
            val reversed = bounds(2)
            assertTrue(abs(reversed.left - outward.left) < 90f, "outward=$outward reversed=$reversed")
            mainClock.advanceTimeBy(96)
            assertTrue(bounds(2).left < reversed.left)
            mainClock.advanceTimeBy(300)
            assertEquals(origin, bounds(2))
        }

    @Test
    fun deletingInsertingAndSortingAnimateWithStableKeys() =
        runDesktopComposeUiTest(width = 700, height = 740) {
            val data = mutableStateOf(entries.take(8))
            setContent { Fixture(data.value, 480) }
            val old = bounds(1)
            mainClock.autoAdvance = false
            runOnIdle { data.value = data.value.drop(1) }
            mainClock.advanceTimeBy(72)
            // The outgoing white card is still painted, but no longer reacts to input.
            val fading = captureToImage().toPixelMap()[12, 24].red
            assertTrue(fading in 0.01f..0.99f, "exit alpha=$fading")
            assertTrue(bounds(1).left in 1f..(old.left - 1f))
            mainClock.advanceTimeBy(300)
            onNodeWithTag("id0").assertDoesNotExist()
            assertEquals(0f, bounds(1).left)
            runOnIdle { data.value = listOf(entries.first()) + data.value }
            mainClock.advanceTimeBy(64)
            val pixels = captureToImage().toPixelMap()
            // Uncovered part of the newly inserted white cover, over the black page.
            assertTrue(pixels[12, 24].red in 0.01f..0.99f, "insert alpha=" + pixels[12, 24].red)
            mainClock.advanceTimeBy(300)
            assertEquals(1f, captureToImage().toPixelMap()[12, 24].red)
            runOnIdle { data.value = data.value.toMutableList().apply { add(0, removeAt(1)) } }
            mainClock.advanceTimeBy(72)
            assertTrue(bounds(1).left in 1f..(old.left - 1f))
            mainClock.advanceTimeBy(300)
            assertEquals(0f, bounds(1).left)
        }

    @Test
    fun savedCardStateFollowsItsKeyThroughRecyclingAndReordering() =
        runDesktopComposeUiTest(width = 700, height = 740) {
            val data = mutableStateOf(entries)
            setContent {
                LazyVerticalWaterfall(
                    items = data.value,
                    key = { it.id },
                    columns = { 2 },
                    modifier = Modifier.size(480.dp, 720.dp),
                    spacing = 8.dp,
                ) { entry ->
                    val clicks = rememberSaveable { mutableStateOf(0) }
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).testTag("id${entry.id}").clickable { clicks.value++ }) {
                        BasicText("id${entry.id}=${clicks.value}")
                    }
                }
            }
            onNodeWithTag("id0").performClick()
            val scroll = onNode(hasScrollAction())
            scroll.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, 20000f) }
            onNodeWithTag("id0").assertDoesNotExist()
            runOnIdle { data.value = listOf(entries[1], entries[0]) + entries.drop(2) }
            scroll.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, -30000f) }
            onNodeWithTag("id0").assertTextEquals("id0=1")
            onNodeWithTag("id1").assertTextEquals("id1=0")
        }

    @Test
    fun lastItemCanReturnWhileItsExitAndTheEmptyStateAreVisible() =
        runDesktopComposeUiTest(width = 700, height = 740) {
            val data = mutableStateOf(entries.take(1))
            setContent {
                LazyVerticalWaterfall(
                    items = data.value,
                    key = { it.id },
                    columns = { 2 },
                    modifier = Modifier.size(480.dp, 720.dp),
                    header = { BasicText("header") },
                    emptyContent = { BasicText("empty") },
                ) { entry ->
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).testTag("id${entry.id}"))
                }
            }
            mainClock.autoAdvance = false
            runOnIdle { data.value = emptyList() }
            mainClock.advanceTimeBy(64)
            onNodeWithText("empty").assertExists()
            runOnIdle { data.value = entries.take(1) }
            mainClock.advanceTimeBy(300)
            onNodeWithText("empty").assertDoesNotExist()
            onNodeWithTag("id0").assertExists()
            onNodeWithText("header").assertExists()
        }

    @Test
    fun tenThousandItemsComposeOnlyNearTheViewportOnInitialDisplayAndDeepScroll() =
        runDesktopComposeUiTest(width = 300, height = 300) {
            val data = List(10_000) { it }
            val scroll = ScrollState(0)
            val seen = mutableSetOf<Int>()
            val active = mutableSetOf<Int>()
            var peak = 0
            setContent {
                LazyVerticalWaterfall(
                    items = data,
                    key = { it },
                    columns = { 2 },
                    modifier = Modifier.size(300.dp),
                    state = scroll,
                    estimateItemHeight = { 60.dp },
                ) { id ->
                    DisposableEffect(id) {
                        seen.add(id)
                        active.add(id)
                        peak = maxOf(peak, active.size)
                        onDispose { active.remove(id) }
                    }
                    Box(Modifier.fillMaxWidth().height(60.dp).testTag("id$id"))
                }
            }
            onNodeWithTag("id0").assertIsDisplayed()
            runOnIdle { assertTrue(seen.size in 10..30, "initial compositions: $seen") }
            // Jump in one frame. Animated semantic scrolling deliberately visits intermediate items.
            runOnIdle { scroll.dispatchRawDelta(120000f) }
            onNodeWithTag("id4000").assertIsDisplayed()
            onNodeWithTag("id0").assertDoesNotExist()
            runOnIdle {
                assertTrue(0 !in active)
                assertTrue(seen.size < 100, "count including skipped items: " + seen.size)
                assertTrue(peak <= 60, "peak active content: $peak")
            }
        }

    @Test
    fun rtlMirrorsColumnsAndRespectsPaddingSpacingAndMeasuredHeights() =
        runDesktopComposeUiTest(width = 300, height = 200) {
            setContent {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, LocalDensity provides Density(1f)) {
                    LazyVerticalWaterfall(
                        items = listOf(0, 1, 2),
                        key = { it },
                        columns = { 2 },
                        modifier = Modifier.size(300.dp, 200.dp),
                        contentPadding = PaddingValues(start = 10.dp, end = 20.dp, top = 7.dp),
                        spacing = 6.dp,
                        contentType = { it % 2 },
                        header = { Box(Modifier.fillMaxWidth().height(28.dp).testTag("header")) },
                    ) { id ->
                        Box(Modifier.fillMaxWidth().height(if (id == 1) 72.dp else 25.dp).testTag("id$id"))
                    }
                }
            }
            assertEquals(Rect(20f, 7f, 290f, 35f), onNodeWithTag("header").fetchSemanticsNode().boundsInRoot)
            assertEquals(Rect(158f, 41f, 290f, 66f), bounds(0))
            assertEquals(Rect(20f, 41f, 152f, 113f), bounds(1))
            assertEquals(72f, bounds(2).top)
        }

    @Test
    fun snapshotListUpdatesAndExitingContentCannotBeClicked() =
        runDesktopComposeUiTest(width = 200, height = 200) {
            val data = mutableStateListOf("visible")
            var clicks = 0
            setContent {
                LazyVerticalWaterfall(
                    items = data,
                    key = { it },
                    columns = { 1 },
                    modifier = Modifier.size(200.dp).testTag("list"),
                    emptyContent = { Box(Modifier.size(200.dp).testTag("empty")) },
                ) { value ->
                    Box(Modifier.size(200.dp).clickable { clicks++ }.testTag(value))
                }
            }
            onNodeWithTag("visible").performClick()
            mainClock.autoAdvance = false
            runOnIdle { data.clear() }
            mainClock.advanceTimeBy(64)
            onNodeWithTag("empty").assertIsDisplayed()
            onNodeWithTag("list").performTouchInput { click(Offset(40f, 40f)) }
            runOnIdle { assertEquals(1, clicks) }
            runOnIdle { data.add("replacement") }
            mainClock.advanceTimeBy(300)
            onNodeWithTag("visible").assertDoesNotExist()
            onNodeWithTag("replacement").performClick()
            runOnIdle { assertEquals(2, clicks) }
        }

    @Test
    fun removingLastItemWithoutAnEmptySlotPaintsTheExitUntilItFinishes() =
        runDesktopComposeUiTest(width = 120, height = 120) {
            val data = mutableStateOf(listOf(1))
            setContent {
                LazyVerticalWaterfall(
                    items = data.value,
                    key = { it },
                    columns = { 1 },
                    modifier = Modifier.size(120.dp).background(Color.Black),
                ) {
                    Box(Modifier.fillMaxWidth().height(60.dp).background(Color.White))
                }
            }
            mainClock.autoAdvance = false
            runOnIdle { data.value = emptyList() }
            mainClock.advanceTimeBy(72)
            assertTrue(captureToImage().toPixelMap()[20, 20].red in 0.01f..0.99f)
            mainClock.advanceTimeBy(300)
            assertEquals(0f, captureToImage().toPixelMap()[20, 20].red)
        }
}
