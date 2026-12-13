package com.lalilu

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

@OptIn(ExperimentalTestApi::class)
class WindowWrapperTest {
    @Test
    fun firstMeasureUsesRemainingSpaceEvenWhileTheSidebarChangesWidth() =
        runDesktopComposeUiTest(width = 2000, height = 160) {
            val sidebar = mutableStateOf(240.dp)
            var measuredWidth = 0
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(2f)) {
                    Row(Modifier.fillMaxSize()) {
                        Spacer(Modifier.width(sidebar.value))
                        WindowWrapper(Modifier.weight(1f)) {
                            val info = LocalWindowInfo.current
                            val px = info.containerSize
                            val dp = info.containerDpSize
                            val columns = adaptiveValue({ 1 }, { 2 }, { 3 }).value
                            // 每次测量都检查，避免等待空闲后漏掉使用上一帧尺寸的布局。
                            Layout(content = {}, modifier = Modifier.fillMaxSize()) { _, constraints ->
                                val actual = IntSize(constraints.maxWidth, constraints.maxHeight)
                                measuredWidth = actual.width
                                assertEquals(actual, px)
                                assertEquals(DpSize((actual.width / 2f).dp, 80.dp), dp)
                                assertEquals(if (actual.width >= 1680) 3 else 2, columns)
                                layout(actual.width, actual.height) {}
                            }
                        }
                    }
                }
            }
            runOnIdle { assertEquals(1520, measuredWidth) }
            for ((width, expected) in listOf(160 to 1680, 161 to 1678, 0 to 2000, 240 to 1520)) {
                runOnIdle { sidebar.value = width.dp }
                runOnIdle { assertEquals(expected, measuredWidth) }
            }
        }

    @Test
    fun smallDescendantsAndModifiersFollowTheirPaneAcrossAllFiveWidths() =
        runDesktopComposeUiTest(width = 1700, height = 100) {
            val width = mutableStateOf(599.dp)
            var result = 0 to 0
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    WindowWrapper(Modifier.width(width.value)) {
                        Box(Modifier.size(32.dp)) {
                            val value = adaptiveValue({ 1 }, { 2 }, { 3 }, { 4 }, { 5 }).value
                            val modifier = Modifier.adaptive(
                                compact = { width(1.dp) },
                                medium = { width(2.dp) },
                                expanded = { width(3.dp) },
                                large = { width(4.dp) },
                                extraLarge = { width(5.dp) },
                            )
                            Layout(content = {}, modifier = modifier) { _, constraints ->
                                result = value to constraints.maxWidth
                                layout(constraints.maxWidth, 1) {}
                            }
                        }
                    }
                }
            }
            for ((dp, expected) in listOf(599 to 1, 600 to 2, 840 to 3, 1200 to 4, 1600 to 5, 400 to 1)) {
                runOnIdle { width.value = dp.dp }
                runOnIdle { assertEquals(expected to expected, result, "width = $dp") }
            }
        }

    // 用独立组件和稳定参数计数，避免把父布局本身的重组也算进去。
    @Composable
    private fun WidthReader(onApplied: (Int) -> Unit) {
        val columns = adaptiveValue({ 1 }, { 2 }, { 3 }).value
        SideEffect { onApplied(columns) }
    }

    @Test
    fun widthOnlyReaderRecomposesOnlyWhenCrossingABreakpoint() =
        runDesktopComposeUiTest(width = 1000, height = 600) {
            val size = mutableStateOf(IntSize(700, 500))
            var measured = IntSize.Zero
            val applied = mutableListOf<Int>()
            val record: (Int) -> Unit = { applied.add(it) }
            val density = Density(1f)

            setContent {
                CompositionLocalProvider(LocalDensity provides density) {
                    WindowWrapper(Modifier.size(size.value.width.dp, size.value.height.dp)) {
                        Spacer(Modifier.fillMaxSize().onSizeChanged { measured = it })
                        WidthReader(record)
                    }
                }
            }
            for (target in listOf(
                IntSize(700, 500), IntSize(700, 300), IntSize(780, 400), IntSize(839, 500),
                IntSize(840, 500), IntSize(900, 300), IntSize(839, 300),
            )) {
                runOnIdle { size.value = target }
                runOnIdle { assertEquals(target, measured) }
            }
            runOnIdle { assertEquals(listOf(2, 3, 2), applied) }
        }

    @Test
    fun sameSizeRecompositionUsesLatestProviderAndAllowsNullValues() =
        runDesktopComposeUiTest(width = 800, height = 100) {
            val input = mutableStateOf<String?>("before")
            lateinit var result: State<String?>
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    WindowWrapper {
                        val captured = input.value
                        result = adaptiveValue(compact = { error("unexpected fallback") }, medium = { captured })
                    }
                }
            }
            val first = runOnIdle {
                assertEquals("before", result.value)
                input.value = "after"
                result
            }
            runOnIdle {
                assertSame(first, result)
                assertEquals("after", result.value)
                input.value = null
            }
            runOnIdle { assertNull(result.value) }
        }

    @Test
    fun nestedPaneInheritsOnlyUnboundedAxisAndReactsToDensityChanges() =
        runDesktopComposeUiTest(width = 1600, height = 400) {
            val scale = mutableStateOf(1f)
            var outerWidth = 0
            var innerSize = DpSize.Zero
            var columns = 0
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(scale.value)) {
                    WindowWrapper {
                        outerWidth = LocalWindowInfo.current.containerSize.width
                        Column(Modifier.wrapContentHeight(unbounded = true)) {
                            WindowWrapper(Modifier.fillMaxWidth(0.5f)) {
                                innerSize = LocalWindowInfo.current.containerDpSize
                                columns = adaptiveValue({ 1 }, { 2 }).value
                                Spacer(Modifier.size(24.dp))
                            }
                        }
                    }
                }
            }
            runOnIdle {
                assertEquals(1600, outerWidth)
                assertEquals(DpSize(800.dp, 400.dp), innerSize)
                assertEquals(2, columns)
                scale.value = 2f
            }
            runOnIdle {
                assertEquals(1600, outerWidth)
                assertEquals(DpSize(400.dp, 200.dp), innerSize)
                assertEquals(1, columns)
            }
        }
}
