package com.lalilu.lmusic.component

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePainter
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import coil3.compose.asPainter
import coil3.decode.DataSource
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.lalilu.LMusicTheme
import com.lalilu.LocalSeedColor
import com.lalilu.coverHighlight
import com.lalilu.coverThemeColors
import com.lalilu.lhome.screen.HomeScreen
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmusic.screen.SidebarCell
import com.lalilu.lmusic.screen.SidebarItem
import com.lalilu.lmusic.screen.SidebarRowInfo
import com.lalilu.lmusic.screen.SidebarSelection
import com.lalilu.themeBackground
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class PlayingInfoCardTest {
    @Test fun darkCoverTransition() = checkCoverTransition(dark = true)
    @Test fun lightCoverTransition() = checkCoverTransition(dark = false)

    private fun checkCoverTransition(dark: Boolean) =
        runDesktopComposeUiTest(width = 240, height = 140) {
            mainClock.autoAdvance = false
            val row = SidebarItem.Visit("song", 0, HomeScreen, SidebarRowInfo("Title", null, "Artist"))
            val song = LAudio(title = "Title", subtitle = "Artist")
            lateinit var seed: MutableState<Color>
            lateinit var expected: List<Color>
            setContent {
                LMusicTheme(isDarkTheme = dark) {
                    seed = LocalSeedColor.current
                    val colors = MaterialTheme.colorScheme
                    expected = listOf(colors.background, colors.primaryContainer, colors.primary)
                    Box(Modifier.fillMaxSize().themeBackground()) {
                        SidebarCell(row, SidebarSelection.Primary)
                        PlayingInfoCard(
                            modifier = Modifier.align(Alignment.BottomCenter).size(240.dp, 72.dp),
                            feature = seed.value,
                            currentPlaying = { song },
                        )
                    }
                }
            }
            fun sampleAfter(ms: Long): List<Color> {
                mainClock.advanceTimeBy(ms)
                val pixels = onRoot().captureToImage().toPixelMap()
                // 空白背景、选中行右侧、播放按钮上沿内侧，避开图标和文字。
                return listOf(pixels[120, 62], pixels[204, 22], pixels[179, 92])
            }
            runOnUiThread { seed.value = Color.Red }
            val start = sampleAfter(800)
            assertEquals(expected, start)
            runOnUiThread { seed.value = Color.Blue }
            val middle = sampleAfter(210)
            val end = sampleAfter(600)
            assertEquals(expected, end)
            assertEquals(if (dark) Color.Blue.coverHighlight() else coverThemeColors(Color.Blue, false).accent, end.last())
            assertEquals(end.last().copy(alpha = if (dark) .22f else .16f).compositeOver(end.first()), end[1])
            for (i in middle.indices) {
                assertNotEquals(start[i], middle[i])
                assertNotEquals(end[i], middle[i])
            }
            // 尚未过渡到红色就换曲。新动画应由当前画面接续，不闪回起点或旧目标。
            runOnUiThread { seed.value = Color.Red }
            val interrupted = sampleAfter(220)
            runOnUiThread { seed.value = Color.Gray }
            val resumed = sampleAfter(16)
            assertEquals(interrupted.last().red, resumed.last().red, .04f)
            assertEquals(interrupted.last().blue, resumed.last().blue, .04f)
            val neutral = sampleAfter(650)
            assertEquals(expected, neutral)
            for (color in neutral) {
                assertEquals(color.red, color.blue, .01f)
                assertEquals(color.red, color.green, .01f)
            }
        }

    @OptIn(ExperimentalCoilApi::class)
    @Test fun singleCoverKeepsItsColorsAtLeftAndOnlyShadesTheCardElsewhere() =
        runDesktopComposeUiTest(width = 240, height = 72) {
            mainClock.autoAdvance = false
            val bitmap = ImageBitmap(240, 240)
            val canvas = Canvas(bitmap)
            listOf(Color.Red, Color.Blue, Color.Black, Color.White).forEachIndexed { i, color ->
                canvas.drawRect(Rect(i * 60f, 0f, (i + 1) * 60f, 240f), Paint().apply { this.color = color })
            }
            val image = bitmap.asSkiaBitmap().asImage()
            var requests = 0
            val handler = object : AsyncImagePreviewHandler {
                override suspend fun handle(imageLoader: ImageLoader, request: ImageRequest): AsyncImagePainter.State {
                    requests++
                    return AsyncImagePainter.State.Success(
                        image.asPainter(request.context), SuccessResult(image, request, DataSource.MEMORY),
                    )
                }
            }
            val dark = mutableStateOf(true)
            val song = LAudio(title = "Title", subtitle = "Artist")
            val feature = Color(0xFFFF8800)
            setContent {
                CompositionLocalProvider(LocalInspectionMode provides true, LocalAsyncImagePreviewHandler provides handler) {
                    LMusicTheme(isDarkTheme = dark.value) {
                        PlayingInfoCard(feature = feature, currentPlaying = { song })
                    }
                }
            }
            for (night in listOf(true, false)) {
                runOnUiThread { dark.value = night }
                mainClock.advanceTimeBy(1000)
                val pixels = onRoot().captureToImage().toPixelMap()
                val colors = coverThemeColors(feature, night)
                assertEquals(Color.Red, pixels[8, 6])
                assertEquals(pixels[71, 6], pixels[72, 6])
                val blue = pixels[100, 6]
                val shadow = pixels[140, 6]
                val highlight = pixels[210, 6]
                assertTrue(blue.red in shadow.red..highlight.red)
                assertTrue(highlight.red - shadow.red in 0.08f..0.18f)
                // 蓝色条纹也应保持暖色底的通道比例，不能给底色染蓝或盖上一层灰。
                for (sample in listOf(blue, shadow, highlight)) {
                    assertEquals(colors.paper.blue * sample.red, colors.paper.red * sample.blue, .006f)
                }
                val background = if (night) highlight else shadow
                val artist = colors.title.copy(alpha = .77f).compositeOver(background)
                val a = artist.luminance() + .05f
                val b = background.luminance() + .05f
                assertTrue(maxOf(a, b) / minOf(a, b) >= 4.5f)
            }
            assertEquals(1, requests)
        }

    @Test fun coverFadesSmoothlyIntoBothLightAndDarkCards() =
        runDesktopComposeUiTest(width = 72, height = 144) {
            setContent {
                Column {
                    Box(Modifier.size(72.dp).background(Color.Black).cardCoverFade().background(Color.White))
                    Box(Modifier.size(72.dp).background(Color.White).cardCoverFade().background(Color.Black))
                }
            }
            val pixels = onRoot().captureToImage().toPixelMap()
            for (y in listOf(36, 108)) {
                val fade = (0..71).map { x ->
                    val red = pixels[x, y].red
                    if (y == 36) 1f - red else red
                }
                assertTrue(fade.take(18).all { it < .01f })
                assertTrue(fade[28] in 0.08f..0.12f)
                assertTrue(fade[36] in 0.24f..0.29f)
                assertTrue(fade[60] > .87f && fade.last() > .99f)
                assertTrue(fade.zipWithNext().all { (a, b) -> b - a in -0.005f..0.035f })
            }
        }

    @Test fun marqueeFadesAtBothEdgesWithoutDimmingTheFirstLetter() =
        runDesktopComposeUiTest(width = 101, height = 60) {
            mainClock.autoAdvance = false
            setContent {
                Column(Modifier.fillMaxSize().background(Color.Black)) {
                    CardMarquee("█".repeat(24), Color.White, title = true)
                    CardMarquee("█".repeat(24), Color.White)
                    CardMarquee("Artist", Color.White)
                }
            }
            mainClock.advanceTimeBy(800)
            val still = onRoot().captureToImage().toPixelMap()
            mainClock.advanceTimeBy(1100)
            val moving = onRoot().captureToImage().toPixelMap()
            for (rows in listOf(0..19, 20..35)) {
                fun peak(x: IntRange) = x.maxOf { col -> rows.maxOf { moving[col, it].red } }
                assertTrue(rows.all { still[3, it].red < .05f })
                assertTrue(rows.any { still[11, it].red > .9f })
                assertTrue(peak(0..1) < .25f && peak(99..100) < .25f)
                assertTrue(peak(3..5) in 0.3f..0.75f && peak(95..97) in 0.3f..0.75f)
                assertTrue(peak(9..15) > .9f && peak(85..91) > .9f)
            }
            for (y in 38..51) for (x in 0..100) assertEquals(still[x, y], moving[x, y])
        }

    @Test fun seekDoesNotOpenPlayerAndVerticalDragsReachSheet() =
        runDesktopComposeUiTest(width = 240, height = 72) {
            var opened = 0
            var vertical = 0f
            val seeks = mutableListOf<Long>()
            setContent {
                Box(Modifier.draggable(rememberDraggableState { vertical += it }, Orientation.Vertical)) {
                    CardSeekArea("song", 100000L, { .25f }, Color.Red, Color.White,
                        onSeek = { seeks += it }, onClick = { opened++ }) {}
                }
            }
            val area = onRoot()
            area.performTouchInput { click(Offset(120f, 68f)) }
            area.performTouchInput { swipe(Offset(60f, 32f), Offset(180f, 32f)) }
            area.performTouchInput { swipe(Offset(60f, 50f), Offset(60f, 2f)) }
            waitForIdle()
            assertEquals(listOf(50000L, 75000L), seeks)
            assertTrue(vertical < 0f)
            vertical = 0f
            area.performTouchInput { swipe(Offset(60f, 68f), Offset(60f, 2f)) }
            waitForIdle()
            assertTrue(vertical < 0f)
            assertEquals(listOf(50000L, 75000L), seeks)
            assertEquals(0, opened)
            area.performTouchInput { click(center) }
            waitForIdle()
            assertEquals(1, opened)
        }

    @Test fun secondPointerAndCancellationAbandonSeek() =
        runDesktopComposeUiTest(width = 240, height = 72) {
            val seeks = mutableListOf<Long>()
            var opened = 0
            val song = mutableStateOf("song")
            var intercept = false
            setContent {
                Box(Modifier.pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (intercept) event.changes.forEach { it.consume() }
                        }
                    }
                }) {
                    CardSeekArea(song.value, 100000L, { .25f }, Color.Red, Color.White,
                        onSeek = { seeks += it }, onClick = { opened++ }) {}
                }
            }
            for (dragFirst in listOf(false, true)) {
                onRoot().performTouchInput {
                    down(0, Offset(60f, 68f))
                    if (dragFirst) moveTo(0, Offset(110f, 68f))
                    down(1, Offset(150f, 68f))
                    moveTo(0, Offset(200f, 68f))
                    up(0)
                    up(1)
                }
            }
            for (switchTrack in listOf(false, true)) {
                onRoot().performTouchInput {
                    down(Offset(60f, 68f))
                    moveTo(Offset(120f, 68f))
                }
                onNodeWithText("00:50", useUnmergedTree = true).assertExists()
                if (switchTrack) runOnIdle { song.value = "next" }
                else runOnIdle { intercept = true }
                onRoot().performTouchInput { up() }
                onNodeWithText("00:50", useUnmergedTree = true).assertDoesNotExist()
                runOnIdle { intercept = false }
            }
            waitForIdle()
            assertTrue(seeks.isEmpty(), seeks.toString())
            assertEquals(0, opened)
            onRoot().performTouchInput { click(Offset(60f, 68f)) }
            waitForIdle()
            assertEquals(listOf(25000L), seeks)
        }

    @Test fun longTimePreviewStaysInsideNarrowCard() =
        runDesktopComposeUiTest(width = 200, height = 72) {
            setContent {
                CardSeekArea("song", 7200000L, { .25f }, Color.Red, Color.White,
                    onSeek = {}, onClick = {}) {}
            }
            onRoot().performTouchInput { down(Offset(199f, 68f)) }
            val right = onNodeWithText("01:59:24", useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue(right.right <= 200.dp && right.left > 100.dp, right.toString())
            onRoot().performTouchInput { moveTo(Offset(1f, 68f)) }
            val left = onNodeWithText("00:36", useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue(left.left >= 0.dp && left.right < 100.dp, left.toString())
            onRoot().performTouchInput { up() }
            onNodeWithText("00:36", useUnmergedTree = true).assertDoesNotExist()
        }

    @Test fun transportControlsAreClickableWithoutHover() =
        runDesktopComposeUiTest(width = 240, height = 72) {
            val song = LAudio(title = "Title", subtitle = "Artist")
            val actions = mutableListOf<String>()
            setContent {
                PlayingInfoCard(
                    touch = true,
                    currentPlaying = { song },
                    hasNext = { true },
                    onClickPlayPause = { actions += "play" },
                    onClickNext = { actions += "next" },
                    onClick = { actions += "open" },
                )
            }
            for (label in listOf("Title", "Artist")) {
                val node = onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
                assertEquals(240 - 51 - 2 * 48, node.layoutInfo.width)
            }
            for (button in listOf("播放", "下一首")) {
                onNodeWithContentDescription(button).assertIsDisplayed().assertWidthIsEqualTo(48.dp)
                    .assertHeightIsEqualTo(48.dp).performTouchInput { click(center) }
            }
            onRoot().performTouchInput { click(Offset(65f, 30f)) }
            waitForIdle()
            assertEquals(listOf("play", "next", "open"), actions)
        }

    @Test fun accentHasContrastAgainstBothSurfaces() {
        for (color in listOf(Color.White, Color.Black, Color.Red, Color.Cyan, Color.Yellow, Color.Blue)) {
            for (dark in listOf(false, true)) {
                val colors = coverThemeColors(color, dark)
                val paper = colors.paper.luminance() + .05f
                val accent = colors.accent.luminance() + .05f
                assertTrue((if (dark) accent / paper else paper / accent) > 4.5f)
            }
        }
    }
}
