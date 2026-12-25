package com.lalilu.lmusic.screen

import androidx.navigation3.runtime.NavBackStack
import com.lalilu.krouter.KRouter
import com.lalilu.lmusic.kRouterInjectMap
import com.lalilu.navigation.DefaultHandler
import com.lalilu.navigation.DefaultInterceptorForTabScreen
import com.lalilu.navigation.NavIntent
import com.lalilu.navigation.Screen
import com.lalilu.navigation.ScreenWrapper
import kotlin.test.*

/** See docs/ui/sidebar-navigation.md for the rules behind each transition. */
class SidebarNavigationTest {
    private val songs = SidebarPin("songs", SidebarRoute("/pages/songs"))
    private val spring = SidebarRoute("/song/detail", mapOf("mediaId" to "spring"))
    private val sunny = SidebarRoute("/song/detail", mapOf("mediaId" to "sunny"))
    private val home = SidebarRoute("/home")

    @BeforeTest
    fun registerRoutes() {
        KRouter.init(kRouterInjectMap()::getMap)
    }

    private fun SidebarRoute.visit() = assertNotNull(open(), path)
    private fun stack(vararg entries: Screen) = NavBackStack<Screen>(home.visit(), *entries)

    @Test
    fun newPinsProtectHomeAndOnlyReplaceTheTop() {
        val history = stack()
        val root = history.first()
        val homePin = SidebarPin("home", home)
        assertEquals(SidebarRule.PIN_CURRENT, history.openPin(homePin))
        assertEquals(SidebarRule.PIN_FROM_HOME, history.openPin(songs))
        val list = history.last()
        assertEquals(songs.route, list.sidebarRoute())
        history.add(spring.visit())
        assertEquals(SidebarRule.PIN_REPLACE, history.openPin(SidebarPin("sunny", sunny)))
        assertEquals(3, history.size)
        assertSame(root, history.first())
        assertSame(list, history[1])
        assertEquals(sunny, history.last().sidebarRoute())
        val before = history.toList()
        val missing = SidebarPin("missing", SidebarRoute("/missing/sidebar-test"))
        assertEquals(SidebarRule.PIN_UNRESOLVED, history.openPin(missing))
        assertEquals(before, history.toList())
        assertEquals(SidebarRule.PIN_HOME, history.openPin(homePin))
        assertSame(root, history.single())
    }

    @Test
    fun pinnedListReturnsToOriginalFromOneOrMoreLevelsDeep() {
        val list = songs.route.visit()
        val detail = spring.visit()
        val history = stack(list, detail, SidebarRoute("/pages/artists/detail", mapOf("artistId" to "a")).visit())
        val root = history.first()
        assertEquals(SidebarRule.PIN_RETURN, history.openPin(songs))
        assertEquals(2, history.size)
        assertSame(list, history.last())
        history.add(detail)
        assertEquals(SidebarRule.PIN_RETURN, history.openPin(songs))
        assertEquals(2, history.size)
        assertSame(list, history.last())
        DefaultHandler.handle(history, NavIntent.Pop)
        assertSame(root, history.single())
    }

    @Test
    fun pinnedDetailReturnsToNearestMatchingIdAndIgnoresPresentation() {
        val older = spring.visit()
        val recent = assertNotNull(spring.open("春风十里", "鹿先森乐队"))
        val history = stack(older, songs.route.visit(), recent, sunny.visit())
        val pin = SidebarPin("another-pin", spring, "Renamed")
        assertEquals(SidebarRule.PIN_RETURN, history.openPin(pin))
        assertEquals(4, history.size)
        assertSame(older, history[1])
        assertSame(recent, history.last())
        assertEquals(SidebarRule.PIN_CURRENT, history.openPin(pin))
        assertSame(recent, history.last())
    }

    @Test
    fun filteredListsAndOrderedArgumentsRemainDistinct() {
        val filtered = songs.route.copy(strings = mapOf("keyword" to "Spring"))
        val ordered = songs.route.copy(lists = mapOf("mediaIds" to listOf("a", "b")))
        val reversed = ordered.copy(lists = mapOf("mediaIds" to listOf("b", "a")))
        val list = songs.route.visit()
        val history = stack(list, filtered.visit(), ordered.visit(), reversed.visit())
        history.openPin(songs.copy(route = ordered))
        assertEquals(4, history.size)
        assertEquals(ordered, history.last().sidebarRoute())
        history.openPin(songs.copy(route = filtered))
        assertEquals(3, history.size)
        assertEquals(filtered, history.last().sidebarRoute())
        history.openPin(songs)
        assertEquals(2, history.size)
        assertSame(list, history.last())
    }

    @Test
    fun closingBetweenIdenticalListsKeepsTheCurrentInstance() {
        val current = songs.route.visit()
        val detail = spring.visit()
        val history = stack(songs.route.visit(), detail, current)
        val root = history.first()
        assertEquals(SidebarRule.VISIT_MERGE, history.closeVisit(2, detail))
        assertEquals(2, history.size)
        assertSame(current, history.last())
        DefaultHandler.handle(history, NavIntent.Pop)
        assertSame(root, history.single())
    }

    @Test
    fun closingOnlyMergesTheNewNeighbors() {
        val old = spring.visit()
        val middle = songs.route.visit()
        val recent = assertNotNull(spring.open("春风十里"))
        val top = sunny.visit()
        val first = songs.route.visit()
        val second = songs.route.visit()
        val history = stack(first, second, old, middle, recent, top)
        assertEquals(SidebarRule.VISIT_MERGE, history.closeVisit(4, middle))
        assertEquals(5, history.size)
        assertSame(first, history[1])
        assertSame(second, history[2])
        assertSame(recent, history[3])
        assertSame(top, history[4])
    }

