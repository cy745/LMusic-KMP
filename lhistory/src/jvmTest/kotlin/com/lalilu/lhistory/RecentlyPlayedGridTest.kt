package com.lalilu.lhistory

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.lalilu.WindowWrapper
import com.lalilu.lmedia.domain.model.LAudio
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class RecentlyPlayedGridTest {
    private fun gridTest(checkGrid: ComposeUiTest.(MutableIntState, MutableList<LAudio>) -> Unit) =
        runDesktopComposeUiTest(width = 1800, height = 1200) {
            val widthPx = mutableIntStateOf(1303)
            val songs = listOf(
                "君に最後の口づけを" to "majiko",
                "Friend" to "HoneyComeBear",
                "Flicker" to "Porter Robinson",
                "Astronomy" to "Empty old City",
                "風のたより" to "tayori",
            ).mapIndexed { index, (title, artist) ->
                LAudio(id = "$index", title = title, subtitle = artist, mediaSourceName = "local")
            }.toMutableStateList()
            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(2f),
                    LocalInspectionMode provides true,
                ) {
                    MaterialTheme {
                        WindowWrapper(Modifier.width((widthPx.intValue / 2f).dp)) {
                            RecentlyPlayedGrid(songs, onPlay = {}, onNavigateToDetail = { _, _ -> })
                        }
                    }
                }
            }

            checkGrid(widthPx, songs)
        }

    @Test
    fun differentSongAndArtistLengthsDoNotChangeColumnWidths() =
        gridTest { widthPx, songs ->
            fun check(width: Int, columns: Int, inset: Int) {
                runOnIdle { widthPx.intValue = width }
                val cells = songs.map { onNodeWithText(it.title).fetchSemanticsNode().boundsInRoot }
                val widths = cells.map { it.width }
                assertTrue(widths.max() - widths.min() <= 1f, "width=$width, cells=$widths")
                assertEquals(inset.toFloat(), cells.first().left)
                assertEquals((width - inset).toFloat(), cells[columns - 1].right)
                assertEquals(cells.first().left, cells[columns].left)
                assertTrue(cells[columns].top > cells.first().top)
            }

            check(width = 1303, columns = 2, inset = 3)
            check(width = 1680, columns = 3, inset = 13)
            check(width = 780, columns = 1, inset = 0)
        }

    @Test
    fun playingAnotherSongAnimatesTheCardsToTheirNewSlots() =
        gridTest { _, songs ->
            val first = songs[0].title
            val third = songs[2].title
            fun bounds(title: String) = onNodeWithText(title).fetchSemanticsNode().boundsInRoot
            waitForIdle()
            mainClock.autoAdvance = false
            val start = bounds(third)
            runOnIdle { songs.add(0, songs.removeAt(2)) }
            mainClock.advanceTimeBy(80)
            val moving = bounds(third)
            val displaced = bounds(first)
            mainClock.advanceTimeBy(1000)
            val end = bounds(third)
            assertEquals(0f, end.top)
            assertTrue(moving.top > end.top && moving.top < start.top, "$start → $moving → $end")
            assertTrue(displaced.left > start.left && displaced.left < bounds(first).left)
        }

    @Test
    fun changingColumnsKeepsAnInFlightReorderMoving() =
        gridTest { widthPx, songs ->
            val third = songs[2].title
            fun top() = onNodeWithText(third).fetchSemanticsNode().boundsInRoot.top
            waitForIdle()
            mainClock.autoAdvance = false
            val start = top()
            runOnIdle { songs.add(0, songs.removeAt(2)) }
            mainClock.advanceTimeBy(64)
            val moving = top()
            runOnIdle { widthPx.intValue = 1680 }
            mainClock.advanceTimeBy(48)
            val afterWrap = top()
            assertTrue(start > moving && moving > afterWrap && afterWrap > 0f, "$start → $moving → $afterWrap")
            mainClock.advanceTimeBy(1000)
            assertEquals(0f, top())
        }

    @Test
    fun cardsFollowEachResizeFrameAndAnimateWhenChangingRows() =
        gridTest { widthPx, songs ->
            fun cell(index: Int) = onNodeWithText(songs[index].title).fetchSemanticsNode().boundsInRoot
            runOnIdle { widthPx.intValue = 1800 }
            waitForIdle()
            mainClock.autoAdvance = false
            for (width in 1792 downTo 1696 step 8) {
                runOnIdle { widthPx.intValue = width }
                mainClock.advanceTimeByFrame()
                assertEquals(cell(0).left, width - cell(2).right, 1f, "width=$width")
            }

            fun wrap(index: Int, newWidth: Int) {
                val before = cell(index)
                runOnIdle { widthPx.intValue = newWidth }
                mainClock.advanceTimeBy(80)
                val moving = cell(index)
                mainClock.advanceTimeBy(1000)
                val end = cell(index)
                assertTrue(moving.left > end.left && moving.left < before.left, "$before → $moving → $end")
                assertTrue(moving.top > before.top && moving.top < end.top, "$before → $moving → $end")
            }
            wrap(index = 2, newWidth = 1640)
            wrap(index = 1, newWidth = 1180)
        }
}
