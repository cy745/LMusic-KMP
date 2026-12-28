package com.lalilu.lplayer.screen

import androidx.compose.foundation.background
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

    private fun cover(): ImageBitmap {
        val bitmap = ImageBitmap(320, 320)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        paint.color = Color(0xFF258396)
        canvas.drawRect(0f, 0f, 320f, 320f, paint)
        paint.color = Color(0xFFEF9A65)
        canvas.drawCircle(Offset(160f, 160f), 98f, paint)
        paint.color = Color(0xFF142939)
        canvas.drawRect(0f, 256f, 320f, 320f, paint)
        return bitmap
    }

    private fun ImageBitmap.png() = Image.makeFromBitmap(asSkiaBitmap()).use { image ->
        checkNotNull(image.encodeToData()).use { it.bytes }
    }

    private fun ComposeUiTest.save(name: String) {
        val directory = System.getenv("LMUSIC_UI_SCREENSHOT_DIR") ?: return
        File(File(directory).apply { mkdirs() }, "$name.png").writeBytes(onNodeWithTag("player").captureToImage().png())
    }

    @Test
    fun brightAccentUsesTheColorfulRegionEvenWhenItIsSmaller() {
        val tile = ImageBitmap(64, 64)
        val canvas = Canvas(tile)
        val paint = Paint()
        paint.color = Color(0xFFAE8196)
        canvas.drawRect(0f, 0f, 64f, 64f, paint)
        paint.color = Color(0xFFE8BD9F)
        canvas.drawRect(0f, 0f, 25f, 64f, paint)
        val warm = tile.coverPalette()
        assertTrue(warm.base.blue > warm.base.green)
        assertTrue(warm.accent.red > .97f && warm.accent.green in .78f.. .88f && warm.accent.blue in .68f.. .77f)
        val cool = cover().coverPalette().accent
        assertTrue(cool.blue - cool.red > .2f)
        paint.color = Color.Gray
        canvas.drawRect(0f, 0f, 64f, 64f, paint)
        val neutral = tile.coverPalette().accent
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
    fun hiddenWindowFreezesLightUntilTheVisiblePlayerIsPlayingAgain() = runDesktopComposeUiTest(240, 160) {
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
    fun palettePreservesAreaSecondaryColorAndShadows() {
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
    fun wideScreenIdleAndWake() = exercisePlayer(1811, 946, idleOnly = true)

    @Test
    fun portraitTablet() = exercisePlayer(600, 960)

    @Test
    fun shortDesktopWindow() = exercisePlayer(960, 420)

    @Test
    fun scaledDesktopMetadataRemainsVisible() = exercisePlayer(
        1080, 735, idleOnly = true, fontScale = 1.25f, firstTrack = LAudio("0", "Angles", "Ave Mujica", "local"),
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
        fontScale: Float = 1f,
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
                val immersive = mutableStateOf(false)
                val cover = cover()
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
                        override val statusBars = PlatformInsets(0, if (width == 960 || width == 1080) 36 else 0, 0, 0)
                    }
                    CompositionLocalProvider(
                        LocalDensity provides Density(LocalDensity.current.density, fontScale),
                        LocalPlatformWindowInsets provides systemBars,
                        LocalAsyncImagePreviewHandler provides thumbnails,
                        LocalPadPlayerSheet provides sheet,
                        LocalViewModelStoreOwner provides owner,
                        LocalInspectionMode provides true,
                        LocalFontFamily provides FontFamily.Default,
                        LocalSeedColor provides seed,
                        LocalMediaSourceStatuses provides status,
                    ) {
                        BottomSheetScaffold(
                            scaffoldState = rememberBottomSheetScaffoldState(sheet),
                            sheetPeekHeight = 0.dp,
                            sheetContent = {
                                PlayerScreenForPadContent(
                                    modifier = Modifier.testTag("player"),
                                    currentItem = remember { mutableStateOf(songs.first()) },
                                    coverData = { data },
                                    timeline = timeline,
                                    sampledPlaybackKey = { timeline.playbackKey },
                                    isPlaying = remember { mutableStateOf(false) },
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
                save("pad-square-$width")
                checkMetadataFits(firstTrack)
                if (width == 960) {
                    val down = onNodeWithContentDescription("收起播放页").fetchSemanticsNode().boundsInRoot
                    assertTrue(down.top in 44f..52f, "应避开 36dp 标题栏并留间距，实测 $down")
                }
                onNodeWithContentDescription("我喜欢").assertIsDisplayed()
                mainClock.autoAdvance = false
                onNodeWithContentDescription("切换至沉浸封面").performTouchInput { click() }
                mainClock.advanceTimeBy(720)
                onNodeWithContentDescription("切换至方形封面").assertIsDisplayed()
                save("pad-immersive-$width")
                checkMetadataFits(firstTrack)
                // 大窗口下把十秒静置和整套抽屉手势分开渲染，避免软件绘制占满单次测试时限。
                if (idleOnly || width != 1811) {
                    val artist = onNodeWithText(firstTrack.subtitle)
                    val initialArtist = artist.fetchSemanticsNode().boundsInRoot
                    mainClock.advanceTimeBy(8800)
                    onNodeWithContentDescription("我喜欢").assertIsDisplayed()
                    mainClock.advanceTimeBy(1700)
                    onNodeWithContentDescription("我喜欢").assertDoesNotExist()
                    onNodeWithContentDescription("打开队列").assertDoesNotExist()
                    onNodeWithContentDescription("收起播放页").assertDoesNotExist()
                    val restingArtist = artist.fetchSemanticsNode().boundsInRoot
                    assertTrue(restingArtist.top > initialArtist.top + 90f && restingArtist.bottom < height,
                        "$initialArtist -> $restingArtist")
                    save("pad-idle-$width")
                    checkMetadataFits(firstTrack)
                    onNodeWithTag("player").performTouchInput { click(center) }
                    mainClock.advanceTimeBy(600)
                }
                mainClock.autoAdvance = true
                onNodeWithContentDescription("我喜欢").assertIsDisplayed()
                if (idleOnly) return@runDesktopComposeUiTest
                if (width == 960) {
                    val image = onNodeWithTag("player").captureToImage().toPixelMap()
                    assertEquals(image[128, 12], image[128, 42], "沉浸封面应在透明标题栏后连续铺满")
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
                if (width == 1811) checkQueueHover()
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