    @Test
    fun closingDoesNotMergeDifferentSongsOrUnknownDestinations() {
        val first = spring.visit()
        val middle = songs.route.visit()
        val last = sunny.visit()
        val unknown = ScreenWrapper(first)
        val history = stack(first, middle, last, unknown, middle, unknown)
        assertEquals(SidebarRule.VISIT_CLOSE, history.closeVisit(5, middle))
        assertEquals(SidebarRule.VISIT_CLOSE, history.closeVisit(2, middle))
        assertEquals(listOf(first, last, unknown, unknown), history.drop(1))
    }

    @Test
    fun temporaryClickTargetsTheExactVisitEvenWhenAnotherMatches() {
        val first = spring.visit()
        val last = spring.visit()
        val history = stack(first, songs.route.visit(), last)
        assertEquals(SidebarRule.VISIT_CURRENT, history.returnToVisit(3, last))
        assertSame(last, history.last())
        assertEquals(SidebarRule.VISIT_RETURN, history.returnToVisit(1, first))
        assertEquals(2, history.size)
        assertSame(first, history.last())
    }

    @Test
    fun staleVisitsAndRootCloseAreIgnored() {
        val detail = spring.visit()
        val history = stack(detail, songs.route.visit())
        val before = history.toList()
        val otherVisit = spring.visit()
        assertEquals(SidebarRule.VISIT_IGNORED, history.returnToVisit(1, otherVisit))
        assertEquals(SidebarRule.VISIT_IGNORED, history.closeVisit(1, otherVisit))
        assertEquals(SidebarRule.VISIT_IGNORED, history.closeVisit(3, detail))
        assertEquals(SidebarRule.VISIT_IGNORED, history.closeVisit(0, history.first()))
        assertEquals(before, history.toList())
    }

    @Test
    fun duplicateHomeNeverReplacesTheOriginalRoot() {
        val list = songs.route.visit()
        val history = stack(list, home.visit())
        val root = history.first()
        assertEquals(SidebarRule.VISIT_MERGE, history.closeVisit(1, list))
        assertSame(root, history.single())
        history.add(list)
        history.add(home.visit())
        assertEquals(SidebarRule.PIN_HOME, history.openPin(SidebarPin("home", home)))
        assertSame(root, history.single())
    }

    @Test
    fun ordinaryPushStillKeepsHistory() {
        val first = songs.route.visit()
        val history = stack(first, spring.visit())
        val latest = songs.route.visit()
        DefaultHandler.handle(history, NavIntent.Push(latest))
        assertEquals(4, history.size)
        assertSame(latest, history.last())
        assertSame(first, history[1])
    }

    @Test
    fun openingPinsPreservesTheHomeRootAndReusesItWhenReturningHome() {
        val root = home.visit()
        val stack = NavBackStack<Screen>(root)
        val albums = SidebarPin("albums", SidebarRoute("/pages/albums"))
        stack.openPin(albums)
        val firstVisit = stack.last()
        assertEquals(listOf(root, firstVisit), stack.toList())
        assertEquals(albums.route, firstVisit.sidebarRoute())
        stack.openPin(albums)
        assertSame(firstVisit, stack.last())

        DefaultHandler.handle(stack, NavIntent.Pop)
        assertSame(root, stack.single())
        stack.openPin(albums)
        val albumsVisit = stack.last()
        stack.add(spring.visit())
        val artists = SidebarPin("artists", SidebarRoute("/pages/artists"))
        stack.openPin(artists)
        assertEquals(listOf(root, albumsVisit), stack.dropLast(1))
        assertEquals(artists.route, stack.last().sidebarRoute())
        stack.openPin(SidebarPin("missing", SidebarRoute("/missing/sidebar-test")))
        assertEquals(artists.route, stack.last().sidebarRoute())

        val homePin = SidebarPin("my-home", SidebarRoute("/home"), "首页")
        stack.openPin(homePin)
        stack.openPin(homePin)
        DefaultHandler.handle(stack, NavIntent.Pop)
        assertSame(root, stack.single())
    }

    @Test
    fun returningToHomeAsATabKeepsTheOriginalEntryEvenWithDifferentMetadata() {
        val root = assertIs<ScreenWrapper>(home.visit())
        val stack = NavBackStack<Screen>(root, spring.visit())
        val jump = NavIntent.Jump(root.copy(metadata = mutableMapOf("singleInstance" to true)))
        DefaultHandler.handle(stack, DefaultInterceptorForTabScreen.intercept(stack, jump))
        assertSame(root, stack.single())
    }

    @Test
    fun duplicateVisitsCloseIndependentlyAndTheRootSurvives() {
        val root = home.visit()
        val detail = assertIs<ScreenWrapper>(spring.visit())
        val duplicate = detail.copy()
        val stack = mutableListOf<Screen>(root, detail, duplicate)
        stack.closeVisit(1, duplicate)
        assertEquals(3, stack.size)
        stack.returnToVisit(1, duplicate)
        assertEquals(3, stack.size)
        stack.returnToVisit(1, detail)
        assertSame(detail, stack.last())
        stack.closeVisit(1, duplicate)
        stack.closeVisit(0, root)
        assertEquals(listOf<Screen>(root, detail), stack.toList())
        stack.returnToVisit(0, root)
        assertEquals(listOf<Screen>(root), stack.toList())
        stack.returnToVisit(0, root)
        assertSame(root, stack.single())
    }
}
