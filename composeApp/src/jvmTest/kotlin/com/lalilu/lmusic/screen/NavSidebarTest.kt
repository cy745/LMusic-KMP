package com.lalilu.lmusic.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.navigation3.runtime.NavBackStack
import com.lalilu.RemixIcon
import com.lalilu.krouter.KRouter
import com.lalilu.lalbum.screen.AlbumsScreen
import com.lalilu.lhome.screen.HomeScreen
import com.lalilu.lmedia.domain.model.LAlbum
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmusic.kRouterInjectMap
import com.lalilu.lmusic.window.WindowInputRoot
import com.lalilu.navigation.Screen
import com.lalilu.navigation.ScreenInfo
import com.lalilu.navigation.ScreenInfoFactory
import com.lalilu.navigation.ScreenWrapper
import com.lalilu.navigation.actualScreen
import kotlinx.serialization.json.Json
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class NavSidebarTest {
    private object Page : Screen { @Composable override fun Content() = Unit }

    private val first = SidebarPin("a", SidebarRoute("/a"), "A")
    private val second = SidebarPin("b", SidebarRoute("/b"), "B")
    private val group = SidebarGroup("group", "Discover", listOf(first, second))
    private val initial = SidebarLayout(listOf(group))
    private val home = ScreenWrapper(HomeScreen, route = "/home")
    private val detail = ScreenWrapper(Page, mutableMapOf("albumId" to "album:2", "sidebarTitle" to "Album Two",
        "sharedMap" to mapOf("old" to "transition")), "/albums/detail")

    private fun ComposeUiTest.mount(startingLayout: SidebarLayout = initial) = mutableStateOf(startingLayout).also { layout ->
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                MaterialTheme {
                    NavSidebar(layout.value, { layout.value = it }, listOf(home, detail),
                        activate = { _, _ -> fail("Drag navigated") }, close = { _, _ -> fail("Drag closed a visit") },
                        open = { fail("Drag opened a pin") }, modifier = Modifier.fillMaxSize(), resolve = { Page })
                }
            }
        }
    }

    @Test fun mouseCopiesOnlyOnDrop() = copyFromStack(touch = false)
    @Test fun touchCopiesOnlyOnDrop() = copyFromStack(touch = true)

    @Test fun groupHeaderListFocusFeedback() = checkGroupHeaderFeedback(grid = false)
    @Test fun groupHeaderGridFocusFeedback() = checkGroupHeaderFeedback(grid = true)

    private fun checkGroupHeaderFeedback(grid: Boolean) = runDesktopComposeUiTest(width = 240, height = 460) {
        val surface = Color(0xff24292d)
        val layout = mutableStateOf(SidebarLayout(listOf(group.copy(grid = grid))))
        // The current Windows Native window reports Keyboard even for mouse clicks.
        val nativeInputMode = object : InputModeManager {
            override val inputMode = InputMode.Keyboard
            override fun requestInputMode(inputMode: InputMode) = false
        }
        setContent {
            CompositionLocalProvider(LocalInputModeManager provides nativeInputMode) {
                WindowInputRoot {
                    MaterialTheme(colorScheme = darkColorScheme()) {
                        NavSidebar(layout.value, { layout.value = it }, listOf(home),
                            { _, _ -> }, { _, _ -> }, {}, Modifier.fillMaxSize().background(surface), resolve = { Page })
                    }
                }
            }
        }
        val header = onNodeWithTag("sidebar-group:group")
        fun fill(): Color {
            val pixels = header.captureToImage().toPixelMap()
            return pixels[pixels.width / 2, pixels.height / 2]
        }
        assertEquals(surface, fill())
        repeat(2) { step ->
            header.performMouseInput { moveTo(center) }
            onNodeWithText("⋯", useUnmergedTree = true).assertIsDisplayed()
            assertNotEquals(surface, fill())
            header.performMouseInput { click() }
            onRoot().performMouseInput { moveTo(Offset(120f, 300f)) }
            mainClock.advanceTimeBy(650)
            onNodeWithText("⋯", useUnmergedTree = true).assertDoesNotExist()
            runOnIdle { assertEquals(step == 0, layout.value.groups.single().collapsed) }
            header.assertIsFocused()
            assertEquals(surface, fill(), "The group still has a background after mouse exit")
        }
        onRoot().performKeyInput { pressKey(Key.Tab) }
        header.assertIsNotFocused()
        onRoot().performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) } }
        header.assertIsFocused()
        assertNotEquals(surface, fill(), "Keyboard focus must still be visible")
    }

    @Test fun listAndDetailRoutesDeclareTheirOwnIcons() = runDesktopComposeUiTest {
        KRouter.init(kRouterInjectMap()::getMap)
        val expected = mapOf(
            SidebarRoute("/home") to RemixIcon.System.loaderLine,
            SidebarRoute("/pages/artists") to RemixIcon.UserAndFaces.groupLine,
            SidebarRoute("/pages/artists/detail", mapOf("artistId" to "a")) to RemixIcon.UserAndFaces.userLine,
            SidebarRoute("/pages/albums") to RemixIcon.Others.bookShelfLine,
            SidebarRoute("/pages/albums/detail", mapOf("albumId" to "b")) to RemixIcon.Media.discLine,
            SidebarRoute("/pages/songs") to RemixIcon.Media.music2Line,
            SidebarRoute("/song/detail", mapOf("mediaId" to "s")) to RemixIcon.Media.musicLine,
            SidebarRoute("/pages/playlist") to RemixIcon.Document.folderMusicLine,
            SidebarRoute("/pages/playlist/detail", mapOf("playlistId" to "p")) to RemixIcon.Media.playListLine,
            SidebarRoute("/playlist/add", lists = mapOf("mediaIds" to listOf("s"))) to RemixIcon.Media.playListAddLine,
            SidebarRoute("/settings/fonts") to RemixIcon.Editor.fontSize,
            SidebarRoute("/settings/fonts/detail", mapOf("fileName" to "font.ttf")) to RemixIcon.Editor.fontFamily,
            SidebarRoute("/settings") to RemixIcon.System.settings2Line,
            SidebarRoute("/log") to RemixIcon.Development.terminalLine,
            SidebarRoute("/media_source") to RemixIcon.Document.folderOpenLine,
        )
        val screens = expected.keys.associateWith { route ->
            assertIs<ScreenInfoFactory>(route.open()?.actualScreen(), route.path)
        }
        setContent {
            for ((route, screen) in screens) {
                assertEquals(expected[route], screen.provideScreenInfo().icon, route.path)
            }
        }
    }

    @Test fun pinsAndVisitsFollowScreenInfoEvenOnKnownRoutes() = runDesktopComposeUiTest(width = 240, height = 340) {
        val icon = mutableStateOf(RemixIcon.Others.bookShelfLine)
        val albums = AlbumsScreen()
        val page = object : Screen by albums, ScreenInfoFactory {
            @Composable override fun provideScreenInfo() = ScreenInfo(title = { "Albums" }, icon = icon.value)
        }
        val visit = ScreenWrapper(page, route = "/pages/albums")
        val pin = SidebarPin("albums", SidebarRoute("/pages/albums"), "Albums")
        val layout = SidebarLayout(emptyList(), listOf(pin))
        setContent {
            MaterialTheme {
                NavSidebar(layout, {}, listOf(home, visit), { _, _ -> }, { _, _ -> }, {},
                    Modifier.fillMaxSize(), resolve = { visit })
            }
        }
        fun pixels(tag: String): IntArray {
            val image = onNodeWithTag(tag).captureToImage()
            return IntArray(image.width * image.height).also { image.readPixels(it) }
        }
        val before = listOf("sidebar-pin:albums", "sidebar-visit:1").associateWith { pixels(it) }
        runOnIdle { icon.value = RemixIcon.Media.discLine }
        for ((tag, old) in before) {
            assertFalse(old.contentEquals(pixels(tag)), "$tag ignored the updated ScreenInfo icon")
        }
    }

    @Test fun draggingAlbumsReusesItsLocalizedTitleThroughGhostAndScrollablePreview() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            var titleLoads = 0
            val albums = AlbumsScreen()
            val page = object : Screen by albums, ScreenInfoFactory {
                @Composable override fun provideScreenInfo(): ScreenInfo {
                    val info = albums.provideScreenInfo()
                    return info.copy(title = {
                        DisposableEffect(Unit) { titleLoads++; onDispose {} }
                        info.title()
                    })
                }
            }
            val visit = ScreenWrapper(page, route = "/pages/albums")
            val pins = (1..18).map { SidebarPin("row$it", SidebarRoute("/row/$it"), "Row $it") }
            val layout = mutableStateOf(SidebarLayout(listOf(group.copy(pins = pins))))
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    NavSidebar(layout.value, { layout.value = it }, listOf(home, visit),
                        { _, _ -> fail("Drag navigated") }, { _, _ -> fail("Drag closed a visit") },
                        { fail("Drag opened a pin") }, Modifier.fillMaxSize(), resolve = { Page })
                }
            }
            onNode(hasScrollToIndexAction()).performScrollToKey("divider")
            val origin = onNodeWithTag("sidebar-visit:1").fetchSemanticsNode().boundsInRoot.center
            val edge = 4f
            mainClock.autoAdvance = false
            onRoot().performMouseInput { moveTo(origin); press(); moveBy(Offset(18f, 0f)) }
            mainClock.advanceTimeByFrame()
            onNodeWithTag("sidebar-ghost").assertExists()
            // Continuous input in the edge zone must not restart scrolling on every frame.
            repeat(30) { frame ->
                onRoot().performMouseInput { moveTo(Offset(origin.x, edge + frame % 2)) }
                mainClock.advanceTimeByFrame()
            }
            onNodeWithTag("sidebar-visit:1").assertIsNotDisplayed()
            mainClock.advanceTimeBy(3_500)
            onNodeWithTag("sidebar-group:group").assertIsDisplayed()
            runOnIdle { assertEquals(1, titleLoads, "Drag preview loaded the source title again") }
            onRoot().performMouseInput { release() }
            mainClock.autoAdvance = true
            runOnIdle { assertEquals("/pages/albums", layout.value.groups.single().pins.first().route.path) }
        }

    private fun copyFromStack(touch: Boolean) =
        runDesktopComposeUiTest(width = 240, height = 460) {
            val layout = mount()
            val root = onRoot()
            val origin = onNodeWithTag("sidebar-visit:1").fetchSemanticsNode().boundsInRoot.center
            val pin = onNodeWithTag("sidebar-pin:a")
            val before = pin.fetchSemanticsNode().boundsInRoot
            if (touch) {
                root.performTouchInput { down(origin) }
                mainClock.advanceTimeBy(650)
                root.performTouchInput { moveTo(origin + Offset(30f, 0f)) }
            } else root.performMouseInput { moveTo(origin); press(); moveTo(origin + Offset(30f, 0f)) }
            onNodeWithTag("sidebar-ghost").assertExists()
            val slot = Offset(76f, before.top + 3f)
            if (touch) root.performTouchInput { moveTo(slot) } else root.performMouseInput { moveTo(slot) }
            onNodeWithTag("sidebar-insertion").assertExists()
            onNodeWithTag("sidebar-ghost").assertExists()
            assertEquals(before, pin.fetchSemanticsNode().boundsInRoot)
            onNodeWithTag("sidebar-visit:1").assertExists()
            runOnIdle { assertEquals(initial, layout.value) }
            if (touch) root.performTouchInput { up() } else root.performMouseInput { release() }
            runOnIdle {
                val pins = layout.value.groups.single().pins
                assertEquals(listOf("Album Two", "A", "B"), pins.map { it.title })
                assertEquals(mapOf("albumId" to "album:2"), pins.first().route.strings)
            }
        }
    @Test fun ordinaryTouchSwipeScrollsTemporaryVisits() = runDesktopComposeUiTest(width = 240, height = 460) {
        val visits = (0 until 50).map { ScreenWrapper(Page, mutableMapOf("sidebarTitle" to "Page $it"), "/$it") }
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                MaterialTheme {
                    NavSidebar(initial, { fail("Swipe changed pins") }, visits,
                        { _, _ -> fail("Swipe navigated") }, { _, _ -> fail("Swipe closed a visit") },
                        { fail("Swipe opened a pin") }, Modifier.fillMaxSize(), resolve = { Page })
                }
            }
        }
        onNodeWithTag("sidebar-visit:49").assertIsDisplayed()
        onNodeWithTag("sidebar-list").performTouchInput { swipeUp(durationMillis = 180) }
        onNodeWithTag("sidebar-visit:49").assertDoesNotExist()
        onNodeWithTag("sidebar-ghost").assertDoesNotExist()
    }

    @Test fun sidebarSwitchesAndClosesTheChosenVisit() = runDesktopComposeUiTest(width = 240, height = 460) {
        val latest = ScreenWrapper(Page, mutableMapOf("sidebarTitle" to "Latest"), "/latest")
        val earlier = ScreenWrapper(Page, route = "/earlier")
        val stack = NavBackStack<Screen>(home, earlier, detail, latest)
        setContent {
            MaterialTheme {
                NavSidebar(initial, {}, stack.toList(), stack::returnToVisit, stack::closeVisit,
                    {}, Modifier.fillMaxSize(), resolve = { Page })
            }
        }
        onNodeWithTag("sidebar-visit:2").performClick()
        runOnIdle { assertEquals(listOf(home, earlier, detail), stack.toList()) }
        onNodeWithTag("sidebar-visit:3").assertDoesNotExist()
        onNodeWithTag("sidebar-visit:1").performMouseInput { click(button = MouseButton.Secondary) }
        onNodeWithText("关闭页面").assertHeightIsEqualTo(32.dp).performClick()
        runOnIdle { assertEquals(listOf(home, detail), stack.toList()) }
        onNodeWithTag("sidebar-visit:1").performTouchInput { longClick() }
        onNodeWithText("关闭页面").assertHeightIsAtLeast(48.dp).performClick()
        runOnIdle { assertEquals(listOf(home), stack.toList()) }
        onNodeWithTag("sidebar-visit:0").assertDoesNotExist()
        onNodeWithTag("sidebar-visit:1").assertDoesNotExist()
    }

    @Test fun songsPinAndClosingTheDetailLeaveOneSelectedSongsVisit() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            KRouter.init(kRouterInjectMap()::getMap)
            val pin = SidebarPin("songs", SidebarRoute("/pages/songs"), "歌曲")
            val layout = SidebarLayout(emptyList(), listOf(pin))
            val original = assertNotNull(pin.route.open())
            val song = assertNotNull(SidebarRoute("/song/detail", mapOf("mediaId" to "spring")).open("春风十里"))
            val stack = NavBackStack<Screen>(home, original, song, detail)
            setContent {
                MaterialTheme {
                    NavSidebar(layout, {}, stack.toList(), stack::returnToVisit, stack::closeVisit,
                        stack::openPin, Modifier.fillMaxSize(), resolve = { Page })
                }
            }
            fun assertOneList(expected: Screen) {
                onNodeWithTag("sidebar-pin:songs").assertIsSelected()
                onNodeWithTag("sidebar-visit:1").assertIsSelected()
                onNodeWithTag("sidebar-visit:2").assertDoesNotExist()
                onNodeWithTag("sidebar-visit:3").assertDoesNotExist()
                runOnIdle {
                    assertEquals(2, stack.size)
                    assertSame(home, stack.first())
                    assertSame(expected, stack.last())
                }
            }
            onNodeWithTag("sidebar-pin:songs").performClick()
            assertOneList(original)

            val current = assertNotNull(pin.route.open())
            runOnIdle {
                stack.add(song)
                stack.add(current)
            }
            onNodeWithTag("sidebar-visit:2").performMouseInput { click(button = MouseButton.Secondary) }
            onNodeWithText("关闭页面").performClick()
            assertOneList(current)
        }

    @Test fun temporaryVisitAnimatesToItsNewPositionWhenActivated() = runDesktopComposeUiTest(width = 240, height = 460) {
        val latest = ScreenWrapper(Page, mutableMapOf("sidebarTitle" to "Latest"), "/latest")
        val stack = mutableStateListOf<Screen>(home, detail, latest)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                MaterialTheme {
                    NavSidebar(initial, {}, stack.toList(), stack::returnToVisit, stack::closeVisit,
                        {}, Modifier.fillMaxSize(), resolve = { Page })
                }
            }
        }
        val visit = onNodeWithText("Album Two")
        fun rowY() = visit.fetchSemanticsNode().boundsInRoot.center.y
        val start = rowY()
        mainClock.autoAdvance = false
        runOnIdle { stack.returnToVisit(1, detail) }
        mainClock.advanceTimeBy(64)
        val moving = rowY()
        mainClock.advanceTimeBy(1200)
        val end = rowY()
        assertTrue(end < moving && moving < start, "Expected animated upward movement: $start -> $moving -> $end")
    }

    @Test fun leavingTheSidebarCancelsThePreview() = runDesktopComposeUiTest(width = 240, height = 460) {
        val layout = mount()
        val origin = onNodeWithTag("sidebar-visit:1").fetchSemanticsNode().boundsInRoot.center
        val slot = onNodeWithTag("sidebar-pin:a").fetchSemanticsNode().boundsInRoot.center
        onRoot().performMouseInput { moveTo(origin); press(); moveTo(slot) }
        onNodeWithTag("sidebar-insertion").assertExists()
        onRoot().performMouseInput { moveTo(Offset(260f, slot.y)); release() }
        runOnIdle { assertEquals(initial, layout.value) }
        onNodeWithTag("sidebar-ghost").assertDoesNotExist()
    }

    @Test fun combineOnReleaseReplacesTheTargetAndAllowsLaterRenameAndReorder() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            val target = SidebarPin("c", SidebarRoute("/c"), "C")
            val last = SidebarPin("d", SidebarRoute("/d"), "D")
            val start = initial.insertOutside(target, null).insertOutside(last, null)
            val layout = mount(start)
            val from = onNodeWithTag("sidebar-pin:a").fetchSemanticsNode().boundsInRoot.center
            val to = onNodeWithTag("sidebar-pin:c").fetchSemanticsNode().boundsInRoot
            onRoot().performMouseInput { moveTo(from); press(); moveTo(to.center) }
            val outline = onNodeWithTag("sidebar-combine").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertEquals(to.center, outline.center)
            onNodeWithText("与此元素组合").assertIsDisplayed()
            onNodeWithText(" · C").assertIsDisplayed()
            onNodeWithTag("sidebar-insertion").assertDoesNotExist()
            runOnIdle { assertEquals(start, layout.value) }
            onRoot().performMouseInput { release() }
            onNodeWithText("与此元素组合").assertDoesNotExist()
            onNode(hasSetTextAction()).assertDoesNotExist()
            val created = runOnIdle { layout.value.groups.last() }
            assertTrue(created.title.isNotBlank())
            assertNotEquals(group.title, created.title)
            assertEquals(listOf(target, first), created.pins)
            runOnIdle {
                assertEquals(listOf(second), layout.value.groups.first().pins)
                assertEquals(listOf(group.key, created.key, last.key), layout.value.topLevel.map { it.key })
                assertEquals(layout.value, Json.decodeFromString<SidebarLayout>(Json.encodeToString(layout.value)))
            }
            onNodeWithTag("sidebar-${created.key}").performMouseInput { click(button = MouseButton.Secondary) }
            onNodeWithText("重命名分组").performClick()
            onNode(hasSetTextAction()).performTextReplacement("Favorites")
            onNodeWithText("保存").performClick()
            dragBetween("sidebar-${created.key}", "sidebar-group:group", atTop = true)
            runOnIdle { assertEquals(listOf("Favorites", "Discover"), layout.value.groups.map { it.title }) }
        }

    @Test fun longPressAndDragCombinesACopyOfTheVisitWithTheTopPin() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            val start = SidebarLayout(emptyList(), listOf(first, second))
            val layout = mount(start)
            val from = onNodeWithTag("sidebar-visit:1").fetchSemanticsNode().boundsInRoot.center
            val to = onNodeWithTag("sidebar-pin:a").fetchSemanticsNode().boundsInRoot.center
            onRoot().performTouchInput { down(from) }
            mainClock.advanceTimeBy(650)
            onRoot().performTouchInput { moveTo(to) }
            onNodeWithTag("sidebar-combine").assertIsDisplayed()
            onNodeWithText("与此元素组合").assertIsDisplayed()
            runOnIdle { assertEquals(start, layout.value) }
            onRoot().performTouchInput { up() }
            onNodeWithTag("sidebar-visit:1").assertIsDisplayed()
            onNode(hasSetTextAction()).assertDoesNotExist()
            runOnIdle {
                val created = layout.value.groups.single()
                assertEquals(listOf(created, second), layout.value.topLevel)
                assertEquals(listOf(first.route, detail.sidebarRoute()), created.pins.map { it.route })
            }
        }

    @Test fun movingFromTheCenterToEitherEdgeSortsWithoutCombining() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            val third = SidebarPin("c", SidebarRoute("/c"), "C")
            val layout = mount(SidebarLayout(emptyList(), listOf(first, second, third)))
            val root = onRoot()
            fun sortAt(target: String, above: Boolean) {
                val from = onNodeWithTag("sidebar-pin:a").fetchSemanticsNode().boundsInRoot.center
                val bounds = onNodeWithTag("sidebar-pin:$target").fetchSemanticsNode().boundsInRoot
                root.performMouseInput { moveTo(from); press(); moveTo(bounds.center) }
                onNodeWithTag("sidebar-combine").assertIsDisplayed()
                val edge = if (above) bounds.top + 3f else bounds.bottom - 3f
                root.performMouseInput { moveTo(Offset(bounds.center.x, edge)) }
                onNodeWithTag("sidebar-combine").assertDoesNotExist()
                onNodeWithTag("sidebar-insertion").assertExists()
                root.performMouseInput { release() }
            }
            sortAt("c", above = false)
            runOnIdle { assertEquals(listOf(second, third, first), layout.value.topLevel) }
            sortAt("b", above = true)
            runOnIdle { assertEquals(listOf(first, second, third), layout.value.topLevel) }
        }

    @Test fun dividerStaysInertAndCancelsTheCombinationPreview() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            val start = initial.insertOutside(SidebarPin("c", SidebarRoute("/c"), "C"), null)
            val layout = mount(start)
            val from = onNodeWithTag("sidebar-pin:a").fetchSemanticsNode().boundsInRoot.center
            val to = onNodeWithTag("sidebar-pin:c").fetchSemanticsNode().boundsInRoot.center
            val divider = onNodeWithTag("sidebar-divider").fetchSemanticsNode().boundsInRoot.center
            val root = onRoot()
            for (x in listOf(60f, 180f)) {
                root.performMouseInput { moveTo(from); press(); moveTo(to) }
                onNodeWithTag("sidebar-combine").assertExists()
                root.performMouseInput { moveTo(Offset(x, divider.y)) }
                onNodeWithTag("sidebar-combine").assertDoesNotExist()
                onNodeWithTag("sidebar-insertion").assertDoesNotExist()
                onNodeWithText("移到分组外").assertDoesNotExist()
                onNodeWithText("新建分组").assertDoesNotExist()
                root.performMouseInput { release() }
                runOnIdle { assertEquals(start, layout.value) }
                onNode(hasSetTextAction()).assertDoesNotExist()
            }
        }

    private fun ComposeUiTest.dragBetween(source: String, target: String, atTop: Boolean = false) {
        val from = onNodeWithTag(source).fetchSemanticsNode().boundsInRoot.center
        onRoot().performMouseInput { moveTo(from); press(); moveBy(Offset(20f, 0f)) }
        val bounds = onNodeWithTag(target).fetchSemanticsNode().boundsInRoot
        val to = if (atTop) Offset(bounds.center.x, bounds.top + 3f) else bounds.center
        onRoot().performMouseInput { moveTo(to); release() }
    }

    @Test fun pinCanLeaveAGroupAndReturnThroughTheSharedList() = runDesktopComposeUiTest(width = 240, height = 460) {
        val layout = mount()
        dragBetween("sidebar-pin:a", "sidebar-gap:group:group")
        runOnIdle {
            assertEquals(listOf(first), layout.value.ungrouped)
            assertEquals(listOf(second), layout.value.groups.single().pins)
            assertEquals(layout.value, Json.decodeFromString<SidebarLayout>(Json.encodeToString(layout.value)))
        }
        dragBetween("sidebar-pin:a", "sidebar-pin:b")
        runOnIdle {
            assertEquals(emptyList(), layout.value.ungrouped)
            assertEquals(listOf(second, first), layout.value.groups.single().pins)
        }
        onNodeWithTag("sidebar-pin:a").performMouseInput { click(button = MouseButton.Secondary) }
        onNodeWithText("取消固定").performClick()
        runOnIdle { assertEquals(listOf(second), layout.value.groups.single().pins) }
    }

    @Test fun theHomePinShowsSelectionWithoutAnyTemporaryHomeRow() = runDesktopComposeUiTest {
        KRouter.init(kRouterInjectMap()::getMap)
        val stack = NavBackStack<Screen>(home)
        val homePin = SidebarPin("home", SidebarRoute("/home"), "首页")
        val albums = SidebarPin("albums", SidebarRoute("/pages/albums"), "专辑")
        val layout = SidebarLayout(emptyList(), listOf(homePin, albums))
        setContent {
            MaterialTheme {
                NavSidebar(layout, {}, stack.toList(), stack::returnToVisit, stack::closeVisit,
                    stack::openPin, Modifier.fillMaxSize(), resolve = { Page })
            }
        }
        onNodeWithTag("sidebar-pin:home").assertIsSelected()
        onNodeWithTag("sidebar-visit:0").assertDoesNotExist()
        onNodeWithTag("sidebar-pin:albums").performClick()
        onNodeWithTag("sidebar-visit:0").assertDoesNotExist()
        onNodeWithTag("sidebar-visit:1").assertIsSelected()
        onNodeWithTag("sidebar-pin:home").performClick()
        onNodeWithTag("sidebar-pin:home").assertIsSelected()
        onNodeWithTag("sidebar-visit:0").assertDoesNotExist()
        onNodeWithTag("sidebar-visit:1").assertDoesNotExist()
        runOnIdle { assertSame(home, stack.single()) }
    }

    @Test fun onlyThePinnedCopyUsesTheAccentWhileBothEntriesShowSelection() = runDesktopComposeUiTest(width = 240, height = 460) {
        val pin = SidebarPin("album", assertNotNull(detail.sidebarRoute()), "Album Two")
        val layout = mutableStateOf(SidebarLayout(listOf(group.copy(pins = listOf(pin)))))
        val accent = Color(0xffb5deff)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primaryContainer = accent)) {
                NavSidebar(layout.value, { layout.value = it }, listOf(home, detail),
                    { _, _ -> }, { _, _ -> }, {}, Modifier.fillMaxSize().background(Color.White), resolve = { Page })
            }
        }
        fun fill(tag: String): Color {
            val image = onNodeWithTag(tag).captureToImage().toPixelMap()
            return image[image.width / 2, image.height / 4]
        }
        onNodeWithText("固定").assertDoesNotExist()
        onNodeWithText("临时页面").assertDoesNotExist()
        onNodeWithTag("sidebar-divider").assertIsDisplayed()
        onNodeWithTag("sidebar-pin:album").assertIsSelected()
        onNodeWithTag("sidebar-visit:1").assertIsSelected()
        assertEquals(accent, fill("sidebar-pin:album"))
        val subdued = fill("sidebar-visit:1")
        assertEquals(subdued.red, subdued.green)
        assertEquals(subdued.green, subdued.blue)
        assertTrue(subdued.red < Color.White.red)
        // A pin to another album with the same route path is not the current page.
        runOnIdle { layout.value = SidebarLayout(emptyList(), listOf(pin.copy(
            route = pin.route.copy(strings = mapOf("albumId" to "album:3"))
        ))) }
        onNodeWithTag("sidebar-pin:album").assertIsNotSelected()
        assertEquals(accent, fill("sidebar-visit:1"))
    }

    @Test fun mouseSeesOneOutsideLineOnEachSideOfAnExpandedGroup() = dragAcrossGroup(touch = false, collapsed = false)

    @Test fun touchSeesOneOutsideLineOnEachSideOfACollapsedGroup() = dragAcrossGroup(touch = true, collapsed = true)

    private fun dragAcrossGroup(touch: Boolean, collapsed: Boolean) = runDesktopComposeUiTest(width = 240, height = 460) {
        val above = SidebarPin("c", SidebarRoute("/c"), "C")
        val below = SidebarPin("d", SidebarRoute("/d"), "D")
        val start = SidebarLayout(listOf(group.copy(collapsed = collapsed)), listOf(above)).insertOutside(below, null)
        val layout = mount(start)
        fun bounds(key: String) = onNodeWithTag("sidebar-$key").fetchSemanticsNode().boundsInRoot
        val root = onRoot()
        val origin = bounds("visit:1").center
        if (touch) {
            root.performTouchInput { down(origin) }
            mainClock.advanceTimeBy(650)
        } else root.performMouseInput { moveTo(origin); press() }

        fun lineAt(y: Float): Float {
            val point = Offset(origin.x, y)
            if (touch) root.performTouchInput { moveTo(point) } else root.performMouseInput { moveTo(point) }
            onNodeWithTag("sidebar-destination").assertTextEquals("组外")
            return bounds("insertion").top
        }
        val upper = bounds("gap:pin:c").center.y
        val lower = bounds("gap:group:group").center.y
        val upperLines = listOf(bounds("pin:c").bottom - 3f, upper, bounds("group:group").top + 3f).map { lineAt(it) }
        val lowerLines = listOf(lower, bounds("pin:d").top + 3f).map { lineAt(it) }
        assertEquals(listOf(upper, upper, upper, lower, lower), upperLines + lowerLines)
        runOnIdle { assertEquals(start, layout.value) }
        if (touch) {
            lineAt(upper)
            root.performTouchInput { up() }
        } else root.performMouseInput { release() }
        runOnIdle {
            val copy = layout.value.ungrouped.single { it.route == detail.sidebarRoute() }
            assertEquals(if (touch) 1 else 2, layout.value.topLevel.indexOf(copy))
            assertEquals(start.groups, layout.value.groups)
        }
    }

    @Test fun insertionLineStaysBehindTheFloatingRowAndLabelStaysOnTheRight() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            val longPin = first.copy(title = "Silent Siren Selection")
            mount(SidebarLayout(listOf(group.copy(pins = listOf(longPin, second)))))
            fun bounds(key: String) = onNodeWithTag("sidebar-$key").fetchSemanticsNode().boundsInRoot
            val root = onRoot()
            val from = bounds(first.key).center
            val primary = lightColorScheme().primary
            root.performMouseInput { moveTo(from); press() }

            fun checkHint(y: Float, start: Int, label: String) {
                for (x in listOf(120f, 90f, 205f)) {
                    root.performMouseInput { moveTo(Offset(x, y - 2f)) }
                    onNodeWithTag("sidebar-destination").assertTextEquals(label)
                    val badge = bounds("destination")
                    assertEquals(240f - 10f - 7f, badge.right, 1f)
                    assertEquals(y, badge.center.y, 1f)
                    val pixels = root.captureToImage().toPixelMap()
                    val ghost = bounds("ghost")
                    if (ghost.left > start + 4) {
                        assertEquals(primary, pixels[start, y.toInt() - 2], "Missing start dot")
                        for (px in start + 4 until ghost.left.toInt() - 12) {
                            assertEquals(primary, pixels[px, y.toInt()], "Broken line at $px for $label")
                        }
                    }
                    assertNotEquals(primary, pixels[140, y.toInt()], "Line painted on top of the dragged row")
                }
            }
            val gap = bounds("gap:group:group")
            checkHint(gap.top, 33, "Discover")
            checkHint(gap.center.y, 13, "组外")
            root.performMouseInput { release() }
        }

    @Test fun draggingAWholeGroupUsesOneLineBetweenTheOtherGroups() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            val discover = group.copy(pins = listOf(first))
            val library = SidebarGroup("lib", "Library", listOf(second))
            val other = SidebarGroup("other", "Other", emptyList())
            val layout = mount(SidebarLayout(listOf(discover, library, other)))
            fun bounds(key: String) = onNodeWithTag("sidebar-$key").fetchSemanticsNode().boundsInRoot
            val from = bounds(other.key).center
            val gap = bounds("gap:group:group").center
            val nextTitle = bounds(library.key)
            val root = onRoot()
            root.performMouseInput { moveTo(from); press() }
            for (y in listOf(bounds(first.key).center.y, gap.y, nextTitle.top + 3f)) {
                root.performMouseInput { moveTo(Offset(gap.x, y)) }
                assertEquals(gap.y, bounds("insertion").top)
            }
            root.performMouseInput { release() }
            runOnIdle { assertEquals(listOf(discover, other, library), layout.value.topLevel) }
        }

    @Test fun groupEndAndStandaloneGapAreDifferentMouseTargets() = dropAcrossBoundary(false)
    @Test fun groupEndAndStandaloneGapAreDifferentTouchTargets() = dropAcrossBoundary(true)

    private fun dropAcrossBoundary(touch: Boolean) = runDesktopComposeUiTest(width = 240, height = 460) {
        val library = SidebarGroup("lib", "Library", listOf(second))
        val start = SidebarLayout(listOf(group.copy(pins = listOf(first)), library))
        val layout = mount(start)
        fun center(tag: String) = onNodeWithTag("sidebar-$tag").fetchSemanticsNode().boundsInRoot.center
        val from = center("pin:b")
        val inside = center("pin:a") + Offset(0f, 14f)
        val outside = center("gap:group:group")
        val root = onRoot()
        if (touch) {
            root.performTouchInput { down(from) }
            mainClock.advanceTimeBy(650)
            root.performTouchInput { moveTo(inside) }
        } else root.performMouseInput { moveTo(from); press(); moveTo(inside) }
        onNodeWithTag("sidebar-destination").assertTextEquals("Discover")
        val firstLine = center("insertion")
        if (touch) root.performTouchInput { moveTo(outside) } else root.performMouseInput { moveTo(outside) }
        onNodeWithTag("sidebar-destination").assertTextEquals("组外")
        assertTrue(center("insertion").y > firstLine.y)
        assertEquals(from, center("pin:b"))
        runOnIdle { assertEquals(start, layout.value) }
        if (touch) root.performTouchInput { up() } else root.performMouseInput { release() }
        runOnIdle {
            assertEquals(listOf("group:group", "pin:b", "group:lib"), layout.value.topLevel.map { it.key })
        }
        onNodeWithTag("sidebar-group:group").performClick()
        onNodeWithTag("sidebar-pin:a").assertDoesNotExist()
        onNodeWithTag("sidebar-pin:b").assertIsDisplayed()
        val saved = Json.decodeFromString<SidebarLayout>(Json.encodeToString(layout.value))
        assertTrue(saved.groups.first().collapsed)
        assertEquals(layout.value.topLevel, saved.topLevel)
        dragBetween("sidebar-pin:b", "sidebar-group:group")
        onNodeWithTag("sidebar-pin:a").assertIsDisplayed()
        runOnIdle {
            assertEquals(listOf(second, first), layout.value.groups.first().pins)
            assertTrue(layout.value.ungrouped.isEmpty())
        }
    }

    @Test fun releasingMovesTheFloatingCellAndFadesItsOriginalRatherThanShowingTwoMovingRows() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            val layout = mount()
            val root = onRoot()
            fun center(tag: String) = onNodeWithTag("sidebar-$tag").fetchSemanticsNode().boundsInRoot.center
            val from = center("pin:b")
            val target = center("pin:a")
            val point = target + Offset(24f, -14f)
            mainClock.autoAdvance = false
            root.performMouseInput { moveTo(from); press(); moveTo(point) }
            mainClock.advanceTimeByFrame()
            val held = center("ghost")
            assertEquals(from, center("pin:b"))
            assertEquals(point.y, held.y, 1f)
            root.performMouseInput { release() }
            mainClock.advanceTimeBy(64)
            val moving = center("ghost")
            assertTrue(moving.y > held.y && moving.y < target.y, "$held -> $moving -> $target")
            onNodeWithTag("sidebar-insertion").assertDoesNotExist()
            mainClock.advanceTimeBy(176)
            assertEquals(target.y, center("ghost").y, 1f)
            mainClock.advanceTimeBy(96)
            onNodeWithTag("sidebar-ghost").assertDoesNotExist()
            mainClock.autoAdvance = true
            assertEquals(target, center("pin:b"))
            runOnIdle { assertEquals(listOf(second, first), layout.value.groups.single().pins) }
        }

    @Test fun theDragSourceStaysVisibleAndLandingDoesNotFlashBlack() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            val layout = mutableStateOf(initial)
            val surface = Color(0xff2b2321)
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme(colorScheme = darkColorScheme(surfaceContainerHighest = Color(0xff40332f))) {
                        NavSidebar(layout.value, { layout.value = it }, listOf(home), { _, _ -> }, { _, _ -> }, {},
                            Modifier.fillMaxSize().background(surface), resolve = { Page })
                    }
                }
            }
            val root = onRoot()
            val from = onNodeWithTag("sidebar-pin:b").fetchSemanticsNode().boundsInRoot.center
            val to = onNodeWithTag("sidebar-pin:a").fetchSemanticsNode().boundsInRoot.center
            // Sample empty space to the right of the text, away from the insertion line.
            fun sample(point: Offset) = root.captureToImage().toPixelMap()[166, point.y.toInt()].red
            mainClock.autoAdvance = false
            root.performMouseInput { moveTo(from); press(); moveTo(to + Offset(0f, -8f)) }
            mainClock.advanceTimeBy(80)
            assertTrue(sample(from) in (surface.red * 0.7f)..(surface.red * 0.93f))
            assertTrue(sample(to) > surface.red)
            root.performMouseInput { release() }
            mainClock.advanceTimeBy(224)
            repeat(4) {
                assertEquals(surface.red, sample(to), 0.015f)
                mainClock.advanceTimeByFrame()
            }
            mainClock.autoAdvance = true
            onNodeWithTag("sidebar-ghost").assertDoesNotExist()
        }

    @Test fun landingShadowStaysOutsideTheFadingRowInDarkTheme() = checkLandingShadow(dark = true)

    @Test fun landingShadowStaysOutsideTheFadingRowInLightTheme() = checkLandingShadow(dark = false)

    private fun checkLandingShadow(dark: Boolean) = runDesktopComposeUiTest(width = 360, height = 100) {
        val surface = if (dark) Color(0xff25282c) else Color(0xfff4f5f7)
        val row = SidebarItem.Pin(first, null, SidebarRowInfo("A", null, "Album"))
        val lift = mutableStateOf(1f)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1.5f)) {
                MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                    SidebarCell(row, SidebarSelection.None, Modifier.background(surface), lift = lift.value)
                }
            }
        }
        // A 240 x 50 dp row at 150% scale. Sample inside all four edges, clear of the
        // 1 dp stroke, text and corners. The translucent fill must be uniform throughout.
        var previousShadow = 1f
        for (step in 20 downTo 0) {
            runOnIdle { lift.value = step / 20f }
            val pixels = onRoot().captureToImage().toPixelMap()
            val center = pixels[260, 40].red
            for ((x, y) in listOf(19 to 40, 340 to 40, 260 to 8, 260 to 63)) {
                assertEquals(center, pixels[x, y].red, 2f / 255, "lift=${lift.value} at ($x, $y)")
            }
            val shadow = surface.red - pixels[13, 40].red
            if (step == 20) assertTrue(shadow > 0f, "Missing exterior shadow")
            assertTrue(shadow <= previousShadow + 1f / 255, "Shadow darkened on landing at lift=${lift.value}")
            previousShadow = shadow
            if (step == 0) {
                assertEquals(0f, shadow, 1f / 255)
                assertEquals(surface.red, center, 1f / 255)
            }
        }
    }

    @Test fun anotherDragCanInterruptLandingAndReturnTheRowToItsGroup() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            val layout = mount()
            val root = onRoot()
            fun point(tag: String) = onNodeWithTag("sidebar-$tag").fetchSemanticsNode().boundsInRoot.center
            val origin = point("pin:a")
            val outside = point("gap:group:group")
            mainClock.autoAdvance = false
            root.performMouseInput { moveTo(origin); press(); moveTo(outside); release() }
            mainClock.advanceTimeBy(112)
            onNodeWithTag("sidebar-ghost").assertExists()
            val from = point("pin:a")
            val header = point("group:group")
            root.performMouseInput { moveTo(from); press(); moveTo(header) }
            mainClock.advanceTimeBy(48)
            onAllNodesWithTag("sidebar-ghost").assertCountEquals(1)
            onNodeWithTag("sidebar-destination").assertTextEquals("Discover")
            root.performMouseInput { release() }
            mainClock.autoAdvance = true
            onNodeWithTag("sidebar-ghost").assertDoesNotExist()
            runOnIdle {
                assertEquals(listOf(first, second), layout.value.groups.single().pins)
                assertTrue(layout.value.ungrouped.isEmpty())
            }
        }

    @Test fun sameTitleMusicDetailsHaveDifferentSubtitlesAndArtistIsNotAnArgument() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            val name = "Hot Air Balloon"
            val song = ScreenWrapper(Page, mutableMapOf("mediaId" to "s", "song" to LAudio(title = name, subtitle = "Owl City")), "/song/detail")
            val album = ScreenWrapper(Page, mutableMapOf("albumId" to "a", "album" to LAlbum(title = name, subtitle = "Owl City")), "/pages/albums/detail")
            val artist = ScreenWrapper(Page, mutableMapOf("artistId" to "id", "sidebarTitle" to "Owl City"), "/pages/artists/detail")
            val layout = mutableStateOf(SidebarLayout(emptyList()))
            setContent {
                NavSidebar(layout.value, { layout.value = it }, listOf(home, artist, album, song),
                    { _, _ -> }, { _, _ -> }, {}, Modifier.fillMaxSize(), resolve = { Page })
            }
            onNodeWithText("歌曲 · Owl City").assertIsDisplayed()
            onNodeWithText("专辑 · Owl City").assertIsDisplayed()
            onNodeWithText("歌手").assertIsDisplayed()
            dragBetween("sidebar-visit:2", "sidebar-gap:empty")
            val pin = Json.decodeFromString<SidebarLayout>(Json.encodeToString(layout.value)).ungrouped.single()
            assertEquals("Owl City", pin.artist)
            assertEquals(mapOf("albumId" to "a"), pin.route.strings)
            assertEquals(pin.route, ScreenWrapper(Page, mutableMapOf("albumId" to "a", "sidebarArtist" to "Owl City"), pin.route.path).sidebarRoute())
            onAllNodesWithText("专辑 · Owl City").assertCountEquals(2)
        }
}
