package com.lalilu.lartist.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImagePainter
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import coil3.request.ImageRequest
import com.lalilu.WindowWrapper
import com.lalilu.component.LocalWindowResizeInProgress
import com.lalilu.lmedia.domain.model.LArtist
import com.lalilu.lmedia.sortable.SortResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ArtistsScreenContentTest {
    private fun artists(count: Int) = SortResult.flat((1..count).map {
        LArtist(id = "artist_$it", title = "Artist $it", subtitle = "Artist $it / Guest", trackCount = it)
    })

    @Composable
    private fun Page(width: Int, density: Float = 1f, content: @Composable () -> Unit) {
        CompositionLocalProvider(LocalDensity provides Density(density), LocalInspectionMode provides true) {
            MaterialTheme {
                LookaheadScope {
                    Row(Modifier.width((240 + width).dp)) {
                        Spacer(Modifier.width(240.dp))
                        WindowWrapper(Modifier.weight(1f)) { content() }
                    }
                }
            }
        }
    }

    @Test
    fun columnsFollowPaneWidthAndKeepTheLastRowAligned() =
        runDesktopComposeUiTest(width = 2000, height = 800) {
            val width = mutableIntStateOf(400)
            val state = LazyGridState()
            val artists = artists(7)
            var selected = ""
            setContent {
                Page(width.intValue) {
                    ArtistsScreenContent(artists = artists, state = state) { artist, _ -> selected = artist.id }
                }
            }
            fun bounds(text: String) = onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            fun check(pane: Int, columns: Int, margin: Int) {
                runOnIdle { width.intValue = pane }
                val left = 240f + margin
                assertEquals(left, bounds("歌手").left)
                assertEquals(left, bounds("共 7 位歌手").left)
                val cells = runOnIdle { state.layoutInfo.visibleItemsInfo }
                assertEquals(8, cells.size)
                val compact = columns == 1
                val available = if (compact) pane else pane - 2 * (margin - 12)
                assertEquals(available, cells.first().size.width)
                val covers = onAllNodesWithContentDescription("Song Card Image", useUnmergedTree = true)
                    .fetchSemanticsNodes().map { it.boundsInRoot }
                val firstTop = bounds("Artist 1").top
                for (index in 0 until 7) {
                    val cell = cells[index + 1]
                    val title = bounds("Artist ${index + 1}")
                    val cover = covers[index]
                    assertEquals(index % columns, cell.column)
                    assertEquals(1 + index / columns, cell.row)
                    assertEquals(cells[1 + index % columns].size.width, cell.size.width)
                    assertEquals(firstTop + (index / columns) * (if (compact) 82f else 86f), title.top)
                    assertEquals(128f, cover.width)
                    assertEquals(64f, cover.height)
                    if (index % columns == 0) assertEquals(left, title.left)
                    else assertEquals(covers[index - 1].right + 24f, title.left)
                    if (index % columns == columns - 1) {
                        assertEquals(240f + pane - (if (compact) 10 else margin), cover.right)
                    }
                }
                val widths = cells.drop(1).map { it.size.width }
                assertTrue(widths.max() - widths.min() <= 1)
            }
            check(400, 1, 20)
            check(599, 1, 20)
            check(600, 2, 16)
            check(720, 2, 19)
            check(960, 2, 26)
            check(999, 2, 27)
            check(1000, 3, 27)
            check(1200, 3, 32)
            check(1680, 3, 272)
            onNodeWithText("Artist 7").performClick()
            runOnIdle { assertEquals("artist_7", selected) }
            check(400, 1, 20)
        }

    @Test
    fun eachArtistOwnsBothInsetsAndCoverAsOneClickTarget() =
        runDesktopComposeUiTest(width = 1400, height = 500) {
            val artists = artists(4)
            val clicks = mutableListOf<String>()
            setContent {
                Page(1040) {
                    ArtistsScreenContent(artists = artists) { artist, _ -> clicks += artist.id }
                }
            }
            val first = onNodeWithText("Artist 1").assertHasClickAction()
            val second = onNodeWithText("Artist 2").assertHasClickAction()
            val target = first.fetchSemanticsNode().boundsInRoot
            val title = onNodeWithText("Artist 1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val cover = onAllNodesWithContentDescription("Song Card Image", useUnmergedTree = true)[0]
            val image = cover.fetchSemanticsNode().boundsInRoot
            assertEquals(12f, title.left - target.left)
            assertEquals(12f, target.right - image.right)
            assertEquals(8f, image.top - target.top)
            assertEquals(8f, target.bottom - image.bottom)
            assertEquals(target.right, second.fetchSemanticsNode().boundsInRoot.left)
            onAllNodes(hasClickAction()).assertCountEquals(4)
            first.performMouseInput {
                click(Offset(1f, center.y))
                click(Offset(width - 1f, center.y))
            }
            cover.performMouseInput { click() }
            second.performMouseInput { click(Offset(1f, center.y)) }
            runOnIdle { assertEquals(listOf("artist_1", "artist_1", "artist_1", "artist_2"), clicks) }
        }

    @Test
    fun fractionalDisplayScalingUsesDpBreakpoints() =
        runDesktopComposeUiTest(width = 1950, height = 680) {
            val width = mutableIntStateOf(599)
            val state = LazyGridState()
            val artists = artists(3)
            setContent {
                Page(width.intValue, density = 1.5f) {
                    ArtistsScreenContent(artists = artists, state = state) { _, _ -> }
                }
            }
            for ((pane, columns) in listOf(599 to 1, 600 to 2, 999 to 2, 1000 to 3)) {
                runOnIdle { width.intValue = pane }
                val cells = runOnIdle { state.layoutInfo.visibleItemsInfo.drop(1) }
                assertEquals(columns, cells.count { it.row == 1 }, "width=$pane")
                val cover = onAllNodesWithContentDescription("Song Card Image", useUnmergedTree = true)[0]
                    .fetchSemanticsNode().boundsInRoot
                assertEquals(192f, cover.width)
                assertEquals(96f, cover.height)
            }
        }

    @OptIn(ExperimentalCoilApi::class)
    @Test
    fun resizingScrolledGridKeepsVisibleArtistCoversAndScrollOffset() =
        runDesktopComposeUiTest(width = 1700, height = 520) {
            val width = mutableIntStateOf(599)
            val state = LazyGridState(firstVisibleItemIndex = 404, firstVisibleItemScrollOffset = 8)
            val artists = artists(500)
            val requests = mutableListOf<String>()
            val counter = object : AsyncImagePreviewHandler {
                override suspend fun handle(imageLoader: ImageLoader, request: ImageRequest): AsyncImagePainter.State {
                    requests.add((request.data as LArtist).id)
                    return AsyncImagePainter.State.Loading(null)
                }
            }
            setContent {
                Page(width.intValue) {
                    CompositionLocalProvider(LocalAsyncImagePreviewHandler provides counter) {
                        ArtistsScreenContent(artists = artists, state = state) { _, _ -> }
                    }
                }
            }
            waitForIdle()
            assertTrue("artist_404" in requests && requests.size < 12)
            for (next in listOf(600, 720, 999, 1000, 1200, 960, 599)) {
                runOnIdle { width.intValue = next }
                onNodeWithText("Artist 404").assertIsDisplayed()
                runOnIdle {
                    assertEquals(8, state.firstVisibleItemScrollOffset)
                    assertEquals(1, requests.count { it == "artist_404" }, "width=$next")
                    assertTrue(requests.size < 32, "width=$next, count=${requests.size}, last=${requests.last()}")
                }
            }
        }

    @Test
    fun resizingReflowsImmediatelyAndSortingStillAnimates() =
        runDesktopComposeUiTest(width = 1550, height = 660) {
            val width = mutableIntStateOf(599)
            val resizing = mutableStateOf(false)
            val artists = mutableStateOf(artists(6))
            setContent {
                Page(width.intValue) {
                    CompositionLocalProvider(LocalWindowResizeInProgress provides resizing) {
                        ArtistsScreenContent(artists = artists.value) { _, _ -> }
                    }
                }
            }
            waitForIdle()
            mainClock.autoAdvance = false
            fun title(n: Int) = onNodeWithText("Artist $n", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            fun resize(pane: Int, dragging: Boolean, columns: Int, margin: Int) {
                runOnIdle {
                    resizing.value = dragging
                    width.intValue = pane
                }
                mainClock.advanceTimeByFrame()
                val first = title(1)
                assertEquals(240f + margin, first.left, "width=$pane")
                assertEquals(first.left, onNodeWithText("歌手").fetchSemanticsNode().boundsInRoot.left, "width=$pane")
                assertEquals(first.top, title(columns).top, "width=$pane")
                if (columns > 1) {
                    val lastCellWidth = (pane - 2 * margin - (columns - 1) * 24) / columns
                    assertEquals(240f + pane - margin - lastCellWidth, title(columns).left, "width=$pane")
                }
                assertEquals(first.left, title(columns + 1).left, "width=$pane")
                assertEquals(if (columns == 1) 82f else 86f, title(columns + 1).top - first.top, "width=$pane")
            }
            resize(720, true, 2, 19)
            resize(1000, true, 3, 27)
            resize(599, false, 1, 20)
            resize(1200, false, 3, 32)
            mainClock.advanceTimeBy(64)
            resize(999, false, 2, 27)
            resize(720, false, 2, 19)
            mainClock.advanceTimeBy(64)
            resize(960, true, 2, 26)
            resize(1200, false, 3, 32)
            mainClock.advanceTimeBy(64)
            val start = title(1).top
            val end = title(6).top
            runOnIdle { artists.value = SortResult.flat(artists.value.itemList.reversed()) }
            mainClock.advanceTimeBy(48)
            assertTrue(title(1).top > start && title(1).top < end)
            mainClock.advanceTimeBy(1000)
            assertEquals(end, title(1).top)
        }

    @Test
    fun searchAndLibraryEmptyStatesSpanTheGrid() =
        runDesktopComposeUiTest(width = 1500, height = 480) {
            val keyword = mutableStateOf("Guest")
            val state = LazyGridState()
            setContent {
                Page(1200) {
                    ArtistsScreenContent(searchKeyword = keyword.value, state = state, onClearSearch = {
                        keyword.value = ""
                    }) { _, _ -> }
                }
            }
            onNodeWithText("搜索：Guest").assertIsDisplayed()
            onNodeWithText("没有找到相关歌手").assertIsDisplayed()
            runOnIdle { assertEquals(listOf(1160, 1160), state.layoutInfo.visibleItemsInfo.map { it.size.width }) }
            onNodeWithText("清除搜索").performClick()
            onNodeWithText("还没有歌手").assertIsDisplayed()
            onNodeWithText("添加媒体源").assertIsDisplayed()
        }
}
