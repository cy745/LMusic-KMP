package com.lalilu.lmusic.screen

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.lalilu.RemixIcon
import com.lalilu.lhome.screen.HomeScreen
import com.lalilu.navigation.Screen
import com.lalilu.navigation.ScreenInfo
import com.lalilu.navigation.ScreenInfoFactory
import com.lalilu.navigation.ScreenWrapper
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class SidebarGridTest {
    private object Page : Screen { @Composable override fun Content() = Unit }

    private val pins = listOf("a", "b", "c", "d").map { SidebarPin(it, SidebarRoute("/$it"), it.uppercase()) }
    private val grid = SidebarGroup("g", "收藏", pins, grid = true)
    private val home = ScreenWrapper(HomeScreen, route = "/home")
    private val detail = ScreenWrapper(Page, mutableMapOf("albumId" to "2", "sidebarTitle" to "Album Two"), "/pages/albums/detail")
    private val initial = SidebarLayout(listOf(grid))

    private fun ComposeUiTest.mount(
        start: SidebarLayout = initial,
        resolve: (SidebarRoute) -> Screen = { Page },
        backInput: NavigationEventInput? = null,
        open: (SidebarPin) -> Unit = { fail("Unexpected pin click") },
    ) =
        mutableStateOf(start).also { layout ->
            setContent {
                if (backInput != null) {
                    val dispatcher = checkNotNull(LocalNavigationEventDispatcherOwner.current).navigationEventDispatcher
                    DisposableEffect(dispatcher, backInput) {
                        dispatcher.addInput(backInput)
                        onDispose { dispatcher.removeInput(backInput) }
                    }
                }
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        NavSidebar(layout.value, { layout.value = it }, listOf(home, detail),
                            activate = { _, _ -> fail("Unexpected navigation") },
                            close = { _, _ -> fail("Unexpected close") },
                            open = open, modifier = Modifier.fillMaxSize(), resolve = resolve)
                    }
                }
            }
        }

    private fun ComposeUiTest.bounds(key: String) =
        onNodeWithTag("sidebar-$key").fetchSemanticsNode().boundsInRoot

    private fun ComposeUiTest.drag(touch: Boolean, from: Offset, to: Offset) {
        if (touch) {
            onRoot().performTouchInput { down(from) }
            mainClock.advanceTimeBy(650)
            onRoot().performTouchInput { moveTo(to) }
        } else onRoot().performMouseInput { moveTo(from); press(); moveTo(to) }
    }

    private fun ComposeUiTest.drop(touch: Boolean) {
        if (touch) onRoot().performTouchInput { up() } else onRoot().performMouseInput { release() }
    }

    @Test fun migrationPreservesListGroupsAndStoresLayoutIndependently() {
        val old = Json.decodeFromString<SidebarLayout>("""{"groups":[{"id":"g","title":"收藏","pins":[]}]}""")
        assertFalse(old.groups.single().grid)
        val two = old.copy(groups = old.groups + grid.copy(id = "other", grid = false))
        val changed = two.toggleGrid("g")
        assertEquals(listOf(true, false), changed.groups.map { it.grid })
        assertEquals(changed, Json.decodeFromString<SidebarLayout>(Json.encodeToString(changed)))
        assertEquals(two, changed.toggleGrid("g"))
    }

    @Test fun tileHitTestsAndSlotsUseTheSameGeometryAtFractionalScale() {
        for (scale in listOf(1f, 1.25f, 1.5f, 2f)) {
            val geometry = SidebarGridGeometry((240 * scale).toInt(), Density(scale))
            repeat(9) { index ->
                val rect = geometry.rect(index)
                val center = Offset(rect.center.x.toFloat(), rect.center.y.toFloat())
                assertEquals(index, geometry.hit(center, 9))
                assertEquals(index, geometry.slot(center, 9))
                assertNull(geometry.hit(Offset(rect.right + 1f, center.y), 9))
            }
            assertEquals(9, geometry.slot(Offset(500f, 500f), 9))
        }
    }

    @Test fun emptyAreaAddsOnlyHomeWithoutMovingDividerOrNavigating() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            val layout = mount(SidebarLayout(emptyList()))
            val top = bounds("divider").top
            assertEquals(176f, top)
            onNodeWithText("添加首页").performClick()
            onNodeWithTag("sidebar-add-home").assertDoesNotExist()
            assertEquals("/home", runOnIdle { layout.value.ungrouped.single().route.path })
            assertEquals(top, bounds("divider").top)
            runOnIdle { layout.value = SidebarLayout(emptyList(), pins) }
            assertEquals(top, bounds("divider").top)
            runOnIdle { layout.value = SidebarLayout(emptyList(), pins + SidebarPin("e", SidebarRoute("/e"))) }
            assertEquals(top + 44f, bounds("divider").top)
        }

    @Test fun groupMenuSwitchesBetweenListAndGridWithoutChangingPins() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            val layout = mount(initial.toggleGrid("g"))
            fun toggle(text: String) {
                onNodeWithTag("sidebar-group:g").performMouseInput { click(button = MouseButton.Secondary) }
                onNodeWithText(text).performClick()
            }
            toggle("切换为网格布局")
            assertEquals(initial, runOnIdle { layout.value })
            val first = bounds("pin:a")
            assertEquals(16f, first.left)
            assertEquals(49f, first.width)
            assertEquals(4f, bounds("pin:b").left - first.right)
            assertEquals(40f, first.top)
            toggle("切换为列表布局")
            onNodeWithTag("sidebar-grid:g").assertDoesNotExist()
            assertEquals(initial.toggleGrid("g"), runOnIdle { layout.value })
        }

    @Test fun mouseCopiesVisitAndWrapsLastTile() = copyAndWrap(false)
    @Test fun touchCopiesVisitAndWrapsLastTile() = copyAndWrap(true)

    private fun copyAndWrap(touch: Boolean) = runDesktopComposeUiTest(width = 240, height = 460) {
        val layout = mount()
        val second = bounds("pin:b")
        val last = bounds("pin:d")
        val visit = bounds("visit:1")
        mainClock.autoAdvance = false
        drag(touch, visit.center, second.center)
        mainClock.advanceTimeBy(80)
        val moving = bounds("pin:d")
        assertTrue(moving.left > 16f && moving.left < last.left)
        assertTrue(moving.top > last.top && moving.top < last.bottom + 4f)
        assertTrue(bounds("ghost").width in (second.width + 1f)..<visit.width)
        mainClock.autoAdvance = true
        mainClock.advanceTimeBy(240)
        assertEquals(second, bounds("slot"))
        assertEquals(second.size, bounds("ghost").size)
        onNodeWithTag("sidebar-insertion").assertDoesNotExist()
        assertEquals(16f, bounds("pin:d").left)
        assertEquals(last.bottom + 4f, bounds("pin:d").top)
        assertEquals(initial, runOnIdle { layout.value })
        drop(touch)
        onNodeWithTag("sidebar-ghost").assertDoesNotExist()
        onNodeWithTag("sidebar-visit:1").assertIsDisplayed()
        val updated = runOnIdle { layout.value.groups.single().pins }
        assertEquals(pins.map { it.route }.toMutableList().apply { add(1, detail.sidebarRoute()!!) }, updated.map { it.route })
        assertEquals(second, bounds(updated[1].key))
    }

    @Test fun mouseReordersGridAndMovesToList() = reorderAndLeave(false)
    @Test fun touchReordersGridAndMovesToList() = reorderAndLeave(true)

    @Test fun landingTileDoesNotInterceptMouseClicksOnItsNeighbours() = clickDuringLanding(touch = false)
    @Test fun landingTileDoesNotInterceptTapsOnItsNeighbours() = clickDuringLanding(touch = true)

    private fun clickDuringLanding(touch: Boolean) =
        runDesktopComposeUiTest(width = 240, height = 460) {
            val opened = mutableListOf<String>()
            mount(open = { opened.add(it.id) })
            val first = bounds("pin:a")
            val last = bounds("pin:d")
            drag(touch, first.center, last.center)
            mainClock.advanceTimeBy(240)
            val neighbour = bounds("pin:b")
            mainClock.autoAdvance = false
            drop(touch)
            mainClock.advanceTimeBy(32)
            onNodeWithTag("sidebar-ghost").assertExists()
            val list = onNodeWithTag("sidebar-list")
            if (touch) list.performTouchInput { click(neighbour.center) }
            else list.performMouseInput { click(neighbour.center) }
            mainClock.advanceTimeBy(32)
            assertEquals(listOf("b"), runOnIdle { opened.toList() })
            assertEquals(last, bounds("pin:a"))
        }

    private fun reorderAndLeave(touch: Boolean) = runDesktopComposeUiTest(width = 240, height = 460) {
        val list = SidebarGroup("l", "常用", listOf(SidebarPin("e", SidebarRoute("/e"), "E")))
        val layout = mount(SidebarLayout(listOf(grid, list)))
        val first = bounds("pin:a")
        val last = bounds("pin:d")
        drag(touch, first.center, last.center)
        assertEquals(last, bounds("slot"))
        assertEquals(first, bounds("pin:b"))
        assertEquals(pins, runOnIdle { layout.value.groups.first().pins })
        drop(touch)
        onNodeWithTag("sidebar-ghost").assertDoesNotExist()
        assertEquals(listOf("b", "c", "d", "a"), runOnIdle { layout.value.groups.first().pins.map { it.id } })
        assertEquals(last, bounds("pin:a"))
        val end = bounds("pin:e")
        drag(touch, last.center, Offset(end.center.x, end.bottom - 6f))
        mainClock.advanceTimeBy(240)
        onNodeWithTag("sidebar-slot").assertDoesNotExist()
        onNodeWithTag("sidebar-insertion").assertExists()
        assertTrue(bounds("ghost").width > 180f)
        drop(touch)
        onNodeWithTag("sidebar-ghost").assertDoesNotExist()
        assertEquals(listOf("e", "a"), runOnIdle { layout.value.groups.last().pins.map { it.id } })
        assertEquals(3, runOnIdle { layout.value.groups.first().pins.size })
    }

    @Test fun mousePreviewsCollapsedGridAndCanCancel() = crossGrid(false)
    @Test fun touchPreviewsCollapsedGridAndCanCancel() = crossGrid(true)

    private fun crossGrid(touch: Boolean) = runDesktopComposeUiTest(width = 240, height = 460) {
        val other = SidebarGroup("other", "常用", listOf(SidebarPin("x", SidebarRoute("/x"))),
            collapsed = true, grid = true)
        val original = SidebarLayout(listOf(grid, other))
        val layout = mount(original)
        val from = bounds("pin:b").center
        val header = Offset(from.x, bounds(other.key).center.y)
        drag(touch, from, header)
        assertEquals(from.x, bounds("slot").center.x)
        assertEquals(original, runOnIdle { layout.value })
        val outside = Offset(260f, header.y)
        if (touch) onRoot().performTouchInput { moveTo(outside) }
        else onRoot().performMouseInput { moveTo(outside) }
        drop(touch)
        onNodeWithTag("sidebar-slot").assertDoesNotExist()
        onNodeWithTag("sidebar-pin:x").assertDoesNotExist()
        assertEquals(original, runOnIdle { layout.value })

        drag(touch, from, header)
        val destination = bounds("slot")
        drop(touch)
        onNodeWithTag("sidebar-ghost").assertDoesNotExist()
        val groups = runOnIdle { layout.value.groups }
        assertEquals(listOf("a", "c", "d"), groups.first().pins.map { it.id })
        assertEquals(listOf("x", "b"), groups.last().pins.map { it.id })
        assertFalse(groups.last().collapsed)
        assertEquals(destination, bounds("pin:b"))
    }

    @Test fun tooltipFollowsMouseAcrossTheTileAndFlipsAtTheWindowEdge() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            mount()
            fun tooltip() = onNodeWithTag("sidebar-tooltip").fetchSemanticsNode().boundsInWindow
            val first = bounds("pin:a").topLeft + Offset(9f, 8f)
            onNodeWithTag("sidebar-list").performMouseInput { moveTo(first) }
            mainClock.advanceTimeBy(500)
            val offset = Offset(8f, 16f)
            assertEquals(first + offset, tooltip().topLeft)

            val moved = first + Offset(20f, 13f)
            onNodeWithTag("sidebar-list").performMouseInput { moveTo(moved) }
            assertEquals(moved + offset, tooltip().topLeft)

            val last = bounds("pin:d").topRight + Offset(-5f, 13f)
            onNodeWithTag("sidebar-list").performMouseInput { moveTo(last) }
            mainClock.advanceTimeBy(500)
            assertEquals(last + Offset(-8f, 16f), tooltip().topRight)
            onNodeWithTag("sidebar-list").performMouseInput { moveTo(Offset(10f, 160f)) }
            onNodeWithTag("sidebar-tooltip").assertDoesNotExist()
        }

    @Test fun consecutiveRightClicksOpenAtEachPointerAndOnlyTheLatestMenuCanAct() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            val layout = mount()
            val list = onNodeWithTag("sidebar-list")
            val first = bounds("pin:d").topLeft + Offset(36f, 29f)
            val second = bounds("pin:a").topLeft + Offset(7f, 10f)
            fun menu() = onNodeWithTag("app-context-menu").fetchSemanticsNode().boundsInWindow
            list.performMouseInput { click(first, button = MouseButton.Secondary) }
            val old = menu()
            assertEquals(first, old.topRight)
            onNode(hasText("D") and hasAnyAncestor(hasTestTag("app-context-menu"))).assertIsDisplayed()

            mainClock.autoAdvance = false
            list.performMouseInput { moveTo(second); press(MouseButton.Secondary) }
            mainClock.advanceTimeBy(64)
            assertEquals(second, menu().topLeft)
            onNode(hasText("A") and hasAnyAncestor(hasTestTag("app-context-menu"))).assertIsDisplayed()
            onNode(hasText("D") and hasAnyAncestor(hasTestTag("app-context-menu"))).assertDoesNotExist()
            val exiting = onNodeWithTag("app-context-menu-exiting")
            assertEquals(old, exiting.fetchSemanticsNode().boundsInWindow)
            // The test host is transparent. Sample the two non-overlapping strips below the tiles.
            val frame = captureToImage().toPixelMap()
            val y = (old.top + 44).toInt()
            val outgoing = frame[old.right.toInt() - 12, y]
            val incoming = frame[menu().left.toInt() + 10, y]
            assertTrue(outgoing.alpha in 0.01f..0.99f, "old=$outgoing")
            assertTrue(incoming.alpha in 0.01f..0.99f, "new=$incoming")
            list.performMouseInput { release(MouseButton.Secondary) }
            onNodeWithText("取消固定").performClick()
            mainClock.advanceTimeBy(240)
            exiting.assertDoesNotExist()
            onNodeWithTag("app-context-menu").assertDoesNotExist()
            assertEquals(listOf("b", "c", "d"), runOnIdle { layout.value.groups.single().pins.map { it.id } })
        }

    @Test fun rapidRightClicksPassThroughFadingMenus() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            mount()
            val list = onNodeWithTag("sidebar-list")
            fun clickAt(point: Offset) = list.performMouseInput { click(point, button = MouseButton.Secondary) }
            val a = bounds("pin:a").topLeft + Offset(6f, 5f)
            val d = bounds("pin:d").topLeft + Offset(37f, 40f)
            val b = bounds("pin:b").topLeft + Offset(11f, 12f)
            clickAt(a)
            val first = onNodeWithTag("app-context-menu").fetchSemanticsNode().boundsInWindow
            assertTrue(first.contains(b))
            mainClock.autoAdvance = false
            list.performMouseInput {
                moveTo(d)
                press(MouseButton.Secondary)
                release(MouseButton.Secondary)
            }
            mainClock.advanceTimeBy(48)
            onNodeWithTag("app-context-menu-exiting").assertExists()
            clickAt(b)
            mainClock.advanceTimeBy(200)
            onNodeWithTag("app-context-menu-exiting").assertDoesNotExist()
            assertEquals(b, onNodeWithTag("app-context-menu").fetchSemanticsNode().boundsInWindow.topLeft)
            onNode(hasText("B") and hasAnyAncestor(hasTestTag("app-context-menu"))).assertIsDisplayed()
            list.performMouseInput { moveTo(Offset(7f, 420f)); press() }
            mainClock.advanceTimeBy(48)
            onNodeWithTag("app-context-menu-exiting").assertExists()
            list.performMouseInput { release() }
            onNodeWithTag("app-context-menu").assertDoesNotExist()
            mainClock.advanceTimeBy(160)
            onNodeWithTag("app-context-menu-exiting").assertDoesNotExist()
        }

    @Test fun reopeningSameTileUsesNewPointerAndBackDismisses() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            val input = object : NavigationEventInput() {
                fun back() {
                    dispatchOnBackStarted(NavigationEvent())
                    dispatchOnBackCompleted()
                }
            }
            mount(backInput = input)
            val tile = bounds("pin:a").topLeft
            val list = onNodeWithTag("sidebar-list")
            val menu = onNodeWithTag("app-context-menu")
            for (point in listOf(tile + Offset(32f, 24f), tile + Offset(7f, 8f))) {
                list.performMouseInput { click(point, button = MouseButton.Secondary) }
                assertEquals(point, menu.fetchSemanticsNode().boundsInWindow.topLeft)
            }
            runOnIdle { input.back() }
            menu.assertDoesNotExist()
            onNodeWithTag("app-context-menu-exiting").assertDoesNotExist()
        }

    @Test fun listContextMenuUsesTheSameInsetOnAllSides() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            mount(initial.toggleGrid("g"))
            onNodeWithTag("sidebar-pin:a").performMouseInput { click(button = MouseButton.Secondary) }
            val menu = onNodeWithTag("app-context-menu").fetchSemanticsNode().boundsInRoot
            val first = onNodeWithText("移到分组外").fetchSemanticsNode().boundsInRoot
            val last = onNodeWithText("取消固定").fetchSemanticsNode().boundsInRoot
            assertEquals(Offset(4f, 4f), first.topLeft - menu.topLeft)
            assertEquals(Offset(4f, 4f), menu.bottomRight - last.bottomRight)
            onNodeWithTag("sidebar-list").performMouseInput { click(Offset(7f, 420f)) }
            onNodeWithTag("app-context-menu").assertDoesNotExist()
        }

    @Test fun mouseShowsTooltipAndFullContextMenuHeader() = describeTile(false)
    @Test fun longPressShowsFullContextMenuHeader() = describeTile(true)

    private fun describeTile(touch: Boolean) = runDesktopComposeUiTest(width = 240, height = 460) {
        val title = "Silent Siren Selection"
        val pin = SidebarPin("album", SidebarRoute("/pages/albums/detail"), title, "SILENT SIREN")
        mount(SidebarLayout(listOf(grid.copy(pins = listOf(pin)))))
        val tile = onNodeWithTag("sidebar-pin:album")
        onNodeWithText(title).assertDoesNotExist()
        if (touch) {
            tile.performTouchInput { longClick() }
        } else {
            tile.performMouseInput { moveTo(center) }
            mainClock.advanceTimeBy(500)
            onNodeWithTag("sidebar-tooltip").assertExists()
            onNodeWithText(title).assertIsDisplayed()
            tile.performMouseInput { click(button = MouseButton.Secondary) }
        }
        onNodeWithTag("sidebar-tooltip").assertDoesNotExist()
        onNodeWithText(title).assertIsDisplayed()
        onNodeWithText("专辑 · SILENT SIREN").assertIsDisplayed()
        onNodeWithText("取消固定").assertIsDisplayed()
        val menu = onNodeWithTag("app-context-menu").fetchSemanticsNode().boundsInRoot
        val header = onNodeWithText(title).fetchSemanticsNode().boundsInRoot
        val last = onNodeWithText("取消固定").fetchSemanticsNode().boundsInRoot
        assertEquals(Offset(12f, 8f), header.topLeft - menu.topLeft)
        assertEquals(Offset(4f, 4f), menu.bottomRight - last.bottomRight)
        assertEquals(if (touch) 48f else 32f, last.height)
    }

    @Test fun movingPinPastGridKeepsOtherCoverSubscriptions() = checkCoverSubscriptions(unpin = false)
    @Test fun unpinningAboveGridKeepsOtherCoverSubscriptions() = checkCoverSubscriptions(unpin = true)

    private class CoverPage(val path: String, val subscriptions: MutableMap<String, Int>) : Screen, ScreenInfoFactory {
        @Composable override fun Content() = Unit
        @Composable override fun provideScreenInfo() = ScreenInfo({ path }, RemixIcon.Media.discLine)
        override fun provideScreenCover() = flow {
            subscriptions[path] = subscriptions.getOrDefault(path, 0) + 1
            emit(null)
        }
    }

    private fun checkCoverSubscriptions(unpin: Boolean) =
        runDesktopComposeUiTest(width = 240, height = 560) {
            val moving = SidebarPin("moving", SidebarRoute("/moving"), "Moving")
            val other = SidebarPin("other", SidebarRoute("/other"), "Other")
            val list = SidebarGroup("list", "常用", listOf(other))
            val start = SidebarLayout(listOf(grid, list), listOf(moving))
            val subscriptions = mutableMapOf<String, Int>()
            val layout = mount(start, resolve = { route ->
                if (route == moving.route) Page else CoverPage(route.path, subscriptions)
            })
            val expected = (pins + other).associate { it.route.path to 1 }
            runOnIdle { assertEquals(expected, subscriptions) }
            if (unpin) {
                onNodeWithTag("sidebar-pin:moving").performMouseInput { click(button = MouseButton.Secondary) }
                onNodeWithText("取消固定").performClick()
                runOnIdle { assertEquals(listOf(grid, list), layout.value.topLevel) }
            } else {
                drag(false, bounds(moving.key).center, bounds("gap:${grid.key}").center)
                drop(false)
                runOnIdle { assertEquals(listOf(grid, moving, list), layout.value.topLevel) }
            }
            runOnIdle { assertEquals(expected, subscriptions) }
        }

    @Test fun editingGridKeepsOtherCoverSubscriptions() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            val subscriptions = mutableMapOf<String, Int>()
            val layout = mount(resolve = { CoverPage(it.path, subscriptions) })
            val expected = pins.associate { it.route.path to 1 }
            runOnIdle { assertEquals(expected, subscriptions) }
            runOnIdle { layout.value = layout.value.insert(pins.last(), grid.id, pins.first().id) }
            runOnIdle { assertEquals(expected, subscriptions) }
            runOnIdle { layout.value = layout.value.withoutPin(pins.last().id) }
            runOnIdle { assertEquals(expected, subscriptions) }
        }

    @Test fun factoryCoverTransitionsFromLoadingToCenteredArtworkAndFallsBack() =
        runDesktopComposeUiTest(width = 240, height = 460) {
            // No replay: losing the subscription would leave a loaded tile on the spinner.
            val models = MutableSharedFlow<Any?>(extraBufferCapacity = 1)
            val page = object : Screen, ScreenInfoFactory {
                @Composable override fun Content() = Unit
                @Composable override fun provideScreenInfo() = ScreenInfo({ "Example" }, RemixIcon.Media.discLine)
                override fun provideScreenCover() = models
            }
            val above = pins[1]
            val start = SidebarLayout(listOf(grid.copy(pins = pins.take(1))), listOf(above))
            val layout = mount(start, resolve = { if (it == above.route) Page else page })
            val loading = onNodeWithTag("sidebar-loading", useUnmergedTree = true)
            val cover = onNodeWithTag("sidebar-cover", useUnmergedTree = true)
            loading.assertIsDisplayed()
            waitUntil { models.subscriptionCount.value == 1 }
            val bytes = ByteArrayOutputStream().apply {
                ImageIO.write(BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", this)
            }.toByteArray()
            models.tryEmit(bytes)
            waitUntil(timeoutMillis = 5000) { onAllNodesWithTag("sidebar-cover", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            loading.assertDoesNotExist()
            val image = cover.fetchSemanticsNode().boundsInRoot
            assertEquals(39f, image.width)
            assertEquals(bounds("pin:a").center, image.center)
            runOnIdle { layout.value = layout.value.withoutPin(above.id) }
            cover.assertIsDisplayed()
            loading.assertDoesNotExist()
            assertEquals(bounds("pin:a").center, cover.fetchSemanticsNode().boundsInRoot.center)
            // Unsupported image data must leave the page usable with its original icon.
            models.tryEmit(byteArrayOf(1, 2, 3))
            waitUntil(timeoutMillis = 5000) {
                onAllNodesWithTag("sidebar-cover", useUnmergedTree = true).fetchSemanticsNodes().isEmpty() &&
                    onAllNodesWithTag("sidebar-loading", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            }
            onNodeWithTag("sidebar-pin:a").assertIsDisplayed()
            models.tryEmit(null)
            waitForIdle()
            loading.assertDoesNotExist()
            cover.assertDoesNotExist()
        }
}
