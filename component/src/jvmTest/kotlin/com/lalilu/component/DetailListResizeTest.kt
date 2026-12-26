package com.lalilu.component

import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.lalilu.WindowWrapper
import com.lalilu.extensions.SharedContext
import com.lalilu.packed.CoverTitleHeader
import com.lalilu.packed.rememberCoverLayoutTransition
import com.lalilu.preview.preview
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DetailListResizeTest {
    @Test
    fun hostsWithoutAResizeProviderKeepReorderAnimationsDuringACoverTransition() =
        runDesktopComposeUiTest(width = 160, height = 120) {
            val wide = mutableStateOf(false)
            val songs = mutableStateOf(listOf(Color.Red, Color.Blue))
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    val cover = updateTransition(wide.value, label = "Cover layout")
                    val width = cover.animateDp(transitionSpec = { tween(400) }) { if (it) 80.dp else 40.dp }
                    LazyColumn {
                        item { Spacer(Modifier.width(width.value).height(16.dp)) }
                        items(songs.value, key = { it.value.toString() }) { color ->
                            Spacer(animateDetailItem(cover).size(40.dp).background(color))
                        }
                    }
                }
            }
            waitForIdle()
            mainClock.autoAdvance = false
            fun firstSongTop(): Int {
                val pixels = onRoot().captureToImage().toPixelMap()
                return (0 until pixels.height).first { pixels[8, it] == Color.Red }
            }
            assertEquals(16, firstSongTop())
            runOnIdle { wide.value = true }
            mainClock.advanceTimeBy(32)
            runOnIdle { songs.value = songs.value.reversed() }
            mainClock.advanceTimeBy(48)
            assertTrue(firstSongTop() in 17 until 56)
            mainClock.advanceTimeBy(1000)
            assertEquals(56, firstSongTop())
        }

    @Test
    fun songsFollowTheCoverOnEachResizeFrameAndStillAnimateWhenReordered() =
        runDesktopComposeUiTest(width = 680, height = 860) {
            val resizing = mutableStateOf(false)
            val width = mutableStateOf(350.dp)
            val first = Color(0xFF805126)
            val last = Color(0xFF279AB1)
            val rows = mutableStateOf(listOf(first, Color.Blue, last))
            setContent {
                CompositionLocalProvider(LocalWindowResizeInProgress provides resizing, LocalDensity provides Density(1f)) {
                    LookaheadScope {
                        WindowWrapper(Modifier.width(width.value).fillMaxHeight()) {
                            preview {
                                SharedContext {
                                    val coverLayout = rememberCoverLayoutTransition()
                                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        item {
                                            Column {
                                                CoverTitleHeader(title = "Artist", layoutTransition = coverLayout)
                                                Spacer(Modifier.fillMaxWidth().height(2.dp).background(Color.Green))
                                            }
                                        }
                                        items(rows.value, key = { it.value.toString() }) { color ->
                                            Spacer(animateDetailItem(coverLayout).size(100.dp, 32.dp).background(color))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            waitForIdle()
            mainClock.autoAdvance = false
            fun rowPositions(color: Color): Pair<Int, Int> {
                val pixels = onRoot().captureToImage().toPixelMap()
                val headerBottom = (0 until pixels.height).last { pixels[160, it] == Color.Green }
                val rowTop = (0 until pixels.height).first { pixels[8, it] == color }
                return headerBottom to rowTop
            }

            fun checkGap(color: Color, frame: String): Int {
                val (headerBottom, rowTop) = rowPositions(color)
                assertEquals(4, rowTop - headerBottom - 1, frame)
                return headerBottom
            }

            checkGap(first, "before resize")
            runOnIdle { resizing.value = true }
            // A slow drag reverses direction without a mouse-up or a layout breakpoint.
            val widening = (355..415 step 5).toList()
            val tracking = (widening + (410 downTo 350 step 5)).map { w ->
                runOnIdle { width.value = w.dp }
                mainClock.advanceTimeByFrame()
                checkGap(first, "continuous drag to ${w}dp")
            }
            assertTrue(tracking.take(widening.size).zipWithNext().all { (a, b) -> b > a }, "cover follows widening")
            assertTrue(tracking.drop(widening.lastIndex).zipWithNext().all { (a, b) -> b < a }, "cover follows narrowing")
            for (w in listOf(400, 315, 465, 605, 620, 540, 385, 610)) {
                runOnIdle { width.value = w.dp }
                mainClock.advanceTimeByFrame()
                checkGap(first, "pane width ${w}dp")
            }
            runOnIdle { resizing.value = false }
            val afterRelease = List(45) {
                mainClock.advanceTimeByFrame()
                checkGap(first, "release at the compact/medium breakpoint, frame $it")
            }
            assertTrue(afterRelease.distinct().size > 4, "the cover must keep animating after mouse-up")
            assertTrue(afterRelease.first() - afterRelease.last() > 100, "the cover shrinks to its wide layout")

            runOnIdle { resizing.value = true; width.value = 560.dp }
            val whileDragging = List(6) {
                mainClock.advanceTimeByFrame()
                checkGap(first, "wide to compact, frame $it")
            }
            assertTrue(whileDragging.distinct().size > 2, "the cover must animate during the gesture")
            assertTrue(whileDragging.last() - whileDragging.first() > 20, "the cover grows during the gesture")
            runOnIdle { width.value = 640.dp }
            mainClock.advanceTimeByFrame()
            checkGap(first, "reversed before mouse-up")
            runOnIdle { resizing.value = false }
            repeat(40) {
                mainClock.advanceTimeByFrame()
                checkGap(first, "reversed spring after mouse-up, frame $it")
            }
            mainClock.advanceTimeBy(1000)
            checkGap(first, "settled")

            runOnIdle { rows.value = rows.value.reversed() }
            mainClock.advanceTimeBy(48)
            val (headerBottom, rowTop) = rowPositions(first)
            assertTrue(rowTop - headerBottom - 1 in 5 until 76, "sorting should move the first song over several frames")
            runOnIdle { resizing.value = true; width.value = 440.dp }
            mainClock.advanceTimeByFrame()
            checkGap(last, "resizing interrupts an in-flight reorder")
        }
}
