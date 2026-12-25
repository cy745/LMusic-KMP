package com.lalilu.lmedia.component

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.AnnotatedString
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
import com.lalilu.extensions.ItemSelector
import com.lalilu.extensions.SharedContext
import com.lalilu.lmedia.LocalMediaSourceStatuses
import com.lalilu.lmedia.LocalPlaybackFailures
import com.lalilu.lmedia.MediaCoverRequest
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmedia.domain.model.PlaybackFailure
import com.lalilu.lmedia.domain.model.PlaybackFailureReason
import com.lalilu.lmedia.domain.repository.SourceStatus
import com.lalilu.lmedia.domain.source.MediaContentAvailability
import com.lalilu.lmedia.sortable.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SongGridTest {
    private fun tracks(count: Int) = (1..count).map {
        LAudio(
            id = "audio_$it", title = "Song $it", subtitle = "Artist", mediaSourceName = "local",
            extra = mapOf("albumName" to "Same Album", "coverArt" to "shared"),
        )
    }
    private val tracks = tracks(40)
    private val disc1 = GroupId.DiskNumber(1)
    private val disc2 = GroupId.DiskNumber(2)
    private val grouped = SortResult(listOf(
        SortedGroup(disc1, tracks.take(3)),
        SortedGroup(disc2, tracks.drop(3).take(2)),
    ))

    @Composable
    private fun Page(width: Int, content: @Composable () -> Unit) {
        CompositionLocalProvider(
            LocalInspectionMode provides true,
            LocalDensity provides Density(1f),
            LocalMediaSourceStatuses provides mapOf(
                "local" to SourceStatus(contentAvailability = MediaContentAvailability.Ready)
            ),
        ) {
            MaterialTheme {
                Row(Modifier.width((width + 240).dp)) {
                    Spacer(Modifier.width(240.dp))
                    WindowWrapper(Modifier.weight(1f)) { content() }
                }
            }
        }
    }

    @OptIn(InternalComposeUiApi::class)
    @Test
    fun columnHeaderCoversFirstTrackBeforeGridReachesItsStickyPosition() =
        runDesktopComposeUiTest(width = 1400, height = 640) {
            lateinit var state: LazyGridState
            val selector = ItemSelector<LAudio>()
            val songs = SortResult.flat(tracks)
            val inset = 36
            setContent {
                state = rememberSongGridState()
                val titleBar = object : PlatformWindowInsets by LocalPlatformWindowInsets.current {
                    override val statusBars = PlatformInsets(0, inset, 0, 0)
                }
                CompositionLocalProvider(LocalPlatformWindowInsets provides titleBar) {
                    Page(1000) {
                        LookaheadScope {
                            SongGrid(
                                songs = songs, state = state, selector = selector, scrollRequests = emptyFlow(),
                                onClickGroup = {}, onPlay = {}, scrollbarVisible = false,
                                header = { Spacer(Modifier.height(120.dp)) }, emptyContent = {},
                            )
                        }
                    }
                }
            }
            fun headerY() = state.layoutInfo.visibleItemsInfo.first { it.key == "columns" }.offset.y
            var previousY = runOnIdle { headerY() }
            fun headerAt(y: Int): IntArray {
                runOnIdle { runBlocking { state.scrollBy((previousY - y).toFloat()) } }
                previousY = y
                runOnIdle { assertEquals(y.coerceAtLeast(0), headerY()) }
                val header = onNodeWithText("歌曲").fetchSemanticsNode().boundsInRoot
                assertEquals(inset + SongHeaderHeight.value / 2, header.center.y)
                val image = onRoot().captureToImage()
                val height = SongHeaderHeight.value.toInt()
                return IntArray(image.width * height).also {
                    image.readPixels(it, startY = inset, height = height)
                }
            }
            val unobstructed = headerAt(inset)
            // Before and after the grid takes over pinning, the same header must cover every row.
            for (y in listOf(4, 0, 8, -180, -90, 6)) {
                assertTrue(unobstructed.contentEquals(headerAt(y)), "First track painted over the header at y=$y")
            }
            onNodeWithContentDescription("显示列").performMouseInput { click() }
            onNodeWithText("恢复默认").assertExists()
        }

    @Test
    fun everyPageRendersTheOrderSelectedFromTheHeaderAndTheSortPanel() =
        runDesktopComposeUiTest(width = 1400, height = 640) {
            val sorter = SortManager(
                supportedActions = listOf(SortRuleNormal(), Title()),
                defaultConfig = SortConfig(hideGroup = true),
                sortActionPf = object : SimplePreference<SortAction> {},
                sortConfigPf = object : SimplePreference<SortConfig> {},
            )
            val selector = ItemSelector<LAudio>()
            val result = flowOf(tracks.take(3).reversed()).doSort(sorter)
            var page by mutableStateOf(SongListPage.Songs)
            setContent {
                Page(1000) {
                    val songs by result.collectAsState(SortResult.empty<LAudio>())
                    SongGrid(
                        page = page, songs = songs, sorter = sorter, selector = selector, scrollRequests = emptyFlow(),
                        onClickGroup = {}, onPlay = {}, header = {}, emptyContent = {},
                    )
                }
            }

            fun top(title: String) = onNodeWithText(title, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
            fun expectOrder(first: String, last: String) {
                waitUntil(timeoutMillis = 3000L) {
                    runCatching { top(first) < top("Song 2") && top("Song 2") < top(last) }.getOrDefault(false)
                }
            }
            val header = onNodeWithText("歌曲")
            for (target in SongListPage.entries) {
                runOnIdle { page = target }
                expectOrder("Song 3", "Song 1")
                header.performMouseInput { click() }
                expectOrder("Song 1", "Song 3")
                runOnIdle { runBlocking { sorter.setConfig(SortConfig(reverse = true, hideGroup = true)) } }
                expectOrder("Song 3", "Song 1")
                header.performMouseInput { click() }
                runOnIdle { assertEquals(sorter.defaultAction, sorter.selection.value.action) }
            }
        }

    @Test
    fun columnsFollowPageWidthAndNeverSplitOrStretchGroups() =
        runDesktopComposeUiTest(width = 2200, height = 800) {
            val width = mutableIntStateOf(390)
            val state = LazyGridState()
            val selector = ItemSelector<LAudio>()
            var clickedGroup: GroupId? = null
            var played: LAudio? = null
            setContent {
                Page(width.intValue) {
                    SongGrid(
                        songs = grouped, state = state, selector = selector, scrollRequests = emptyFlow(),
                        onClickGroup = { clickedGroup = it }, onPlay = { played = it },
                        header = { Spacer(Modifier.fillMaxWidth().height(30.dp).testTag("header")) },
                        emptyContent = {},
                    )
                }
            }

            fun checkPage(dp: Int, margin: Int) {
                runOnIdle { width.intValue = dp }
                val header = onNodeWithTag("header").fetchSemanticsNode().boundsInRoot
                val span = minOf(dp, 1200) - 2 * (margin - 16)
                assertEquals(240 + (dp - span) / 2, header.left.toInt())
                assertEquals(span, header.width.toInt())
                runOnIdle {
                    val items = state.layoutInfo.visibleItemsInfo.associateBy { it.key }
                    val rows = grouped.itemList.map { items.getValue(it.playbackId) }
                    assertEquals(span, items.getValue(disc1).size.width)
                    assertEquals(span, items.getValue(disc2).size.width)
                    assertEquals(dp >= 600, items.getValue("columns").size.height > 0)
                    if (dp < 600) {
                        val headerY = items.getValue("header").offset.y
                        assertEquals(headerY + 30 + 1, items.getValue(disc1).offset.y)
                    }
                    rows.forEach { item ->
                        assertEquals(0, item.column)
                        assertEquals(span, item.size.width)
                    }
                    rows.zipWithNext().forEach { (a, b) -> assertTrue(a.offset.y + a.size.height <= b.offset.y) }
                    assertTrue(rows[2].offset.y < items.getValue(disc2).offset.y)
                    assertTrue(rows[3].offset.y > items.getValue(disc2).offset.y)
                }
            }
            checkPage(390, 16)
            checkPage(600, 16)
            checkPage(839, 22)
            checkPage(840, 22)
            checkPage(1200, 32)
            checkPage(1681, 32)
            grouped.itemList.forEach {
                val cover = onNodeWithContentDescription("Cover for ${it.title}", useUnmergedTree = true)
                cover.assertWidthIsEqualTo(64.dp).assertHeightIsEqualTo(64.dp)
            }
            onNodeWithText("Disc 2").performClick()
            onNodeWithText("Song 2").performClick()
            runOnIdle {
                assertEquals(disc2, clickedGroup)
                assertEquals(tracks[1], played)
                selector.onSelect(tracks[0])
            }
            checkPage(720, 19)
            onNodeWithText("Song 3").performClick()
            runOnIdle {
                assertTrue(selector.isSelected(tracks[2]))
                assertEquals(tracks[1], played)
            }
        }

    @Test
    fun longTitleAndFailureGrowTheWholeRowWithoutShrinkingTheCover() =
        runDesktopComposeUiTest(width = 1200, height = 700) {
            val song = tracks.first().copy(title = "Very long song title ".repeat(8))
            val songs = SortResult.flat(listOf(song) + tracks.drop(1).take(3))
            val selector = ItemSelector<LAudio>()
            val failures = mapOf(song.playbackId to PlaybackFailure(PlaybackFailureReason.Network, 1))
            setContent {
                Page(390) {
                    CompositionLocalProvider(LocalPlaybackFailures provides failures) {
                        SongGrid(
                            songs = songs, selector = selector, scrollRequests = emptyFlow(),
                            onClickGroup = {}, onPlay = {}, header = { Spacer(Modifier.height(20.dp)) },
                            emptyContent = {},
                        )
                    }
                }
            }
            fun textBounds(text: String, substring: Boolean = false) =
                onNodeWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val title = textBounds(song.title)
            val failure = textBounds("点击重试", substring = true)
            val cover = onNodeWithContentDescription("Cover for ${song.title}", useUnmergedTree = true)
                .assertWidthIsEqualTo(64.dp).assertHeightIsEqualTo(64.dp).fetchSemanticsNode().boundsInRoot
            assertTrue(title.height > textBounds("Song 2").height)
            assertTrue(title.right <= cover.left && failure.right <= cover.left)
            assertTrue(failure.top >= title.bottom)
            val next = textBounds("Song 3")
            assertTrue(next.top > failure.bottom)
            assertTrue(next.top < textBounds("Song 4").top)
        }

    @Test
    fun scrollTargetsAccountForThePageHeaderColumnsAndDiscLabels() {
        assertEquals(SongScrollTarget(2, false), grouped.scrollTarget(disc1))
        assertEquals(SongScrollTarget(4, true), grouped.scrollTarget(tracks[1].playbackId))
        assertEquals(SongScrollTarget(6, false), grouped.scrollTarget(disc2))
        assertEquals(SongScrollTarget(8, true), grouped.scrollTarget(tracks[4].playbackId))
        assertNull(grouped.scrollTarget("missing"))
        assertEquals(SongScrollTarget(3, false), SortResult.flat(tracks).scrollTarget(tracks[1].playbackId))
    }

    @Test
    fun jumpClearsStickyColumnsAndUsesLatestResults() =
        runDesktopComposeUiTest(width = 1400, height = 400) {
            val state = LazyGridState()
            val requests = MutableSharedFlow<Any>(extraBufferCapacity = 1)
            val result = mutableStateOf(grouped)
            val selector = ItemSelector<LAudio>()
            setContent {
                Page(960) {
                    SongGrid(
                        songs = result.value, state = state, selector = selector, scrollRequests = requests,
                        onClickGroup = {}, onPlay = {}, header = { Spacer(Modifier.height(30.dp)) },
                        emptyContent = {},
                    )
                }
            }
            runOnIdle { result.value = SortResult(listOf(SortedGroup(disc1, tracks))) }
            runOnIdle { assertTrue(requests.tryEmit(tracks[21].playbackId)) }
            runOnIdle {
                val visible = state.layoutInfo.visibleItemsInfo.associateBy { it.key }
                val target = visible.getValue(tracks[21].playbackId)
                assertEquals(0, target.column)
                assertTrue(target.offset.y >= visible.getValue("columns").size.height)
            }
        }

    @Test
    fun detailHeaderChangesWhileSongsAndFooterKeepFullWidth() =
        runDesktopComposeUiTest(width = 1400, height = 1200) {
            val width = mutableIntStateOf(599)
            val songs = mutableStateOf(SortResult.flat(tracks.take(2)))
            val selector = ItemSelector<LAudio>()
            var cleared = false
            var played = false
            setContent {
                Page(width.intValue) {
                    SharedContext(emptyMap()) {
                        SongListDetail(
                            page = SongListPage.Album,
                            title = "Album", subtitle = null, coverData = null, sharedMapPrefix = "album:",
                            songs = songs.value, selector = selector, scrollRequests = emptyFlow(),
                            emptyTitle = "Empty", searchKeyword = "missing", onClearSearch = { cleared = true },
                            onClickGroup = {}, onClickAddToPlaylist = {}, onClickPlayAll = { played = true },
                            onPlay = {},
                        ) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Spacer(Modifier.fillMaxWidth().height(20.dp).testTag("related"))
                            }
                        }
                    }
                }
            }
            fun bounds(text: String) = onNodeWithText(text).fetchSemanticsNode().boundsInRoot
            assertTrue(bounds("Album").top >= 599)
            runOnIdle { width.intValue = 600 }
            assertTrue(bounds("Album").left >= 240 + 250)
            assertTrue(bounds("Song 2").top > bounds("Song 1").top)
            runOnIdle { width.intValue = 840 }
            assertTrue(bounds("Song 1").bottom <= bounds("Song 2").top)
            onNodeWithText("音轨").assertExists()
            onNodeWithTag("related").assertWidthIsEqualTo(828.dp)
            onNodeWithText("播放全部").performClick()
            runOnIdle {
                assertTrue(played)
                songs.value = SortResult.empty()
            }
            onNodeWithText("播放全部").assertIsNotEnabled()
            onNodeWithText("清除搜索").performClick()
            runOnIdle { assertTrue(cleared) }
        }

    @Test
    fun dragAndResizeColumnsAndKeepCompactIndependent() =
        runDesktopComposeUiTest(width = 1500, height = 820) {
            val width = mutableIntStateOf(960)
            val songs = SortResult.flat(tracks.take(3))
            val selector = ItemSelector<LAudio>()
            setContent {
                Page(width.intValue) {
                    SongGrid(
                        songs = songs, selector = selector, scrollRequests = emptyFlow(),
                        onClickGroup = {}, onPlay = {}, header = { Spacer(Modifier.height(20.dp)) },
                        emptyContent = {},
                    )
                }
            }
            fun center(description: String) =
                onNodeWithContentDescription(description).fetchSemanticsNode().boundsInRoot.center
            fun albumX() = onNodeWithText("专辑", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left
            fun cellX() = onAllNodesWithText("Same Album", useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot.left
            val seam = center("调整歌曲列宽，双击恢复")
            val original = albumX()
            assertEquals(original, cellX())
            onRoot().performMouseInput {
                moveTo(seam)
                press()
                moveTo(seam + Offset(18f, 0f))
                moveTo(seam + Offset(32f, 0f))
                release()
            }
            assertEquals(original + 32f, albumX())
            assertEquals(albumX(), cellX())
            val format = center("格式，拖动换序")
            val album = center("专辑，拖动换序")
            onRoot().performMouseInput {
                moveTo(format)
                press()
                moveTo(album)
                release()
            }
            assertTrue(center("格式，拖动换序").x < center("专辑，拖动换序").x)
            assertEquals(albumX(), cellX())
            onNodeWithContentDescription("显示列").performClick()
            onNodeWithText("显示封面").performClick()
            onNodeWithText("年份").performClick()
            onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
            onNodeWithContentDescription("年份，拖动换序").assertExists()
            onNodeWithContentDescription("Cover for Song 1", useUnmergedTree = true).assertDoesNotExist()
            runOnIdle { width.intValue = 599 }
            onNodeWithContentDescription("显示列").assertDoesNotExist()
            onNodeWithContentDescription("Cover for Song 1", useUnmergedTree = true).assertWidthIsEqualTo(64.dp)
            runOnIdle { width.intValue = 960 }
            onNodeWithContentDescription("年份，拖动换序").assertExists()
            onNodeWithContentDescription("显示列").performClick()
            onNodeWithText("恢复默认").performClick()
            onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
            onNodeWithContentDescription("年份，拖动换序").assertDoesNotExist()
            assertEquals(original, albumX())
            assertEquals(albumX(), cellX())

            onNodeWithContentDescription("专辑，拖动换序").performMouseInput { click(button = MouseButton.Secondary) }
            onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        }

    @Test
    fun doubleClickRestoresWidthsAndMenuDragReordersTheColumns() =
        runDesktopComposeUiTest(width = 1250, height = 720) {
            var settings by mutableStateOf(SongColumnSettings())
            setContent {
                Page(960) {
                    val table = settings.resolve(SongListPage.Songs, 960.dp, 24.dp)!!
                    SongTableHeader(table, settings, onPreview = {}, onChange = { settings = it })
                }
            }
            val divider = onNodeWithContentDescription("调整歌曲列宽，双击恢复")
            divider.performMouseInput {
                moveTo(center)
                press()
                moveBy(Offset(-36f, 0f))
                release()
            }
            runOnIdle { assertEquals(SongField.Album.preferred + 36, settings.widths[SongField.Album]) }
            divider.performMouseInput { doubleClick() }
            runOnIdle { assertTrue(settings.widths.isEmpty()) }

            onNodeWithContentDescription("显示列").performClick()
            onNodeWithContentDescription("移动专辑").performMouseInput {
                moveTo(center)
                press()
                moveBy(Offset(0f, 38f))
                release()
            }
            onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
            runOnIdle {
                assertEquals(listOf(SongField.Format, SongField.Album), settings.order.take(2))
            }
        }

    @Test
    fun longPressOnTouchReordersMetadata() =
        runDesktopComposeUiTest(width = 1050, height = 640) {
            var settings by mutableStateOf(SongColumnSettings())
            setContent {
                MaterialTheme {
                    SongTableHeader(
                        layout = settings.resolve(SongListPage.Songs, 1050.dp, 16.dp)!!,
                        settings = settings, onPreview = {}, onChange = { settings = it }
                    )
                }
            }
            fun center(description: String) =
                onNodeWithContentDescription(description).fetchSemanticsNode().boundsInRoot.center
            val from = center("格式，拖动换序")
            val to = center("时长，拖动换序")
            onRoot().performTouchInput { down(from) }
            mainClock.advanceTimeBy(650)
            onRoot().performTouchInput { moveTo(to); up() }
            assertTrue(center("格式，拖动换序").x > center("时长，拖动换序").x)
        }

    @OptIn(ExperimentalCoilApi::class)
    private class CountingCovers : AsyncImagePreviewHandler {
        val requests = mutableListOf<String>()

        override suspend fun handle(imageLoader: ImageLoader, request: ImageRequest): AsyncImagePainter.State {
            (request.data as? MediaCoverRequest)?.let { requests.add(it.audioId) }
            return AsyncImagePainter.State.Loading(null)
        }
    }

    @OptIn(ExperimentalCoilApi::class)
    @Test
    fun resizingDetailKeepsVisibleSongsDuringCoverTransition() =
        runDesktopComposeUiTest(width = 1400, height = 1200) {
            val width = mutableIntStateOf(599)
            val resizing = mutableStateOf(true)
            val songs = SortResult.flat(tracks)
            val selector = ItemSelector<LAudio>()
            val counter = CountingCovers()
            setContent {
                LookaheadScope {
                    Page(width.intValue) {
                        CompositionLocalProvider(
                            LocalWindowResizeInProgress provides resizing,
                            LocalAsyncImagePreviewHandler provides counter,
                        ) {
                            SharedContext(emptyMap()) {
                                SongListDetail(
                                    page = SongListPage.Album,
                                    title = "Sunny Rain (feat. Shion) - Original Soundtrack",
                                    subtitle = AnnotatedString("Kirara Magic · Elvin Shen"),
                                    coverData = null, sharedMapPrefix = "album:",
                                    songs = songs, selector = selector, scrollRequests = emptyFlow(),
                                    emptyTitle = "Empty", searchKeyword = "", onClearSearch = {},
                                    onClickGroup = {}, onClickAddToPlaylist = {}, onClickPlayAll = {},
                                    onPlay = {},
                                )
                            }
                        }
                    }
                }
            }
            waitForIdle()
            mainClock.autoAdvance = false
            fun firstSongTop() = onNodeWithText("Song 1", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot.top
            val initial = firstSongTop()
            val initialCount = counter.requests.size
            assertTrue(initialCount > 0)
            runOnIdle { width.intValue = 600 }
            val positions = List(32) {
                mainClock.advanceTimeByFrame()
                firstSongTop()
            }
            assertTrue(positions.all { it <= initial + 1f }, positions.toString())
            assertTrue(counter.requests.size > initialCount)
            assertEquals(counter.requests.distinct(), counter.requests)
        }

    @Test
    fun resizingScrolledListKeepsPositionAndVisibleCovers() = checkScrolledResize(SortResult.flat(tracks(480)))

    @Test
    fun resizingGroupedListKeepsPositionAndVisibleCovers() =
        checkScrolledResize(SortResult(listOf(SortedGroup(disc1, tracks(480)))))

    @OptIn(ExperimentalCoilApi::class)
    private fun checkScrolledResize(songs: SortResult<LAudio>) =
        runDesktopComposeUiTest(width = 1700, height = 900) {
            val width = mutableIntStateOf(599)
            val resizing = mutableStateOf(true)
            val state = LazyGridState(firstVisibleItemIndex = 400, firstVisibleItemScrollOffset = 8)
            val selector = ItemSelector<LAudio>()
            val counter = CountingCovers()
            setContent {
                LookaheadScope {
                    Page(width.intValue) {
                        CompositionLocalProvider(
                            LocalWindowResizeInProgress provides resizing,
                            LocalAsyncImagePreviewHandler provides counter,
                        ) {
                            SongGrid(
                                state = state,
                                songs = songs, selector = selector, scrollRequests = emptyFlow(),
                                onClickGroup = {}, onPlay = {}, header = { Spacer(Modifier.height(20.dp)) },
                                emptyContent = {},
                            )
                        }
                    }
                }
            }
            fun anchorTop() = onNodeWithText("Song 404", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot.top
            val initial = anchorTop()
            val expected = counter.requests.toList()
            assertTrue("audio_404" in expected && expected.size < 20)
            listOf(600, 601, 720, 840, 1250, 599, 600, 599).forEach { next ->
                runOnIdle { width.intValue = next }
                assertEquals(initial, anchorTop(), "width=$next")
                assertEquals(expected, counter.requests, "width=$next")
            }
        }

    @Test
    fun resizingWithinMediumRemeasuresColumnsWithoutRebuildingRows() =
        runDesktopComposeUiTest(width = 900, height = 200) {
            val width = mutableIntStateOf(600)
            val settings = SongColumnSettings()
            var compositions = 0
            val cell: @Composable (SongRowLayout) -> Unit = { layout ->
                SideEffect { compositions++ }
                Spacer(layout.columnWidth(SongField.Album).height(24.dp).testTag("album"))
            }
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    val table = settings.resolve(SongListPage.Songs, width.intValue.dp, 16.dp)
                    cell(checkNotNull(rememberSongRowLayout(table)))
                }
            }
            listOf(600, 601, 720, 839).forEach { next ->
                runOnIdle { width.intValue = next }
                val table = settings.resolve(SongListPage.Songs, next.dp, 16.dp)!!
                onNodeWithTag("album").assertWidthIsEqualTo(table.widths.getValue(SongField.Album).dp)
                assertEquals(1, compositions)
            }
        }

    @Test
    fun rowsStayAlignedDuringWindowResizeEvenBeforeAnimationsSettle() =
        runDesktopComposeUiTest(width = 1700, height = 900) {
            val width = mutableIntStateOf(599)
            val resizing = mutableStateOf(false)
            val songs = SortResult.flat(tracks.take(7))
            val selector = ItemSelector<LAudio>()
            setContent {
                Page(width.intValue) {
                    CompositionLocalProvider(LocalWindowResizeInProgress provides resizing) {
                        SongGrid(
                            songs = songs, selector = selector, scrollRequests = emptyFlow(),
                            onClickGroup = {}, onPlay = {}, header = { Spacer(Modifier.height(20.dp)) },
                            emptyContent = {},
                        )
                    }
                }
            }
            waitForIdle()
            mainClock.autoAdvance = false
            runOnIdle { resizing.value = true }
            listOf(600, 839, 840, 1250, 700, 599).forEach { next ->
                runOnIdle { width.intValue = next }
                mainClock.advanceTimeBy(32)
                val covers = songs.itemList.map {
                    onNodeWithContentDescription("Cover for ${it.title}", useUnmergedTree = true)
                        .fetchSemanticsNode().boundsInRoot
                }
                covers.zipWithNext().forEach { (first, second) ->
                    assertEquals(first.right, second.right)
                    assertTrue(first.bottom <= second.top)
                }
                if (next >= 600) {
                    val header = onNodeWithContentDescription("显示列").fetchSemanticsNode().boundsInRoot
                    assertTrue(covers.first().top >= header.bottom)
                }
            }
        }
}
