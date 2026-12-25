package com.lalilu.lalbum.screen

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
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
import com.lalilu.lmedia.domain.model.LAlbum
import com.lalilu.lmedia.sortable.SortResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AlbumsScreenContentTest {
    private fun albums(count: Int) = SortResult.flat((1..count).map {
        LAlbum(id = "album_$it", title = "Album $it", subtitle = if (it == 2) "" else "Guest $it")
    })

    @Composable
    private fun Page(width: Int, density: Float = 1f, native: Boolean = true, content: @Composable () -> Unit) {
        CompositionLocalProvider(
            LocalDensity provides Density(density),
            LocalInspectionMode provides true,
            LocalResizableAlbumWaterfall provides native,
        ) {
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

    private fun ComposeUiTest.firstRow() = onAllNodesWithContentDescription("Album Cover", useUnmergedTree = true)
        .fetchSemanticsNodes()
        .map { it.boundsInRoot }
        // 瀑布流会预先组合屏外封面，被视口完全裁剪的节点坐标为零。
        .filterNot { it.isEmpty }
        .let { covers ->
            val top = covers.minOf { it.top }
            covers.filter { it.top == top }.sortedBy { it.left }
        }

    @Test
    fun waterfallFollowsPaneWidthAndSkipsMissingArtistLine() =
        runDesktopComposeUiTest(width = 2000, height = 1850) {
            val width = mutableIntStateOf(400)
            val albums = albums(7)
            var selected = ""
            setContent {
                Page(width.intValue) {
                    AlbumsScreenContent(albums = albums) { album, _ -> selected = album.id }
                }
            }
            fun bounds(text: String) = onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            fun check(pane: Int, columns: Int, margin: Int) {
                runOnIdle { width.intValue = pane }
                val compact = columns == 2
                val gap = if (compact) 8 else 16
                val left = 240f + margin
                val heading = left + if (compact) 20 else 0
                assertEquals(heading, bounds("专辑").left)
                assertEquals(heading, bounds("共 7 张专辑").left)
                val covers = onAllNodesWithContentDescription("Album Cover", useUnmergedTree = true)
                    .fetchSemanticsNodes().map { it.boundsInRoot }
                assertEquals(7, covers.size)
                val cards = (1..7).map { onNodeWithText("Album $it").fetchSemanticsNode().boundsInRoot }
                assertEquals(left, cards.first().left)
                assertEquals(240f + pane - margin, cards[columns - 1].right)
                for ((index, card) in cards.withIndex()) {
                    val cover = covers.single { it.left == card.left && it.top == card.top }
                    val title = bounds("Album ${index + 1}")
                    assertEquals(cover.width, cover.height)
                    assertEquals(cards[index % columns].left, cover.left)
                    assertEquals(cards.first().width, cover.width)
                    assertEquals(cover.left, title.left)
                    assertEquals(if (compact) 10f else 7f, title.top - cover.bottom)
                    if (index < columns) {
                        assertEquals(cards.first().top, card.top)
                        if (index > 0) assertTrue(card.left - cards[index - 1].right in gap.toFloat()..(gap + 1f))
                    } else {
                        assertEquals(cards[index - columns].bottom + gap, card.top)
                    }
                    val labelHeight = if (compact) 42f else if (index == 1) 37f else 57f
                    assertEquals(labelHeight, card.height - cover.height)
                }
                if (compact) onNodeWithText("Guest 1").assertDoesNotExist()
                else assertEquals(covers.first().bottom + 31, bounds("Guest 1").top)
            }
            check(400, 2, 10)
            check(599, 2, 10)
            check(600, 3, 16)
            check(720, 3, 19)
            check(839, 3, 22)
            check(840, 4, 22)
            check(960, 4, 26)
            check(999, 4, 27)
            check(1000, 5, 27)
            check(1199, 5, 32)
            check(1200, 6, 32)
            check(1680, 6, 272)
            onNodeWithText("Album 7").performClick()
            runOnIdle { assertEquals("album_7", selected) }
            check(400, 2, 10)
        }

    @Test
    fun longTitlesOnlyPushDownFollowingCardsInTheirOwnLane() =
        runDesktopComposeUiTest(width = 1300, height = 1200) {
            val width = mutableIntStateOf(420)
            val native = mutableStateOf(true)
            val title = "Long album name that wraps naturally across multiple lines"
            val albums = SortResult.flat(listOf(LAlbum("a", title), LAlbum("b", "Short")) +
                (3..8).map { LAlbum("album_$it", "Album $it") })
            setContent {
                Page(width.intValue, native = native.value) {
                    AlbumsScreenContent(albums = albums) { _, _ -> }
                }
            }
            fun card(text: String) = onNodeWithText(text).fetchSemanticsNode().boundsInRoot
            for (desktop in listOf(true, false)) {
                for (pane in listOf(420, 840)) {
                    runOnIdle {
                        native.value = desktop
                        width.intValue = pane
                    }
                    val long = card(title)
                    val short = card("Short")
                    val gap = if (pane == 420) 8 else 16
                    assertTrue(long.bottom > short.bottom + gap)
                    val next = card(if (pane == 420) "Album 3" else "Album 5")
                    val belowShort = if (desktop) card(if (pane == 420) "Album 4" else "Album 6") else next
                    assertEquals(short.left, belowShort.left)
                    assertEquals(short.bottom + gap, belowShort.top)
                    assertTrue(belowShort.top < long.bottom)
                    if (desktop) assertEquals(long.bottom + gap, next.top)
                }
            }
        }

    @Test
    fun fractionalScalingUsesDpBreakpointsAndKeepsTheLastCoverInsideThePane() =
        runDesktopComposeUiTest(width = 2250, height = 850) {
            val width = mutableIntStateOf(599)
            val albums = albums(6)
            setContent {
                Page(width.intValue, density = 1.5f) {
                    AlbumsScreenContent(albums = albums) { _, _ -> }
                }
            }
            for ((pane, count) in listOf(599 to 2, 600 to 3, 839 to 3, 840 to 4, 1000 to 5, 1200 to 6)) {
                runOnIdle { width.intValue = pane }
                val row = firstRow()
                assertEquals(count, row.size, "width=$pane")
                val left = row.first().left - 360f
                val right = row.last().right - 360f
                assertEquals(pane * 1.5f, left + right, absoluteTolerance = 0.5f)
            }
        }

    @Test
    fun hiddenLabelsCollapseTogetherAndKeepTheSameCoversClickable() =
        runDesktopComposeUiTest(width = 1500, height = 720) {
            val visible = mutableStateOf(true)
            val albums = albums(7)
            var selected = ""
            setContent {
                Page(1200) {
                    AlbumsScreenContent(albums = albums, showText = { visible.value }) { album, _ -> selected = album.id }
                }
            }
            val covers = onAllNodesWithContentDescription("Album Cover", useUnmergedTree = true)
            fun gap(): Float {
                val boxes = covers.fetchSemanticsNodes().map { it.boundsInRoot }
                val left = boxes.minOf { it.left }
                val lane = boxes.filter { it.left == left }.sortedBy { it.top }
                return lane[1].top - lane[0].bottom
            }
            val original = covers[0].fetchSemanticsNode().boundsInRoot
            assertEquals(73f, gap())
            mainClock.autoAdvance = false
            runOnIdle { visible.value = false }
            mainClock.advanceTimeBy(80)
            assertTrue(gap() > 16f && gap() < 73f)
            mainClock.advanceTimeBy(1000)
            assertEquals(16f, gap())
            assertEquals(original, covers[0].fetchSemanticsNode().boundsInRoot)
            onNodeWithText("Album 1").assertDoesNotExist()
            onNodeWithText("Guest 1").assertDoesNotExist()
            covers[0].performMouseInput { click() }
            runOnIdle {
                assertEquals("album_1", selected)
                visible.value = true
            }
            mainClock.advanceTimeBy(1000)
            assertEquals(73f, gap())
            onNodeWithText("Guest 1").assertIsDisplayed()
        }

    @Test
    fun hoverShowsFullWrappedTitleAndArtistOnlyForTheCurrentAlbum() =
        runDesktopComposeUiTest(width = 1500, height = 620) {
            val title = "ノンブレス・オブリージュ (Cover) / Long Album Title"
            val albums = SortResult.flat(listOf(
                LAlbum("a", title, "MyGO!!!!!"),
                LAlbum("b", "Short"),
            ))
            setContent {
                Page(1200) {
                    AlbumsScreenContent(albums = albums) { _, _ -> }
                }
            }
            onNodeWithText(title).performMouseInput { moveTo(center) }
            mainClock.advanceTimeBy(500)
            onNodeWithText("专辑 · MyGO!!!!!").assertIsDisplayed()
            onAllNodesWithText(title).assertCountEquals(2)
            onNodeWithText("Short").performMouseInput { moveTo(center) }
            mainClock.advanceTimeBy(500)
            onNodeWithText("专辑 · MyGO!!!!!").assertDoesNotExist()
            onAllNodesWithText("Short").assertCountEquals(1)
        }

    @OptIn(ExperimentalCoilApi::class)
    @Test
    fun resizingScrolledWaterfallKeepsVisibleAlbumCoversAndScrollOffset() =
        runDesktopComposeUiTest(width = 1700, height = 520) {
            val width = mutableIntStateOf(599)
            val albums = albums(500)
            val requests = mutableListOf<String>()
            val counter = object : AsyncImagePreviewHandler {
                override suspend fun handle(imageLoader: ImageLoader, request: ImageRequest): AsyncImagePainter.State {
                    requests.add((request.data as LAlbum).id)
                    return AsyncImagePainter.State.Loading(null)
                }
            }
            setContent {
                Page(width.intValue) {
                    CompositionLocalProvider(LocalAsyncImagePreviewHandler provides counter) {
                        AlbumsScreenContent(albums = albums) { _, _ -> }
                    }
                }
            }
            val top = onNodeWithText("Album 1").fetchSemanticsNode().positionInRoot.y
            val stride = onNodeWithText("Album 3").fetchSemanticsNode().positionInRoot.y - top
            onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) {
                it(0f, top + 210 * stride + 8f)
            }
            waitForIdle()
            onNodeWithText("Album 421").assertIsDisplayed()
            val initialRequests = requests.size
            val anchorLoads = requests.count { it == "album_421" }
            assertTrue(anchorLoads > 0)
            for (next in listOf(600, 720, 999, 1000, 1200, 960, 599)) {
                runOnIdle { width.intValue = next }
                val anchor = onNodeWithText("Album 421").assertIsDisplayed().fetchSemanticsNode()
                assertEquals(-8f, anchor.positionInRoot.y, "width=$next")
                runOnIdle {
                    assertEquals(anchorLoads, requests.count { it == "album_421" }, "width=$next")
                    assertTrue(requests.size - initialRequests < 80, "width=$next, count=${requests.size}")
                }
            }
        }

    @Test
    fun resizingReflowsImmediatelyAndSortingStillAnimates() =
        runDesktopComposeUiTest(width = 1600, height = 940) {
            val width = mutableIntStateOf(599)
            val resizing = mutableStateOf(false)
            val albums = mutableStateOf(albums(7))
            setContent {
                Page(width.intValue) {
                    CompositionLocalProvider(LocalWindowResizeInProgress provides resizing) {
                        AlbumsScreenContent(albums = albums.value) { _, _ -> }
                    }
                }
            }
            waitForIdle()
            mainClock.autoAdvance = false
            fun title(n: Int) = onNodeWithText("Album $n", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            fun resize(pane: Int, dragging: Boolean, columns: Int, margin: Int) {
                runOnIdle {
                    resizing.value = dragging
                    width.intValue = pane
                }
                mainClock.advanceTimeByFrame()
                val row = firstRow()
                assertEquals(columns, row.size, "width=$pane")
                val first = row.first()
                val last = row.last()
                assertEquals(240f + margin, first.left, "width=$pane")
                assertEquals(first.top, last.top, "width=$pane")
                assertEquals(240f + pane - margin, last.right, "width=$pane")
                assertEquals(first.bottom + (if (columns == 2) 10 else 7), title(1).top)
                assertEquals(first.left, title(columns + 1).left, "width=$pane")
                assertTrue(title(columns + 1).top > first.bottom)
            }
            resize(720, true, 3, 19)
            resize(960, true, 4, 26)
            resize(1000, true, 5, 27)
            resize(599, false, 2, 10)
            resize(1200, false, 6, 32)
            mainClock.advanceTimeBy(64)
            val start = title(1).top
            val end = title(7).top
            runOnIdle { albums.value = SortResult.flat(albums.value.itemList.reversed()) }
            mainClock.advanceTimeBy(48)
            assertTrue(title(1).top > start && title(1).top < end)
            mainClock.advanceTimeBy(1000)
            assertEquals(end, title(1).top)
        }

    @Test
    fun searchAndLibraryEmptyStatesAlignWithTheWaterfall() =
        runDesktopComposeUiTest(width = 1500, height = 480) {
            val keyword = mutableStateOf("Guest")
            setContent {
                Page(1200) {
                    AlbumsScreenContent(searchKeyword = keyword.value, onClearSearch = {
                        keyword.value = ""
                    }) { _, _ -> }
                }
            }
            onNodeWithText("搜索：Guest").assertIsDisplayed()
            onNodeWithText("没有找到相关专辑").assertIsDisplayed()
            assertEquals(272f, onNodeWithText("没有找到相关专辑").fetchSemanticsNode().boundsInRoot.left)
            onNodeWithText("清除搜索").performClick()
            onNodeWithText("还没有专辑").assertIsDisplayed()
            onNodeWithText("添加媒体源").assertIsDisplayed()
        }
}
