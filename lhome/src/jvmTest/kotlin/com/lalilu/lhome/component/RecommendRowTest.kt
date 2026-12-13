package com.lalilu.lhome.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.lalilu.WindowWrapper
import com.lalilu.extensions.SharedContext
import com.lalilu.extensions.SharedMap
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class RecommendRowTest {
    @Composable
    private fun Cards(
        state: LazyListState,
        count: Int,
        daily: Boolean = true,
        onClick: (Int) -> Unit = {},
    ) {
        RecommendRow(
            state = state,
            cardWidth = if (daily) DailyCardWidth else LatestCardWidth,
            items = (0 until count).toList(),
            getId = { it },
            onClick = { index, sharedMap ->
                assertEquals("cover-$index", sharedMap["COVER"])
                onClick(index)
            },
        ) { index, modifier, open ->
            Spacer(
                modifier.height(40.dp).background(Color.White).testTag("card-$index")
                    .clickable(interactionSource = null, indication = null) {
                        open(mapOf("COVER" to "cover-$index"))
                    }
            )
        }
    }

    @Test
    fun compactKeepsOriginalCardSizesAndHasNoPagingControls() =
        runDesktopComposeUiTest(width = 400, height = 180) {
            val daily = mutableStateOf(true)
            setContent {
                WindowWrapper {
                    val state = rememberLazyListState()
                    Column {
                        Row { RowPaging(state, 10, "测试") }
                        Cards(state, 10, daily.value)
                    }
                }
            }
            fun card(index: Int) = onNodeWithTag("card-$index").fetchSemanticsNode().boundsInRoot
            for (isDaily in listOf(true, false)) {
                runOnIdle { daily.value = isDaily }
                onNodeWithContentDescription("测试，下一页").assertDoesNotExist()
                assertEquals(16f, card(0).left)
                assertEquals(10f, card(0).top)
                assertEquals(if (isDaily) 250f else 120f, card(0).width)
                assertEquals(15f, card(1).left - card(0).right)
            }
        }

    @Test
    fun resizingAcrossBreakpointsKeepsCardSizeSpacingAndScrollPositionAtFractionalScale() =
        runDesktopComposeUiTest(width = 1600, height = 180) {
            val width = mutableIntStateOf(400)
            val daily = mutableStateOf(true)
            lateinit var state: LazyListState
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1.25f)) {
                    WindowWrapper(Modifier.width(width.intValue.dp)) {
                        state = rememberLazyListState(1, 25)
                        Cards(state, 20, daily.value)
                    }
                }
            }
            val widths = listOf(400, 599, 600, 601, 720, 839, 840, 841, 960, 1199, 1200, 1201)
            for (isDaily in listOf(true, false)) {
                runOnIdle { daily.value = isDaily }
                val cardPx = if (isDaily) 313 else 150
                var lastWidth = 0
                var lastPadding = 0
                var narrowCount = 0
                for (dp in widths + widths.reversed()) {
                    runOnIdle { width.intValue = dp }
                    runOnIdle {
                        val info = state.layoutInfo
                        val items = info.visibleItemsInfo
                        assertEquals(1, state.firstVisibleItemIndex)
                        assertEquals(25, state.firstVisibleItemScrollOffset)
                        items.forEach { assertEquals(cardPx, it.size, "width = $dp dp") }
                        items.zipWithNext { a, b -> assertEquals(cardPx + 19, b.offset - a.offset) }
                        if (kotlin.math.abs(dp - lastWidth) == 1) {
                            assertTrue(kotlin.math.abs(info.beforeContentPadding - lastPadding) <= 1)
                        }
                        if (dp == 400) narrowCount = items.size
                        if (dp == 1200) assertTrue(items.size > narrowCount)
                        lastWidth = dp
                        lastPadding = info.beforeContentPadding
                    }
                }
            }
        }

    @Test
    fun arrowsAppearOnlyWhenTheFixedCardsOverflow() =
        runDesktopComposeUiTest(width = 850, height = 180) {
            val width = mutableIntStateOf(824)
            val daily = mutableStateOf(true)
            setContent {
                WindowWrapper(Modifier.width(width.intValue.dp)) {
                    val state = rememberLazyListState()
                    val count = if (daily.value) 3 else 6
                    Column {
                        Row { RowPaging(state, count, "测试") }
                        Cards(state, count, daily.value)
                    }
                }
            }
            // 两侧各留 22dp，三张大卡片占 780dp，六张小卡片占 795dp。
            for ((isDaily, exactFit) in listOf(true to 824, false to 839)) {
                runOnIdle {
                    daily.value = isDaily
                    width.intValue = exactFit
                }
                val next = onNodeWithContentDescription("测试，下一页")
                next.assertDoesNotExist()
                runOnIdle { width.intValue = exactFit - 1 }
                next.assertIsEnabled()
                runOnIdle { width.intValue = exactFit + 1 }
                next.assertDoesNotExist()
            }
        }

    @Test
    fun pagingUsesTheNumberOfWholeCardsThatFitAfterResizeWithinOneSizeClass() =
        runDesktopComposeUiTest(width = 1200, height = 180) {
            val width = mutableIntStateOf(840)
            lateinit var state: LazyListState
            setContent {
                WindowWrapper(Modifier.width(width.intValue.dp)) {
                    state = rememberLazyListState()
                    Column {
                        Row { RowPaging(state, 20, "测试") }
                        Cards(state, 20)
                    }
                }
            }
            val next = onNodeWithContentDescription("测试，下一页")
            next.performClick()
            runOnIdle {
                assertEquals(3, state.firstVisibleItemIndex)
                width.intValue = 1150
            }
            next.performClick()
            runOnIdle { assertEquals(7, state.firstVisibleItemIndex) }
            onNodeWithContentDescription("测试，上一页").performClick()
            runOnIdle { assertEquals(3, state.firstVisibleItemIndex) }
        }

    @Test
    fun pagingClampsLastPageAndMirrorsForRtl() =
        runDesktopComposeUiTest(width = 1200, height = 180) {
            val direction = mutableStateOf(LayoutDirection.Ltr)
            lateinit var state: LazyListState
            setContent {
                CompositionLocalProvider(LocalLayoutDirection provides direction.value) {
                    WindowWrapper {
                        state = rememberLazyListState()
                        Column {
                            Row { RowPaging(state, 15, "最近添加") }
                            Cards(state, 15, daily = false)
                        }
                    }
                }
            }
            val previous = onNodeWithContentDescription("最近添加，上一页")
            val next = onNodeWithContentDescription("最近添加，下一页")
            for (dir in listOf(LayoutDirection.Ltr, LayoutDirection.Rtl)) {
                runOnIdle { direction.value = dir }
                previous.assertIsNotEnabled()
                val previousX = previous.fetchSemanticsNode().boundsInRoot.left
                val nextX = next.fetchSemanticsNode().boundsInRoot.left
                assertEquals(dir == LayoutDirection.Ltr, previousX < nextX)
                next.assertIsEnabled().performClick()
                next.assertIsNotEnabled()
                runOnIdle {
                    assertEquals(6, state.firstVisibleItemIndex)
                    assertEquals(64, state.firstVisibleItemScrollOffset)
                    assertEquals(14, state.layoutInfo.visibleItemsInfo.last().index)
                }
                previous.assertIsEnabled().performClick()
                previous.assertIsNotEnabled()
                runOnIdle { assertEquals(0, state.firstVisibleItemIndex) }
            }
        }

    @Test
    fun pagingArrowsUseTheDarkThemeEvenWhenTheWindowContentColorIsBlack() =
        runDesktopComposeUiTest(width = 840, height = 150) {
            setContent {
                MaterialTheme(colorScheme = darkColorScheme(onSurfaceVariant = Color.White)) {
                    CompositionLocalProvider(LocalContentColor provides Color.Black) {
                        WindowWrapper(Modifier.background(Color.Black)) {
                            val state = rememberLazyListState()
                            Column {
                                Row { RowPaging(state, 10, "每日推荐") }
                                Cards(state, 10)
                            }
                        }
                    }
                }
            }
            fun peakBrightness(action: String): Float {
                val pixels = onNodeWithContentDescription("每日推荐，$action").captureToImage().toPixelMap()
                return (0 until pixels.width).maxOf { x ->
                    (0 until pixels.height).maxOf { y -> pixels[x, y].red }
                }
            }
            val enabled = peakBrightness("下一页")
            val disabled = peakBrightness("上一页")
            assertTrue(enabled > .7f, "下一页箭头需要在深色背景上清晰可见，实测 $enabled")
            assertTrue(disabled in .15f.. .5f, "禁用的上一页箭头应更淡，实测 $disabled")
        }

    @Test
    fun pressingTheCoverKeepsFocusOnTheWholeCard() =
        runDesktopComposeUiTest(width = 250, height = 320) {
            var opened = 0
            setContent {
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    MaterialTheme {
                        RecommendCard(
                            modifier = Modifier.width(DailyCardWidth).testTag("card"),
                            title = "Title",
                            subTitle = "Artist",
                            onClick = { opened++ },
                        )
                    }
                }
            }
            val card = onNodeWithTag("card")
            card.performMouseInput { moveTo(center); press() }
            card.assertIsFocused()
            card.performMouseInput { release() }
            runOnIdle { assertEquals(1, opened) }
        }

    @Test
    fun focusWithoutFadeUsesTheMeasuredPaddingOnBothSidesAfterResize() =
        runDesktopComposeUiTest(width = 1000, height = 90) {
            val state = LazyListState()
            var width by mutableIntStateOf(400)
            var direction by mutableStateOf(LayoutDirection.Ltr)
            setContent {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    WindowWrapper(Modifier.width(width.dp)) {
                        Cards(state, 12)
                    }
                }
            }
            for (dir in LayoutDirection.entries) {
                for ((dp, last) in listOf(400 to 3, 1000 to 5)) {
                    runOnIdle {
                        width = dp
                        direction = dir
                        state.requestScrollToItem(2, 80)
                    }
                    onNodeWithTag("card-2").performMouseInput { click() }
                    runOnIdle {
                        val info = state.layoutInfo
                        val card = info.visibleItemsInfo.first { it.index == 2 }
                        assertEquals(info.beforeContentPadding, card.offset - info.viewportStartOffset, "$dp dp, $dir")
                    }
                    onNodeWithTag("card-$last").performMouseInput { click() }
                    runOnIdle {
                        val info = state.layoutInfo
                        val card = info.visibleItemsInfo.first { it.index == last }
                        assertEquals(info.afterContentPadding, info.viewportEndOffset - card.offset - card.size, "$dp dp, $dir")
                    }
                }
            }
        }

    @Test
    fun mouseFocusScrollsInsideFadeAndReleaseOpensImmediately() =
        runDesktopComposeUiTest(width = 1200, height = 90) {
            val state = LazyListState()
            val opened = mutableListOf<Int>()
            setContent {
                WindowWrapper(Modifier.background(Color.Black)) {
                    Cards(state, 12) { opened += it }
                }
            }
            mainClock.autoAdvance = false
            val card = onNodeWithTag("card-4")
            card.performMouseInput { moveTo(center); press() }
            mainClock.advanceTimeBy(48)
            runOnIdle {
                assertTrue(opened.isEmpty())
                assertTrue(state.firstVisibleItemScrollOffset in 1..189)
            }
            card.performMouseInput { release() }
            runOnIdle {
                assertEquals(listOf(4), opened)
                assertTrue(state.isScrollInProgress)
            }
            mainClock.autoAdvance = true
            waitForIdle()
            assertEquals(1152f, card.fetchSemanticsNode().boundsInRoot.right)
            assertTrue(onRoot().captureToImage().toPixelMap()[1151, 30].red > .99f)
            onNodeWithTag("card-0").performMouseInput { click() }
            waitForIdle()
            assertEquals(listOf(4, 0), opened)
            assertFalse(state.canScrollBackward)
            assertTrue(onRoot().captureToImage().toPixelMap()[32, 30].red > .99f)
        }

    @Test
    fun quickClickKeepsTheRightFadeAndReturnsToAnOpaqueCard() =
        checkSharedFade(LayoutDirection.Ltr)

    @Test
    fun quickClickKeepsTheLeftFadeInRtl() =
        checkSharedFade(LayoutDirection.Rtl)

    @Test
    fun goingBackBeforeFocusScrollFinishesStillRevealsTheCard() =
        checkSharedFade(LayoutDirection.Ltr, earlyBack = true)

    @Test
    fun quickClickDuringFadeExpansionKeepsTheCurrentMaskWidth() =
        checkSharedFade(LayoutDirection.Ltr, duringFade = true)

    @OptIn(ExperimentalSharedTransitionApi::class)
    private fun checkSharedFade(
        direction: LayoutDirection,
        earlyBack: Boolean = false,
        duringFade: Boolean = false,
    ) =
        runDesktopComposeUiTest(width = 1400, height = 90) {
            var width by mutableIntStateOf(if (duringFade) 1199 else 1200)
            val state = LazyListState()
            var detail by mutableStateOf<SharedMap?>(null)
            lateinit var transition: SharedTransitionScope
            setContent {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    WindowWrapper(Modifier.background(Color.Black).padding(horizontal = 100.dp).width(width.dp)) {
                        SharedTransitionLayout {
                            transition = this
                            AnimatedContent(detail, label = "navigation") { target ->
                                val animation = this
                                if (target != null) {
                                    SharedContext(target, transition, animation) {
                                        Column(Modifier.fillMaxSize()) {
                                            Spacer(Modifier.fillMaxWidth().height(50.dp).sharedElementV2("COVER").background(Color.White))
                                            Spacer(Modifier.fillMaxWidth().height(20.dp).sharedBoundsV2("TITLE").background(Color.White))
                                        }
                                    }
                                } else {
                                    RecommendRow(
                                        state = state,
                                        cardWidth = DailyCardWidth,
                                        items = (0..9).toList(),
                                        getId = { it },
                                        onClick = { _, map -> detail = map },
                                    ) { index, modifier, open ->
                                        val keys = mapOf("COVER" to "cover-$index", "TITLE" to "title-$index")
                                        SharedContext(keys, transition, animation) {
                                            Column(
                                                modifier.testTag("cover-$index")
                                                    .clickable(interactionSource = null, indication = null) { open(sharedMap) }
                                            ) {
                                                Spacer(Modifier.fillMaxWidth().height(40.dp).sharedElementV2("COVER").background(Color.White))
                                                Spacer(Modifier.fillMaxWidth().height(20.dp).sharedBoundsV2("TITLE").background(Color.White))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // 模拟居中的 1200dp 内容区，右边缘在 1300，渐隐从 1252 开始。
            fun x(position: Int) = if (direction == LayoutDirection.Rtl) 1399 - position else position
            fun brightness() = onRoot().captureToImage().toPixelMap()[x(1250), 30].red
            waitForIdle()
            mainClock.autoAdvance = false
            val cover = onNodeWithTag("cover-4")
            if (duringFade) {
                runOnIdle { width = 1200 }
                mainClock.advanceTimeBy(80)
                cover.performMouseInput { moveTo(center, delayMillis = 0); press() }
                mainClock.advanceTimeBy(32)
            }
            // click() 自带 60ms 按压时间。动画中单独松手，才能与松手前的最后一帧比较。
            val before = onRoot().captureToImage().toPixelMap()[x(1288), 30].red
            if (duringFade) assertTrue(before in .25f.. .85f, "应在渐隐展开途中点击，实测 $before")
            cover.performMouseInput { if (duringFade) release() else click() }
            var last = 0f
            var intermediate = false
            repeat(if (earlyBack) 3 else 11) { frame ->
                mainClock.advanceTimeByFrame()
                waitForIdle()
                val pixels = onRoot().captureToImage().toPixelMap()
                if (frame == 0) {
                    assertTrue(transition.isTransitionActive)
                    assertTrue(state.isScrollInProgress)
                    // 封面与标题均应承接列表渐隐，不能在首帧跳亮或露出视口外的内容。
                    for (y in listOf(30, 60)) {
                        assertEquals(before, pixels[x(1288), y].red, .03f, "共享元素首帧应沿用点击时的遮罩")
                        if (!duringFade) assertTrue(pixels[x(1276), y].red in .45f.. .55f)
                        assertTrue(pixels[x(1298), y].red < .03f)
                        assertTrue(pixels[x(1310), y].red < .01f)
                    }
                }
                assertTrue(pixels[x(1250), 30].red > .99f, "遮罩不应随封面移动，帧 $frame")
                val current = pixels[x(1298), 30].red
                assertTrue(current >= last - .01f, "渐隐反复闪烁，帧 $frame")
                if (current in .1f.. .9f) intermediate = true
                last = current
            }
            if (!earlyBack) {
                assertTrue(intermediate && last > .99f)
                mainClock.autoAdvance = true
                waitForIdle()
                mainClock.autoAdvance = false
            }
            runOnIdle {
                assertEquals("cover-4", detail?.get("COVER"))
                if (earlyBack) assertTrue(state.isScrollInProgress)
                detail = null
            }
            mainClock.advanceTimeBy(32)
            waitForIdle()
            assertTrue(transition.isTransitionActive)
            // 大图和归位后的卡片都覆盖此点，脱离过渡层后也应保持不透明。
            val deadline = mainClock.currentTime + 2000
            while (transition.isTransitionActive && mainClock.currentTime < deadline) {
                assertTrue(brightness() > .99f, "封面在返回动画中变暗，时间 ${mainClock.currentTime}ms")
                mainClock.advanceTimeByFrame()
                waitForIdle()
            }
            assertFalse(transition.isTransitionActive)
            assertTrue(brightness() > .99f)
            mainClock.autoAdvance = true
            waitForIdle()
            val card = onNodeWithTag("cover-4").fetchSemanticsNode().boundsInRoot
            if (direction == LayoutDirection.Rtl) assertEquals(148f, card.left)
            else assertEquals(1252f, card.right)
            assertTrue(brightness() > .99f)
        }

    @Test
    fun touchingLastCardOpensImmediatelyAndFocusStopsAtTheEnd() =
        runDesktopComposeUiTest(width = 1200, height = 90) {
            val state = LazyListState()
            val opened = mutableListOf<Int>()
            setContent {
                WindowWrapper(Modifier.background(Color.Black)) {
                    Cards(state, 9, daily = false) {
                        opened += it
                    }
                }
            }
            onNodeWithTag("card-8").performTouchInput { click() }
            waitForIdle()
            assertEquals(listOf(8), opened)
            assertFalse(state.canScrollForward)
            assertEquals(1168f, onNodeWithTag("card-8").fetchSemanticsNode().boundsInRoot.right)
            assertTrue(onRoot().captureToImage().toPixelMap()[1167, 30].red > .99f)
        }

    @Test
    fun fullyVisibleLatestCardStillClearsTheFadeInBothDirectionsAtFractionalScale() =
        runDesktopComposeUiTest(width = 1500, height = 100) {
            val opened = mutableListOf<Int>()
            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1.25f),
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                ) {
                    WindowWrapper {
                        val state = rememberLazyListState(initialFirstVisibleItemIndex = 1)
                        Cards(state, 14, daily = false) { opened += it }
                    }
                }
            }
            fun right(index: Int) = onNodeWithTag("card-$index").fetchSemanticsNode().boundsInRoot.right
            assertEquals(1460f, right(1))
            onNodeWithTag("card-1").performMouseInput { click() }
            assertEquals(1440f, right(1))
            onNodeWithTag("card-9").performMouseInput { click() }
            assertEquals(210f, right(9))
            assertEquals(listOf(1, 9), opened)
        }

    @Test
    fun successiveClicksDispatchImmediatelyWithoutReplayingAStaleClick() =
        runDesktopComposeUiTest(width = 1200, height = 90) {
            val state = LazyListState()
            val opened = mutableListOf<Int>()
            setContent {
                WindowWrapper {
                    Cards(state, 12) { opened += it }
                }
            }
            mainClock.autoAdvance = false
            onNodeWithTag("card-2").performClick()
            runOnIdle {
                assertEquals(listOf(2), opened)
                assertEquals(0, state.firstVisibleItemScrollOffset)
            }
            onNodeWithTag("card-4").performClick()
            assertEquals(listOf(2, 4), opened)
            onNodeWithTag("card-3").performClick()
            mainClock.advanceTimeBy(300)
            assertEquals(listOf(2, 4, 3), opened)
            assertEquals(190, state.firstVisibleItemScrollOffset)
        }

    @Test
    fun compactCardOpensWithoutWaitingForAScroll() =
        runDesktopComposeUiTest(width = 400, height = 90) {
            val state = LazyListState()
            val opened = mutableListOf<Int>()
            setContent {
                WindowWrapper {
                    Cards(state, 12) { opened += it }
                }
            }
            mainClock.autoAdvance = false
            onNodeWithTag("card-1").performTouchInput { click() }
            runOnIdle {
                assertEquals(listOf(1), opened)
                assertEquals(0, state.firstVisibleItemScrollOffset)
            }
        }

    @Test
    fun scrollingAwayFromAndBackToTheStartAnimatesOnlyTheLeadingEdge() =
        runDesktopComposeUiTest(width = 1200, height = 90) {
            val state = LazyListState()
            setContent {
                WindowWrapper(Modifier.background(Color.Black)) {
                    Cards(state, 14)
                }
            }
            waitForIdle()
            mainClock.autoAdvance = false
            runOnIdle { state.requestScrollToItem(0, 100) }
            mainClock.advanceTimeBy(112)
            val expanding = onRoot().captureToImage().toPixelMap()
            assertTrue(expanding[12, 30].red in .2f.. .9f)
            assertTrue(expanding[36, 30].red > .99f)
            assertEquals(.5f, expanding[1175, 30].red, .05f)
            mainClock.advanceTimeBy(160)
            runOnIdle { state.requestScrollToItem(0) }
            mainClock.advanceTimeBy(48)
            // 到头时前 32px 是留白，第一张封面仍应带有尚未收完的渐隐。
            val shrinking = onRoot().captureToImage().toPixelMap()
            assertTrue(shrinking[33, 30].red in .7f.. .95f)
            assertEquals(.5f, shrinking[1175, 30].red, .05f)
            mainClock.advanceTimeBy(200)
            assertTrue(onRoot().captureToImage().toPixelMap()[33, 30].red > .99f)
        }

    @Test
    fun fadeExpandsAndShrinksInWidthAcrossTheBreakpoint() =
        runDesktopComposeUiTest(width = 1200, height = 90) {
            var width by mutableIntStateOf(1199)
            setContent {
                WindowWrapper(Modifier.width(width.dp).background(Color.Black)) {
                    Cards(rememberLazyListState(initialFirstVisibleItemScrollOffset = 100), 14)
                }
            }
            mainClock.autoAdvance = false
            for (target in listOf(1200, 1199)) {
                runOnIdle { width = target }
                mainClock.advanceTimeBy(112)
                val middle = onRoot().captureToImage().toPixelMap()
                for (x in listOf(12, target - 13)) {
                    assertTrue(middle[x, 30].red in .2f.. .9f, "渐隐宽度应处于过渡中，x=$x, width=$target")
                }
                // 宽度还没扩展到 36px 的位置应保持纯白，区分宽度动画和整层透明度动画。
                for (x in listOf(36, target - 37)) assertTrue(middle[x, 30].red > .99f)
                mainClock.advanceTimeBy(200)
                val settled = onRoot().captureToImage().toPixelMap()
                for (x in listOf(24, target - 25)) {
                    assertEquals(if (target == 1200) .5f else 1f, settled[x, 30].red, .05f)
                }
            }
        }

    @Test
    fun onlyScrollableEdgesFadeOver48dpAtTheWidthLimit() =
        runDesktopComposeUiTest(width = 1200, height = 90) {
            val width = mutableIntStateOf(1199)
            setContent {
                WindowWrapper(Modifier.width(width.intValue.dp).background(Color.Black)) {
                    val state = rememberLazyListState(initialFirstVisibleItemScrollOffset = 100)
                    Cards(state, 14)
                }
            }
            val narrow = onRoot().captureToImage().toPixelMap()
            assertTrue(narrow[1, 30].red > .95f)
            runOnIdle { width.intValue = 1200 }
            val wide = onRoot().captureToImage().toPixelMap()
            for (edge in listOf<(Int) -> Int>({ it }, { 1199 - it })) {
                assertTrue(wide[edge(1), 30].red < .05f)
                assertTrue(wide[edge(24), 30].red in .43f.. .57f)
                assertTrue(wide[edge(48), 30].red > .95f)
            }
        }
}
