package com.lalilu.lhome.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.lalilu.WindowWrapper
import com.lalilu.component.LocalWindowResizeInProgress
import com.lalilu.component.adaptiveGridPadding
import com.lalilu.lhome.component.DailyCardWidth
import com.lalilu.lhome.component.LocalDesktopRowPaging
import com.lalilu.lhome.component.RecommendCard
import com.lalilu.lhome.component.RecommendRow
import com.lalilu.lhome.component.homeLayout
import com.lalilu.lhome.extensions.EntryPanel
import com.lalilu.lhome.extensions.RecentlyAddedRow
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.navigation.Screen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class HomeLayoutTest {
    @Test
    fun breakpointsFollowAvailableWidthAndCapTheContentInsideTheSidebarLayout() =
        runDesktopComposeUiTest(width = 2200, height = 100) {
            val width = mutableIntStateOf(400)
            var metrics = emptyList<Int>()
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    Row(Modifier.width((width.intValue + 240).dp)) {
                        Spacer(Modifier.width(240.dp))
                        WindowWrapper(Modifier.weight(1f)) {
                            val layout = homeLayout()
                            val margin = adaptiveGridPadding()
                            SideEffect {
                                metrics = listOf(layout.entryColumns, margin.value.toInt())
                            }
                            HomeGrid {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Spacer(Modifier.fillMaxWidth().height(10.dp).testTag("content"))
                                }
                            }
                        }
                    }
                }
            }
            fun check(available: Int, entries: Int, padding: Int) {
                runOnIdle { width.intValue = available }
                runOnIdle { assertEquals(listOf(entries, padding), metrics) }
                val bounds = onNodeWithTag("content").fetchSemanticsNode().boundsInRoot
                val content = minOf(available, 1200)
                assertEquals(content.toFloat(), bounds.width)
                assertEquals(240f + (available - content) / 2, bounds.left)
            }

            check(400, 2, 16)
            check(599, 2, 16)
            check(600, 2, 16)
            check(839, 2, 22)
            check(840, 3, 22)
            check(1199, 3, 32)
            check(1200, 3, 32)
            check(1201, 3, 32)
            check(1202, 3, 32)
            check(1203, 3, 32)
            check(1680, 3, 32)
            check(1920, 3, 32)
            check(390, 2, 16)
        }

    @Test
    fun wideningThePageRevealsMoreCardsWithoutMovingTheNextRowVertically() =
        runDesktopComposeUiTest(width = 1680, height = 600) {
            val width = mutableIntStateOf(400)
            val daily = LazyListState()
            val latest = LazyListState()
            val songs = (1..12).map {
                LAudio(id = "audio_$it", title = "Song $it", mediaSourceName = "MediaLibrarySource")
            }
            setContent {
                CompositionLocalProvider(
                    LocalInspectionMode provides true,
                    LocalDensity provides Density(1f),
                    LocalDesktopRowPaging provides true,
                ) {
                    MaterialTheme {
                        WindowWrapper(Modifier.width(width.intValue.dp)) {
                            HomeGrid {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    RecommendRow(
                                        state = daily,
                                        title = "每日推荐",
                                        cardWidth = DailyCardWidth,
                                        items = songs,
                                        getId = { it.id },
                                        onClick = { _, _ -> }
                                    ) { song, modifier, open ->
                                        RecommendCard(
                                            modifier, "daily-${song.id}", "Daily ${song.title}", "", song, onClick = open
                                        )
                                    }
                                }
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    RecentlyAddedRow(songs, latest)
                                }
                            }
                        }
                    }
                }
            }
            fun LazyListState.fullCards() = with(layoutInfo) {
                visibleItemsInfo.count { it.offset >= viewportStartOffset && it.offset + it.size <= viewportEndOffset }
            }
            fun latestTop() = onNodeWithText("Song 1").fetchSemanticsNode().boundsInRoot.top
            val initialTop = latestTop()
            fun check(available: Int, dailyCount: Int, latestCount: Int) {
                runOnIdle { width.intValue = available }
                assertEquals(initialTop, latestTop())
                runOnIdle {
                    assertEquals(dailyCount, daily.fullCards())
                    assertEquals(latestCount, latest.fullCards())
                }
            }
            check(400, 1, 2)
            check(840, 3, 6)
            check(1040, 3, 7)
            check(1200, 4, 8)
            check(1680, 4, 8)
            onNodeWithText("Song 1").performMouseInput { moveTo(center) }
            onNodeWithContentDescription("最近添加，下一页").assertIsDisplayed()
            onNodeWithContentDescription("每日推荐，下一页").assertDoesNotExist()
            check(400, 1, 2)
            onNodeWithText("Daily Song 1").performMouseInput { moveTo(center) }
            onNodeWithContentDescription("每日推荐，下一页").assertIsDisplayed()
            onNodeWithContentDescription("最近添加，下一页").assertDoesNotExist()
            assertEquals(initialTop, latestTop())
        }

    private class Entry(override val key: String) : Screen {
        @Composable override fun Content() = Unit
    }

    private fun runShortcutTest(
        count: Int,
        initialWidth: Int,
        scrolled: Boolean = false,
        resizing: MutableState<Boolean>? = null,
        check: ComposeUiTest.(MutableIntState) -> Unit,
    ) {
        val original = EntryPanel.screenEntry.value
        try {
            EntryPanel.screenEntry.value = (1..count).map { Entry("entry-$it") }
            runDesktopComposeUiTest(width = 1680, height = 600) {
                val width = mutableIntStateOf(initialWidth)
                setContent {
                    CompositionLocalProvider(
                        LocalDensity provides Density(1f),
                        LocalWindowResizeInProgress provides resizing,
                    ) {
                        MaterialTheme {
                            LookaheadScope {
                                WindowWrapper(Modifier.width(width.intValue.dp)) {
                                    val entries = EntryPanel.register()
                                    HomeGrid(bottom = 88.dp) {
                                        if (scrolled) {
                                            item(span = { GridItemSpan(maxLineSpan) }) {
                                                Spacer(Modifier.height(600.dp))
                                            }
                                        }
                                        entries()
                                    }
                                }
                            }
                        }
                    }
                }
                if (scrolled) onNode(hasScrollToIndexAction()).performScrollToIndex(1)
                check(width)
            }
        } finally {
            EntryPanel.screenEntry.value = original
        }
    }

    @Test
    fun shortcutsTrackTheEdgeDuringResizeAndAnimateOnlyTheColumnChange() {
        val dragging = mutableStateOf(false)
        runShortcutTest(count = 9, initialWidth = 900, resizing = dragging) { width ->
            fun third() = onNodeWithText("entry-3").fetchSemanticsNode().boundsInRoot
            val start = third()
            mainClock.autoAdvance = false
            runOnIdle { dragging.value = true }
            for (w in (896 downTo 848 step 4) + (852..900 step 4)) {
                runOnIdle { width.intValue = w }
                mainClock.advanceTimeByFrame()
                val bounds = third()
                assertEquals(start.top, bounds.top)
                val leftMargin = onNodeWithText("entry-1").fetchSemanticsNode().boundsInRoot.left
                assertTrue(kotlin.math.abs(w - bounds.right - leftMargin) <= 1f,
                    "Width $w, left margin $leftMargin, third entry $bounds")
            }
            runOnIdle { width.intValue = 820 }
            mainClock.advanceTimeBy(80)
            val moving = third()
            mainClock.advanceTimeBy(1000)
            val end = third()
            assertTrue(moving.left > end.left && moving.left < start.left)
            assertTrue(moving.top > start.top && moving.top < end.top)
            runOnIdle { dragging.value = false }
            repeat(6) {
                mainClock.advanceTimeByFrame()
                assertEquals(end, third())
            }
        }
    }

    @Test
    fun shortcutsAnimateAcrossRowsInBothDirectionsAtTheExpandedBreakpoint() =
        runShortcutTest(count = 9, initialWidth = 839) { width ->
            // 第三个入口在第二行左侧与第一行右侧之间移动。
            fun third() = onNodeWithText("entry-3").fetchSemanticsNode()
            val id = third().id
            val two = third().boundsInRoot
            mainClock.autoAdvance = false
            fun resizeTo(dp: Int, millis: Long) {
                runOnIdle { width.intValue = dp }
                mainClock.advanceTimeBy(millis)
                assertEquals(id, third().id)
            }
            resizeTo(840, 80)
            val expanding = third().boundsInRoot
            mainClock.advanceTimeBy(1000)
            val three = third().boundsInRoot
            assertEquals(0f, three.top)
            resizeTo(839, 80)
            val shrinking = third().boundsInRoot
            for (frame in listOf(expanding, shrinking)) {
                assertTrue(frame.left > two.left && frame.left < three.left, "x: $two → $frame → $three")
                assertTrue(frame.top < two.top && frame.top > three.top, "y: $two → $frame → $three")
                assertTrue(frame.width < two.width && frame.width > three.width, "width: $two → $frame → $three")
                assertEquals(two.height, frame.height)
            }
            mainClock.advanceTimeBy(1000)
            assertEquals(two, third().boundsInRoot)
            // 拖动窗口时在动画中途折返，入口仍应回到原位。
            resizeTo(840, 64)
            resizeTo(839, 1000)
            assertEquals(two, third().boundsInRoot)
        }

    @Test
    fun shortcutsStayVisibleWhileReflowingAtTheBottomOfThePage() =
        runShortcutTest(count = 9, initialWidth = 839, scrolled = true) { width ->
            fun cell(index: Int) = onNodeWithText("entry-$index").fetchSemanticsNode().boundsInRoot
            val first = cell(1)
            val last = cell(9)
            mainClock.autoAdvance = false
            runOnIdle { width.intValue = 840 }
            mainClock.advanceTimeBy(96)
            val movingTop = cell(1).top
            assertEquals(last.height, cell(9).height)
            mainClock.advanceTimeBy(1000)
            assertEquals(last.bottom, cell(9).bottom)
            assertTrue(movingTop > first.top && movingTop < cell(1).top)
        }

    @Test
    fun shortcutsWithDifferentLabelLengthsShareWidthEqually() =
        runShortcutTest(count = 3, initialWidth = 651) { width ->
            val labels = listOf("歌曲", "Wiedergabeverlauf", "设置")
            runOnIdle { EntryPanel.screenEntry.value = labels.map { Entry(it) } }
            fun check(available: Int) {
                runOnIdle { width.intValue = available }
                val widths = labels.map { onNodeWithText(it).fetchSemanticsNode().boundsInRoot.width }
                assertTrue(widths.max() - widths.min() <= 1f, "width=$available, cells=$widths")
            }
            check(651)
            check(840)
        }

    @Test
    fun shortcutsKeepHeightSpacingAndAnUnstretchedLastCellWhenSwitchingColumns() =
        runShortcutTest(count = 7, initialWidth = 400) { width ->
            fun cell(index: Int) = onNodeWithText("entry-$index").fetchSemanticsNode().boundsInRoot
            val height = cell(1).height
            assertTrue(height >= 80f)
            fun check(available: Int, columns: Int, margin: Int) {
                runOnIdle { width.intValue = available }
                val first = cell(1)
                assertEquals(margin.toFloat(), first.left)
                assertEquals((available - margin).toFloat(), cell(columns).right)
                assertEquals(8f, cell(2).left - first.right)
                assertEquals(8f, cell(columns + 1).top - first.bottom)
                assertEquals(height, first.height)
                assertEquals(first.width, cell(7).width)
                assertEquals(first.left, cell(7).left)
            }
            check(400, 2, 16)
            check(720, 2, 19)
            check(960, 3, 26)
            check(1680, 3, 272)
            check(400, 2, 16)
        }
}
