package com.lalilu.lplayer.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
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
import com.lalilu.LocalFontFamily
import com.lalilu.LocalSeedColor
import com.lalilu.common.kv.KVContext
import com.lalilu.common.kv.KVItem
import com.lalilu.common.kv.testing.InMemoryKVSaver
import com.lalilu.component.BottomSheetScaffold
import com.lalilu.component.BottomSheetState
import com.lalilu.component.BottomSheetValue
import com.lalilu.component.LocalWindowActive
import com.lalilu.component.rememberBottomSheetScaffoldState
import com.lalilu.component.rememberBottomSheetState
import com.lalilu.extensions.fadeEdge
import com.lalilu.llyric.LyricItem
import com.lalilu.llyricview.LyricContent
import com.lalilu.llyricview.LyricSettings
import com.lalilu.llyricview.fadeBehindButton
import com.lalilu.lmedia.LocalMediaSourceStatuses
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmedia.domain.repository.SourceStatus
import com.lalilu.lmedia.domain.source.MediaContentAvailability
import com.lalilu.lplayer.components.CoverPalette
import com.lalilu.lplayer.components.PlaylistItems
import com.lalilu.lplayer.components.coverPalette
import com.lalilu.lplayer.playback.PlaybackMode
import java.io.File
import kotlin.test.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import org.jetbrains.skia.Image
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.qualifier.named
import org.koin.dsl.module

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class PadPlayerUiTest {
    private val timeline = PlaybackTimelineState(20_000L, "sample").apply {
        accept(20_000L, 100_000L, 0L, false, 16)
    }

    private fun cover(width: Int = 320, markScale: Boolean = false): ImageBitmap {
        val bitmap = ImageBitmap(width, 320)
        val canvas = Canvas(bitmap)
        canvas.scale(width / 320f, 1f)
        val paint = Paint()
        paint.color = Color(0xFF258396)
        canvas.drawRect(0f, 0f, 320f, 320f, paint)
        paint.color = Color(0xFFEF9A65)
        canvas.drawCircle(Offset(160f, 160f), 98f, paint)
        paint.color = Color(0xFF142939)
        canvas.drawRect(0f, 256f, 320f, 320f, paint)
        if (markScale) {
            paint.color = Color.Magenta
            canvas.drawRect(144f, 0f, 176f, 8f, paint)
            paint.color = Color.Green
            canvas.drawRect(144f, 80f, 176f, 88f, paint)
            canvas.drawRect(0f, 312f, 320f, 320f, paint)
        }
        return bitmap
    }

    @Test
    fun compactCoverReachesBelowArtist() {
        val layout = PadPlayerLayout(1344.dp, 934.dp, topInset = 36.dp)
        assertEquals(693f, layout.compactCoverHeight.value, 2f)
    }

    private fun quarterMarkerTop(pixels: PixelMap, x: Int): Int =
        (0 until pixels.height / 3).first { y ->
            val color = pixels[x, y]
            color.green > .8f && color.red < .2f && color.blue < .2f
        }

    private fun assertCoverFraming(pixels: PixelMap, center: Float, artHeight: Int) {
        // 用原图的上缘、1/4 高处和下缘区分等比缩放与单纯改变渐隐范围。
        val marker = (0 until pixels.width / 2).filter { x ->
            val color = pixels[x, 1]
            color.red > .8f && color.blue > .8f && color.green < .2f
        }
        assertTrue(marker.isNotEmpty(), "页顶缺少封面上缘")
        val x = marker[marker.size / 2]
        assertEquals(center, x.toFloat(), 2f, "沉浸封面应与播放按钮居中对齐")
        val quarter = pixels[x, artHeight * 84 / 320]
        assertTrue(quarter.green > .8f && quarter.red < .2f && quarter.blue < .2f, "封面应等比缩放至 $artHeight，实测 $quarter")
        val bottom = pixels[x, pixels.height - 2]
        val green = bottom.green - maxOf(bottom.red, bottom.blue)
        if (artHeight == pixels.height) {
            assertTrue(green > .25f, "完全沉浸时应能看到封面下缘 $bottom")
        } else {
            assertTrue(green < .2f, "控件可见时页底不应残留封面下缘 $bottom")
        }
    }

    private fun ImageBitmap.png() = Image.makeFromBitmap(asSkiaBitmap()).use { image ->
        checkNotNull(image.encodeToData()).use { it.bytes }
    }

    private fun ComposeUiTest.save(name: String) {
        val directory = System.getenv("LMUSIC_UI_SCREENSHOT_DIR") ?: return
        File(File(directory).apply { mkdirs() }, "$name.png").writeBytes(onNodeWithTag("player").captureToImage().png())
    }

    @Test
    fun immersiveCoverFadesWithinItsEdgeAndMovesWithoutAnExtraClip() {
        val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            runDesktopComposeUiTest(width = 912, height = 540) {
                val bitmap = ImageBitmap(320, 320)
                val canvas = Canvas(bitmap)
                canvas.drawRect(0f, 0f, 320f, 320f, Paint().apply { color = Color.White })
                canvas.drawRect(312f, 50f, 320f, 70f, Paint().apply { color = Color.Magenta })
                val data = bitmap.png()
                var page by mutableStateOf(IntSize(912, 320))
                val mix = mutableFloatStateOf(1f)
                var loaded = false
                setContent {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                        Box(Modifier.fillMaxSize()) {
                            Box(Modifier.size(page.width.dp, page.height.dp).background(Color.Black).testTag("player")) {
                                PadCover(
                                    layout = PadPlayerLayout(page.width.dp, page.height.dp),
                                    mix = mix, sink = remember { mutableFloatStateOf(0f) },
                                    coverData = { data }, onPalette = { loaded = true },
                                )
                            }
                        }
                    }
                }
                waitUntil(timeoutMillis = 5_000) { loaded }
                waitForIdle()
                val wide = onNodeWithTag("player").captureToImage().toPixelMap()
                save("pad-ultrawide-edge")
                val center = PadPlayerLayout(912.dp, 320.dp).wideCenter.value.toInt()
                assertTrue(wide[center, 40].red > .97f)
                // 画面两侧应有来自封面的柔光，图外不应有由最后一列像素拉出的紫色条纹。
                assertTrue(wide[40, 40].red in .1f.. .85f)
                assertTrue(wide[420, 40].red in .1f.. .85f)
                for (x in 1..575) {
                    assertTrue(kotlin.math.abs(wide[x, 40].red - wide[x - 1, 40].red) < .035f, "渐隐断层 x=$x")
                    if (x >= center + 160) {
                        assertEquals(wide[x, 60].red, wide[x, 60].green, .05f, "封面右缘被横向拉长 x=$x")
                    }
                }

                runOnIdle { page = IntSize(720, 540) }
                val layout = PadPlayerLayout(720.dp, 540.dp)
                // 往返经过同一进度时都应保留主体，运动中的上缘与两侧逐渐融入背景。
                for (progress in listOf(.6f, .4f, 0f, .4f, .6f)) {
                    runOnIdle { mix.floatValue = progress }
                    val frame = onNodeWithTag("player").captureToImage().toPixelMap()
                    if (progress == 0f) {
                        assertEquals(Color.Black, frame[15, 150])
                        assertEquals(Color.White, frame[layout.center.value.toInt(), 150])
                    } else {
                        val axis = layout.center.value * (1f - progress) + layout.wideCenter.value * progress
                        val side = layout.side.value * (1f - progress) + layout.compactCoverHeight.value * progress
                        val top = (layout.artTop.value * (1f - progress)).toInt()
                        val y = top + (side * .25f).toInt()
                        val x = axis.toInt()
                        assertTrue(frame[x, y].red > .97f, "切换中封面主体变淡 progress=$progress")
                        assertTrue(frame[x, top + 1].red < .8f, "切换中封面上缘过硬 progress=$progress")
                        val right = (axis + side / 2).toInt()
                        val bottom = (top + side).toInt()
                        for (i in -3..3) {
                            assertTrue(kotlin.math.abs(frame[right + i, y].red - frame[right + i - 1, y].red) < .04f,
                                "切换中封面右缘断层 progress=$progress")
                            assertTrue(kotlin.math.abs(frame[x, bottom + i].red - frame[x, bottom + i - 1].red) < .04f,
                                "切换中封面底部断层 progress=$progress")
                        }
                        for (offset in listOf(-.3f, .3f)) {
                            val sample = (axis + side * offset).toInt()
                            assertTrue(frame[sample, y].red > .45f, "封面被提前裁切 x=$sample progress=$progress")
                        }
                    }
                }
                save("pad-transition-frame")
            }
        } finally {
            owner.viewModelStore.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun brightAccentUsesTheColorfulRegionEvenWhenItIsSmaller() = runDesktopComposeUiTest(64, 64) {
        val tile = ImageBitmap(64, 64)
        val canvas = Canvas(tile)
        val paint = Paint()
        paint.color = Color(0xFFAE8196)
        canvas.drawRect(0f, 0f, 64f, 64f, paint)
        paint.color = Color(0xFFE8BD9F)
        canvas.drawRect(0f, 0f, 25f, 64f, paint)
        val warm = tile.coverPalette()
        assertTrue(warm.base.blue > warm.base.green)
        assertTrue(warm.feature.green > warm.feature.blue)
        assertTrue(warm.accent.red > .97f && warm.accent.green in .78f.. .88f && warm.accent.blue in .68f.. .77f)
        val cool = cover().coverPalette().accent
        assertTrue(cool.blue - cool.red > .2f)
        paint.color = Color.Gray
        canvas.drawRect(0f, 0f, 64f, 64f, paint)
        val gray = tile.coverPalette()
        assertEquals(Color.Gray, gray.feature)
        val neutral = gray.accent
        assertEquals(neutral.red, neutral.blue)
        assertEquals(neutral.green, neutral.blue)
    }

    @Test
    fun flowingColorsStayBroadAndVaryVerticallyAfterThirtyTwoSeconds() = runDesktopComposeUiTest(480, 240) {
        mainClock.autoAdvance = false
        val palette = cover().coverPalette()
        setContent { PadAmbientBackground(palette, true) }
        // 旧的镜像渐变在这个时点缩成短轴，形成重复的明暗条纹。
        mainClock.advanceTimeBy(32_000)
        val image = onRoot().captureToImage().toPixelMap()
        val samples = (16 until image.width step 16).map { x -> image[x, 120].red }
        val change = samples.zipWithNext { a, b -> kotlin.math.abs(a - b) }.sumOf { it.toDouble() }
        assertTrue(change < 1.7, "水平亮暗变化过密 $change")
        val variation = (16 until image.width step 16).maxOf { x ->
            kotlin.math.abs(image[x, 24].red - image[x, 216].red)
        }
        assertTrue(variation > .12f, "缺少纵向色块 $variation")
    }

    @Test
    fun ambientLightOnlyMovesWhileWindowIsActiveAndMotionEnabled() = runDesktopComposeUiTest(240, 160) {
        val active = mutableStateOf(true)
        val moving = mutableStateOf(true)
        val palette = CoverPalette(Color.Blue, Color.Red, Color.Black)
        mainClock.autoAdvance = false
        setContent {
            CompositionLocalProvider(LocalWindowActive provides active.value) {
                PadAmbientBackground(palette, moving = moving.value)
            }
        }
        fun frame(afterMillis: Long): IntArray {
            mainClock.advanceTimeBy(afterMillis)
            val image = onRoot().captureToImage()
            return IntArray(image.width * image.height).also { image.readPixels(it) }
        }

        val initial = frame(100)
        val playing = frame(800)
        assertFalse(initial.contentEquals(playing))
        active.value = false
        val paused = frame(80)
        assertContentEquals(paused, frame(800))
        moving.value = false
        active.value = true
        assertContentEquals(paused, frame(800))
        moving.value = true
        assertContentEquals(paused, frame(16))
        assertFalse(paused.contentEquals(frame(800)))
    }

    @Test
    fun maskSoftensOnlyTheLyricsUnderTheMovingButton() = runDesktopComposeUiTest(320, 240) {
        val progress = mutableStateOf(1f)
        val buttonSize = mutableStateOf(IntSize(140, 48))
        setContent {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                Box(Modifier.fillMaxSize().fadeEdge(top = 10.dp)
                    .fadeBehindButton(40.dp, 105.dp, buttonSize, progress)
                    .background(Color.White))
            }
        }
        val image = onRoot().captureToImage().toPixelMap()
        assertTrue(image[100, 110].red in .09f.. .15f)
        assertTrue(image[185, 110].red in .16f.. .98f)
        assertEquals(Color.White, image[201, 110])
        runOnIdle { progress.value = .5f }
        val sliding = onRoot().captureToImage().toPixelMap()
        assertTrue(sliding[100, 160].red in .52f.. .60f)
        assertEquals(Color.White, sliding[100, 110])
        runOnIdle { progress.value = 0f }
        assertEquals(Color.White, onRoot().captureToImage().toPixelMap()[100, 210])
    }

    @Test
    fun palettePreservesAreaSecondaryColorAndShadows() = runDesktopComposeUiTest(64, 64) {
        val palette = cover().coverPalette()
        assertTrue(palette.base.green > palette.base.red)
        assertTrue(palette.side.red > palette.side.green)
        assertTrue(palette.shadow.blue < palette.base.blue)
    }

    @Test
    fun mouseCancelDismissesPreviewWithoutAnotherMove() = runDesktopComposeUiTest(460, 320) {
        val seeks = mutableListOf<Long>()
        val accent = mutableStateOf(Color.White)
        setContent {
            Box(Modifier.padding(top = 125.dp)) {
                PadSeekBar(Modifier.size(400.dp, 48.dp).testTag("seek"), 17.dp, timeline, accent) { seeks += it }
            }
        }
        val seek = onNodeWithTag("seek")
        seek.performMouseInput { moveTo(Offset(300f, centerY)) }
        onNodeWithText("01:15").assertIsDisplayed()
        seek.performMouseInput { press(); moveTo(Offset(300f, centerY - 80f)) }
        onNodeWithText("松手取消进度调节").assertIsDisplayed()
        seek.performMouseInput { release() }
        onNodeWithText("松手取消进度调节").assertDoesNotExist()
        onNodeWithText("01:15").assertDoesNotExist()
        assertTrue(seeks.isEmpty())
        runOnIdle { repeat(90) { timeline.accept(20_000L, 100_000L, 0L, false, 16) } }
        assertEquals(20_000L, timeline.positionMs)
        seek.performMouseInput { moveTo(Offset(100f, centerY)) }
        onNodeWithText("00:25").assertIsDisplayed()
    }

    @Test
    fun cancellingFollowsActualTimeAndTrackChangesNeverSeek() = runDesktopComposeUiTest(460, 320) {
        val seeks = mutableListOf<Long>()
        val accent = mutableStateOf(Color.White)
        setContent {
            Box(Modifier.padding(top = 125.dp)) {
                PadSeekBar(Modifier.size(400.dp, 48.dp).testTag("seek"), 17.dp, timeline, accent) { seeks += it }
            }
        }
        val seek = onNodeWithTag("seek")
        seek.performMouseInput { moveTo(Offset(300f, centerY)) }
        onNodeWithText("01:15").assertIsDisplayed()
        seek.performTouchInput { down(center); moveTo(Offset(300f, centerY)) }
        onNodeWithText("上滑取消").assertIsDisplayed()
        assertEquals(75_000L, timeline.positionMs)
        seek.performTouchInput { moveTo(Offset(300f, centerY - 75f)) }
        onNodeWithText("松手取消进度调节").assertIsDisplayed()
        runOnIdle { repeat(90) { timeline.accept(24_000L, 100_000L, 0L, false, 16) } }
        assertEquals(24_000L, timeline.positionMs)
        seek.performTouchInput { up() }
        waitForIdle()
        assertTrue(seeks.isEmpty())
        seek.performTouchInput { down(center); moveTo(Offset(50f, -75f)); moveTo(Offset(100f, centerY)); up() }
        waitForIdle()
        assertEquals(listOf(25_000L), seeks)
        seek.performTouchInput { down(center) }
        runOnIdle { timeline.onPlaybackKeyChanged("another") }
        seek.performTouchInput { up() }
        waitForIdle()
        assertEquals(listOf(25_000L), seeks)
    }

    @Test
    fun narrowAndShallowPanelsKeepEveryControlInBounds() {
        for ((width, height) in listOf(600 to 960, 620 to 350, 960 to 480, 1280 to 720, 1811 to 946)) {
            val layout = PadPlayerLayout(width.dp, height.dp)
            assertTrue(layout.normal >= 160.dp + layout.unit * 4)
            assertTrue(layout.controlsTop + layout.controlsHeight <= height.dp)
            assertTrue(layout.center + layout.normal / 2 <= width.dp / 2)
            assertTrue(layout.wideCenter + layout.wide / 2 <= width.dp / 2)
        }
    }

    @Test
    fun wideScreenCoverLyricsAndDrawer() = exercisePlayer(1811, 946)

    @Test
    fun wideScreenIdleAndWake() = exercisePlayer(1811, 946, idleOnly = true, wakeWithMouse = true)

    @Test
    fun mouseHoverDoesNotDelayImmersionAndFirstClickOnlyWakes() = runDesktopComposeUiTest(240, 160) {
        val rest = PadImmersion()
        var clicks = 0
        setContent {
            rest.Timer(enabled = true)
            Box(rest.observeInput(Modifier.fillMaxSize())) {
                Box(Modifier.fillMaxSize().testTag("target").clickable { clicks++ })
            }
        }
        mainClock.autoAdvance = false
        val target = onNodeWithTag("target")
        target.performMouseInput { moveTo(center) }
        mainClock.advanceTimeBy(9500)
        assertFalse(rest.quiet)
        target.performMouseInput { moveTo(topLeft) }
        mainClock.advanceTimeBy(600)
        assertTrue(rest.quiet, "鼠标移动不应延后自动沉浸")
        target.performMouseInput { moveTo(center); click() }
        mainClock.advanceTimeBy(100)
        assertFalse(rest.quiet)
        assertEquals(0, clicks, "唤醒点击不能穿透到下层")
        target.performMouseInput { click() }
        mainClock.advanceTimeBy(100)
        assertEquals(1, clicks)
    }

    @Test
    fun portraitTablet() = exercisePlayer(600, 960)

    @Test
    fun portraitTabletWithLandscapeCover() = exercisePlayer(600, 960, idleOnly = true, coverWidth = 480)

    @Test
    fun shortDesktopWindow() = exercisePlayer(960, 420, coverWidth = 240)

    @Test
    fun landscapeCutoutOnlyInsetsControlsAndSquareCover() =
        exercisePlayer(1280, 589, leftInset = 70, bottomInset = 24)

    @Test
    fun scaledDesktopMetadataRemainsVisible() = exercisePlayer(
        1080, 735, idleOnly = true, fontScale = 1.25f, coverWidth = 480,
        firstTrack = LAudio("0", "Angles", "Ave Mujica", "local"),
    )

    private fun ComposeUiTest.exerciseDrawer() {
        val open = onNodeWithContentDescription("收起队列")
        val closed = onNodeWithContentDescription("打开队列")
        val start = open.fetchSemanticsNode().boundsInRoot.left
        open.performMouseInput { exit() }
        fun buttonLight(label: String): Float {
            val pixels = onNodeWithContentDescription(label).captureToImage().toPixelMap()
            return pixels[pixels.width / 2, pixels.height / 8].green
        }
        mainClock.autoAdvance = false
        val selected = buttonLight("收起队列，返回歌词")
        onNodeWithContentDescription("收起队列，返回歌词").performClick()
        mainClock.advanceTimeBy(80)
        val midLight = buttonLight("展开播放队列")
        mainClock.advanceTimeBy(360)
        val unselected = buttonLight("展开播放队列")
        assertTrue(unselected < midLight && midLight < selected, "取消选中颜色过渡 $selected $midLight $unselected")
        onNodeWithContentDescription("展开播放队列").performClick()
        mainClock.advanceTimeBy(80)
        val selecting = buttonLight("收起队列，返回歌词")
        assertTrue(unselected < selecting && selecting < selected, "选中颜色过渡 $unselected $selecting $selected")
        mainClock.autoAdvance = true
        open.assertIsDisplayed()
        open.performTouchInput {
            down(center)
            moveBy(Offset(26f, 0f), 30L)
            advanceEventTime(100)
            up()
        }
        // 释放前停顿超过 90ms，不保留刚开始的速度。
        open.assertIsDisplayed()
        open.performTouchInput { down(center); moveBy(Offset(24f, 0f), 30L); up() }
        closed.assertIsDisplayed()
        onNodeWithText("播放队列").assertDoesNotExist()
        closed.performTouchInput { down(center); moveBy(Offset(-24f, 0f), 30L); up() }
        open.assertIsDisplayed()
        // 快速反向释放优先于跨过中点的总距离。
        open.performTouchInput {
            down(center)
            moveBy(Offset(600f, 0f), 240L)
            moveBy(Offset(-30f, 0f), 20L)
            up()
        }
        open.assertIsDisplayed()

        mainClock.autoAdvance = false
        open.performTouchInput { down(center); moveBy(Offset(20f, 0f), 80L) }
        mainClock.advanceTimeBy(260)
        val active = closed.captureToImage().toPixelMap()
        assertTrue(active[22, 52].blue - active[22, 52].red > .2f, "拖动中把手应显示主题色")
        save("pad-handle-drag")
        closed.performTouchInput { up() }
        mainClock.advanceTimeBy(100)
        val mid = closed.fetchSemanticsNode().boundsInRoot.left
        assertTrue(mid > start && mid < start + 20f, "回吸中间帧 $start $mid")
        mainClock.autoAdvance = true
        open.assertIsDisplayed()
        open.performMouseInput { moveTo(center) }
        val hover = open.captureToImage().toPixelMap()
        assertEquals(active[22, 52], hover[22, 52])
        open.performMouseInput { exit() }
    }

    private fun ComposeUiTest.checkMetadataFits(track: LAudio) {
        for (label in listOf(track.title, track.subtitle)) {
            val node = onNodeWithText(label).assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val bottom = layouts.single().getLineBottom(0)
            val height = node.fetchSemanticsNode().boundsInRoot.height
            assertTrue(bottom <= height + 1f, "$label 行底部 $bottom，实际高度 $height")
        }
    }

    private fun ComposeUiTest.checkQueueHover() {
        val first = onNodeWithText("测试曲目 1", useUnmergedTree = true)
        val second = onNodeWithText("测试曲目 2", useUnmergedTree = true)
        // 在封面与标题之间取样，避开文字和右侧操作按钮。
        val title = first.fetchSemanticsNode().boundsInRoot
        fun sample() = onNodeWithTag("player").captureToImage().toPixelMap()[title.left.toInt() - 6, title.center.y.toInt()]
        val base = sample()
        mainClock.autoAdvance = false
        fun checkFrames(count: Int) {
            repeat(count) {
                mainClock.advanceTimeByFrame()
                val color = sample()
                assertTrue(color.red >= base.red && color.green >= base.green && color.blue >= base.blue,
                    "队列悬停背景不应压暗底色 $base -> $color")
            }
        }
        first.performMouseInput { moveTo(center) }
        checkFrames(4)
        second.performMouseInput { moveTo(center) }
        checkFrames(3)
        first.performMouseInput { moveTo(center) }
        checkFrames(6)
        mainClock.advanceTimeBy(500)
        assertTrue(sample().red > base.red)
        second.performMouseInput { moveTo(center) }
        checkFrames(6)
        mainClock.advanceTimeBy(500)
        assertEquals(base, sample())
        mainClock.autoAdvance = true
    }

    private fun ComposeUiTest.exerciseReturnToTop() {
        val list = onNode(hasScrollAction())
        val top = onNodeWithText("回到顶部")
        val original = list.fetchSemanticsNode().boundsInRoot
        top.assertDoesNotExist()
        list.performTouchInput {
            down(center)
            moveBy(Offset(0f, -48f), 150L)
            advanceEventTime(140)
            up()
        }
        top.assertDoesNotExist()
        list.performScrollToIndex(8)
        val button = top.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val scrolled = list.fetchSemanticsNode().boundsInRoot
        assertEquals(original, scrolled)
        assertTrue(kotlin.math.abs(button.center.x - scrolled.center.x) <= 2f, "$button $scrolled")
        assertTrue(scrolled.bottom - button.bottom in 70f..82f, "$button $scrolled")
        save("pad-return-top")
        list.performScrollToIndex(39)
        val last = onNodeWithText("演唱者 39", useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(last.bottom <= button.top - 16f, "队尾不能落入按钮的渐隐范围 $last $button")
        save("pad-queue-end")
        top.performTouchInput { click() }
        top.assertDoesNotExist()
        onNodeWithContentDescription("当前播放").assertIsDisplayed()
    }

    @OptIn(InternalComposeUiApi::class, ExperimentalCoilApi::class)
    private fun exercisePlayer(
        width: Int,
        height: Int,
        idleOnly: Boolean = false,
        wakeWithMouse: Boolean = false,
        fontScale: Float = 1f,
        leftInset: Int = 0,
        bottomInset: Int = 0,
        coverWidth: Int = 320,
        firstTrack: LAudio = LAudio("0", "测试曲目 0", "演唱者 0", "local"),
    ) {
        val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        Dispatchers.setMain(UnconfinedTestDispatcher())
        startKoin {
            modules(module {
                single { Json { ignoreUnknownKeys = true } }
                single<KVItem<LyricSettings>>(named("LyricSettings")) {
                    KVContext.obtainStatic("PadPlayerUiTest", LyricSettings(), saver = InMemoryKVSaver(mutableMapOf()))
                }
            })
        }
        try {
            runDesktopComposeUiTest(width = width, height = height) {
                val songs = List(40) { if (it == 0) firstTrack else LAudio("$it", "测试曲目 $it", "演唱者 $it", "local") }
                val queue = MutableStateFlow(PlaylistItems(songs))
                val lines = List(90) { LyricItem.NormalLyric(content = "第 $it 行歌词", time = it * 1000L, key = "line-$it") }
                val content = mutableStateOf<LyricContent>(LyricContent.Ready("sample", items = lines))
                val seed = mutableStateOf(Color.DarkGray)
                val palette = mutableStateOf(CoverPalette(seed.value))
                val immersive = mutableStateOf(false)
                val playing = mutableStateOf(false)
                val windowActive = mutableStateOf(true)
                val cover = cover(coverWidth, markScale = true)
                val data = cover.png()
                val thumb = cover.asSkiaBitmap().asImage()
                val requests = mutableListOf<Any>()
                val thumbnails = object : AsyncImagePreviewHandler {
                    override suspend fun handle(imageLoader: ImageLoader, request: ImageRequest): AsyncImagePainter.State {
                        requests += request.data
                        return AsyncImagePainter.State.Success(
                            thumb.asPainter(request.context), SuccessResult(thumb, request, DataSource.MEMORY),
                        )
                    }
                }
                val status = mapOf("local" to SourceStatus(contentAvailability = MediaContentAvailability.Ready))
                lateinit var sheet: BottomSheetState
                setContent {
                    sheet = rememberBottomSheetState(BottomSheetValue.Expanded)
                    val systemBars = object : PlatformWindowInsets by LocalPlatformWindowInsets.current {
                        override val statusBars = PlatformInsets(leftInset, if (width == 960 || width == 1080) 36 else 0, 0, 0)
                        override val navigationBars = PlatformInsets(0, 0, 0, bottomInset)
                        // Skiko 的 safeDrawing 直接读取 systemBars，测试替身需显式合并两个系统栏。
                        override val systemBars = PlatformInsets(statusBars.left, statusBars.top, 0, navigationBars.bottom)
                    }
                    CompositionLocalProvider(
                        LocalDensity provides Density(LocalDensity.current.density, fontScale),
                        LocalWindowActive provides windowActive.value,
                        LocalPlatformWindowInsets provides systemBars,
                        LocalAsyncImagePreviewHandler provides thumbnails,
                        LocalPadPlayerSheet provides sheet,
                        LocalViewModelStoreOwner provides owner,
                        LocalInspectionMode provides true,
                        LocalFontFamily provides FontFamily.Default,
                        LocalSeedColor provides seed,
                        LocalPadCoverPalette provides palette,
                        LocalMediaSourceStatuses provides status,
                    ) {
                        BottomSheetScaffold(
                            scaffoldState = rememberBottomSheetScaffoldState(sheet),
                            sheetPeekHeight = 0.dp,
                            sheetShape = RectangleShape,
                            sheetContent = {
                                PlayerScreenForPadContent(
                                    modifier = Modifier.testTag("player"),
                                    currentItem = remember { mutableStateOf(songs.first()) },
                                    coverData = { data },
                                    timeline = timeline,
                                    sampledPlaybackKey = { timeline.playbackKey },
                                    isPlaying = playing,
                                    lyricContent = content,
                                    queue = queue,
                                    pending = remember { mutableStateOf(null) },
                                    immersive = immersive,
                                    mode = remember { mutableStateOf(PlaybackMode.LOOP) },
                                )
                            },
                        ) {}
                    }
                }
                waitUntil(timeoutMillis = 5_000) { seed.value != Color.DarkGray }
                waitForIdle()
                assertEquals(palette.value.feature, seed.value)
                save("pad-square-$width")
                checkMetadataFits(firstTrack)
                val topInset = if (width == 960 || width == 1080) 36.dp else 0.dp
                val safe = PadPlayerLayout((width - leftInset).dp, (height - bottomInset).dp, topInset)
                val axis = leftInset + safe.wideCenter.value
                if (leftInset > 0) {
                    val square = onNodeWithTag("player").captureToImage().toPixelMap()
                    val x = (leftInset + safe.center.value - safe.side.value / 2).toInt()
                    val y = (safe.artTop.value + safe.side.value / 2).toInt()
                    assertEquals(Color(0xFF258396), square[x + 4, y])
                    assertNotEquals(Color(0xFF258396), square[x - 4, y])
                }
                if (width == 960) {
                    val down = onNodeWithContentDescription("收起播放页").fetchSemanticsNode().boundsInRoot
                    assertTrue(down.top in 44f..52f, "应避开 36dp 标题栏并留间距，实测 $down")
                }
                onNodeWithContentDescription("我喜欢").assertIsDisplayed()
                mainClock.autoAdvance = false
                onNodeWithContentDescription("切换至沉浸封面").performTouchInput { click() }
                if (wakeWithMouse) onNodeWithTag("player").performMouseInput { moveTo(center) }
                mainClock.advanceTimeBy(720)
                onNodeWithContentDescription("切换至方形封面").assertIsDisplayed()
                save("pad-immersive-$width")
                checkMetadataFits(firstTrack)
                val pixels = onNodeWithTag("player").captureToImage().toPixelMap()
                val compactHeight = safe.compactCoverHeight.value.toInt()
                assertCoverFraming(pixels, axis, compactHeight)
                if (leftInset > 0) {
                    // 柔光也必须覆盖挖孔区，不能从安全区起点突然开始绘图。
                    for (x in 1..(leftInset + 1)) {
                        val color = pixels[x, 12]
                        val previous = pixels[x - 1, 12]
                        assertEquals(previous.green, color.green, .025f, "安全区边缘有断层 x=$x")
                        assertEquals(previous.blue, color.blue, .025f, "安全区边缘有断层 x=$x")
                    }
                    val down = onNodeWithContentDescription("收起播放页").fetchSemanticsNode().boundsInRoot
                    assertTrue(down.left >= leftInset, "收起按钮应避开挖孔 $down")
                    // 横穿封面橙色圆的边缘，右上角则只采样背景，避开歌词和按钮。
                    val core = (axis - compactHeight * .15f).toInt()..axis.toInt()
                    val coverLine = core.map { pixels[it, compactHeight * 3 / 10] }
                    assertTrue(coverLine.any { it.red > .7f })
                    val background = 900..1200 step 20
                    var previous = pixels
                    for (play in listOf(false, true, false)) {
                        playing.value = play
                        mainClock.advanceTimeBy(800)
                        val frame = onNodeWithTag("player").captureToImage().toPixelMap()
                        assertEquals(coverLine, core.map { frame[it, compactHeight * 3 / 10] }, "playing=$play，封面应固定")
                        assertTrue(background.any { previous[it, 12] != frame[it, 12] }, "playing=$play，背景应继续流动")
                        previous = frame
                    }
                    return@runDesktopComposeUiTest
                }
                // 大窗口下把十秒静置和整套抽屉手势分开渲染，避免软件绘制占满单次测试时限。
                if (idleOnly || width != 1811) {
                    val artist = onNodeWithText(firstTrack.subtitle)
                    val initialArtist = artist.fetchSemanticsNode().boundsInRoot
                    mainClock.advanceTimeBy(8800)
                    onNodeWithContentDescription("我喜欢").assertIsDisplayed()
                    if (width == 960) {
                        // 放大尚未结束就唤醒。跟踪原图 1/4 处的绿色标记，不能跳到任一端点。
                        fun markerY() = quarterMarkerTop(onNodeWithTag("player").captureToImage().toPixelMap(), axis.toInt())
                        val start = quarterMarkerTop(pixels, axis.toInt())
                        assertEquals(start, markerY(), "控件显示时封面不应漂移")
                        mainClock.advanceTimeBy(720)
                        val expanding = markerY()
                        assertTrue(expanding in (start + 1) until height / 4, "放大中 $start -> $expanding")
                        onNodeWithTag("player").performTouchInput { click(center) }
                        mainClock.advanceTimeBy(96)
                        val returning = markerY()
                        assertTrue(returning in (start + 1) until expanding, "收回中 $expanding -> $returning")
                        mainClock.advanceTimeBy(480)
                        assertEquals(start, markerY())
                        mainClock.advanceTimeBy(9000)
                    }
                    mainClock.advanceTimeBy(1700)
                    onNodeWithContentDescription("我喜欢").assertDoesNotExist()
                    onNodeWithContentDescription("打开队列").assertDoesNotExist()
                    onNodeWithContentDescription("收起播放页").assertDoesNotExist()
                    val restingArtist = artist.fetchSemanticsNode().boundsInRoot
                    assertTrue(restingArtist.top > initialArtist.top + 90f && restingArtist.bottom < height,
                        "$initialArtist -> $restingArtist")
                    save("pad-idle-$width")
                    val fullCover = onNodeWithTag("player").captureToImage().toPixelMap()
                    assertCoverFraming(fullCover, axis, height)
                    if (width == 960) {
                        mainClock.advanceTimeBy(2000)
                        val settled = onNodeWithTag("player").captureToImage().toPixelMap()
                        assertCoverFraming(settled, axis, height)
                        assertEquals(quarterMarkerTop(fullCover, axis.toInt()), quarterMarkerTop(settled, axis.toInt()),
                            "完全沉浸后封面不应漂移")
                    }
                    checkMetadataFits(firstTrack)
                    if (wakeWithMouse) {
                        onNodeWithTag("player").performMouseInput { moveTo(center + Offset(4f, 2f)) }
                        val lyrics = onNode(hasScrollAction())
                        lyrics.performMouseInput { moveTo(center); scroll(2f) }
                        mainClock.advanceTimeBy(600)
                        onNodeWithContentDescription("我喜欢").assertDoesNotExist()
                        onNodeWithText("退出歌词滚动模式").assertDoesNotExist()
                        assertCoverFraming(onNodeWithTag("player").captureToImage().toPixelMap(), axis, height)
                        lyrics.performMouseInput { click(center) }
                    } else {
                        onNodeWithTag("player").performTouchInput { click(center) }
                    }
                    mainClock.advanceTimeBy(600)
                    assertCoverFraming(onNodeWithTag("player").captureToImage().toPixelMap(), axis, compactHeight)
                }
                mainClock.autoAdvance = true
                onNodeWithContentDescription("我喜欢").assertIsDisplayed()
                if (idleOnly) return@runDesktopComposeUiTest
                if (width == 960) {
                    val image = onNodeWithTag("player").captureToImage().toPixelMap()
                    // 在随居中封面移动的纯色区采样，避开中央定位标记和两侧渐隐。
                    val sampleX = (axis - compactHeight * (coverWidth / 320f) * .1f).toInt()
                    for (y in 0..42) {
                        assertEquals(Color(0xFF258396), image[sampleX, y], "沉浸封面应在透明标题栏后连续铺满 y=$y")
                    }
                }
                val lyrics = onNode(hasScrollAction())
                val before = lyrics.fetchSemanticsNode().boundsInRoot
                lyrics.performMouseInput { moveTo(center); scroll(2f) }
                val exit = onNodeWithText("退出歌词滚动模式").assertIsDisplayed()
                val bounds = exit.fetchSemanticsNode().boundsInRoot
                assertEquals(before, lyrics.fetchSemanticsNode().boundsInRoot)
                save("pad-browse-$width")
                if (width == 1811) assertTrue(bounds.left in 948f..952f && bounds.bottom in 832f..842f, "$bounds")
                if (width == 1811) {
                    val line = onAllNodes(hasText("行歌词", substring = true), useUnmergedTree = true)
                        .fetchSemanticsNodes().map { it.boundsInRoot }.first { it.overlaps(bounds) }
                    assertTrue(kotlin.math.abs(line.left - bounds.left) < 2f, "$line and $bounds")
                }
                mainClock.autoAdvance = false
                exit.performTouchInput { click() }
                mainClock.advanceTimeBy(80)
                val midway = exit.fetchSemanticsNode().boundsInRoot
                assertTrue(midway.top > bounds.top && midway.top < bounds.top + 100f, "退场位置 $midway")
                save("pad-browse-exit-$width")
                mainClock.autoAdvance = true
                exit.assertDoesNotExist()
                if (width == 600) {
                    lyrics.performTouchInput { swipeLeft() }
                } else {
                    onNodeWithContentDescription("展开播放队列").performClick()
                }
                onNodeWithContentDescription("收起队列").assertIsDisplayed()
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("测试曲目 1").fetchSemanticsNodes().isNotEmpty() }
                if (width == 1811) {
                    // 逐帧比较悬停叠色时固定流动背景，避免底色变化干扰取样。
                    runOnIdle { windowActive.value = false }
                    checkQueueHover()
                    runOnIdle { windowActive.value = true }
                }
                onNodeWithText("测试曲目 1").performMouseInput { moveTo(center) }
                val more = onNodeWithContentDescription("更多")
                val next = onNodeWithContentDescription("下一首播放")
                val remove = onNodeWithContentDescription("移出播放列表")
                if (width == 600) {
                    more.assertIsDisplayed()
                    next.assertDoesNotExist()
                    remove.assertDoesNotExist()
                } else {
                    more.assertDoesNotExist()
                    next.assertIsDisplayed()
                    remove.assertIsDisplayed()
                }
                if (width == 1811) {
                    val end = remove.fetchSemanticsNode().boundsInRoot.right
                    assertTrue(end in 1570f..1620f, "队列右侧应保留外边距 $end")
                }
                if (width == 1811) {
                    val wave = onNodeWithContentDescription("当前播放", useUnmergedTree = true)
                        .fetchSemanticsNode().boundsInRoot
                    val title = onAllNodesWithText("测试曲目 0", useUnmergedTree = true)
                        .fetchSemanticsNodes().map { it.boundsInRoot }.single { it.left > width / 2f }
                    assertTrue(title.left - wave.right in 0f..8f && kotlin.math.abs(title.center.y - wave.center.y) < 2f,
                        "音波应在歌曲标题前 $wave $title")
                    val loaded = requests.size
                    assertTrue(loaded > 0)
                    exerciseDrawer()
                    assertEquals(loaded, requests.size, "横拖、关闭和重开时不应重新加载封面")
                    exerciseReturnToTop()
                    onNodeWithText("测试曲目 1").performMouseInput { moveTo(center) }
                }
                save("pad-queue-$width")
                val handle = onNodeWithContentDescription("收起队列")
                val song = onNodeWithText("测试曲目 1")
                if (width == 960) {
                    song.performTouchInput { down(Offset(35f, centerY)); moveBy(Offset(6.5f, 0f), 8L); up() }
                    waitForIdle()
                    handle.assertIsDisplayed()
                }
                val expandedOffset = runOnIdle { sheet.requireOffset() }
                song.performMouseInput { moveTo(center); scroll(-4f) }
                waitForIdle()
                runOnIdle { assertEquals(expandedOffset, sheet.requireOffset(), "队列到顶后滚轮不应拉下播放页") }
                val anchor = handle.fetchSemanticsNode().boundsInRoot
                song.performTouchInput { down(Offset(35f, centerY)); moveBy(Offset(-90f, 0f)) }
                waitForIdle()
                assertEquals(anchor, handle.fetchSemanticsNode().boundsInRoot)
                save("pad-swipe-$width")
                song.performTouchInput { moveBy(Offset(90f, 0f)); up() }
                waitForIdle()
                if (width == 960) song.performSemanticsAction(SemanticsActions.RequestFocus)
                if (width == 1811) handle.performTouchInput { swipe(center, center + Offset(730f, 0f)) }
                else handle.performTouchInput { click() }
                save("pad-closed-$width")
                onNodeWithContentDescription("打开队列").assertIsDisplayed()
                onNodeWithText("播放队列").assertDoesNotExist()
                if (width == 960) {
                    onNodeWithContentDescription("打开队列").assertIsFocused()
                    repeat(5) {
                        onRoot().performKeyInput { pressKey(Key.Tab) }
                        waitForIdle()
                        val focused = onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes()
                        assertTrue(focused.none { it.positionInRoot.x >= width }, "Tab 不应进入已收起的队列")
                    }
                }
                onNodeWithContentDescription("收起播放页").performTouchInput { click() }
                runOnIdle { assertTrue(sheet.isCollapsed) }
            }
        } finally {
            owner.viewModelStore.clear()
            stopKoin()
            Dispatchers.resetMain()
        }
    }
}
