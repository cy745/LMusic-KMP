package com.lalilu.lmusic.screen

import androidx.compose.runtime.Composable
import com.lalilu.krouter.KRouter
import com.lalilu.lalbum.screen.AlbumDetailScreen
import com.lalilu.lmusic.kRouterInjectMap
import com.lalilu.navigation.Screen
import com.lalilu.navigation.ScreenWrapper
import com.lalilu.navigation.actualScreen
import kotlinx.serialization.json.Json
import kotlin.test.*

class SidebarLayoutTest {
    private object Page : Screen {
        @Composable override fun Content() = Unit
    }

    private val first = SidebarPin("a", SidebarRoute("/a"), "A")
    private val second = SidebarPin("b", SidebarRoute("/b"), "B")
    private val group = SidebarGroup("group", "Discover", listOf(first, second))
    private val initial = SidebarLayout(listOf(group))

    @Test
    fun combiningStandalonePinsKeepsOrderAndRejectsInvalidTargets() {
        val third = SidebarPin("c", SidebarRoute("/c"), "C")
        val start = SidebarLayout(emptyList(), listOf(first, second, third))
        assertSame(start, start.combine(first, first.id))
        assertSame(start, start.combine(first, "missing"))
        assertSame(initial, initial.combine(third, first.id))
        val combined = start.combine(first, third.id)
        val created = combined.groups.single()
        assertEquals(listOf(second, created), combined.topLevel)
        assertEquals(listOf(third, first), created.pins)
        assertSame(combined, combined.combine(second, third.id))
    }

    @Test
    fun generatedGroupNamesRemainDistinctWhenTheNamePoolRunsOut() {
        var layout = SidebarLayout(emptyList())
        repeat(16) { i ->
            val target = SidebarPin("target-$i", SidebarRoute("/target-$i"))
            val other = SidebarPin("other-$i", SidebarRoute("/other-$i"))
            layout = layout.insertOutside(target, null).combine(other, target.id)
        }
        val names = layout.groups.map { it.title }
        assertEquals(16, names.toSet().size)
        assertTrue(names.none { it.isBlank() })
    }

    @Test
    fun reorderAndPersistencePreserveIdentityAndListArguments() {
        val playlist = ScreenWrapper(Page, mutableMapOf("mediaIds" to listOf("B", "A")), "/playlist/add")
        val bookmark = SidebarPin("copy", assertNotNull(playlist.sidebarRoute()))
        val layout = initial.insertOutside(bookmark, null).combine(first, bookmark.id)
            .let { it.insert(first, it.groups.last().id, bookmark.id) }
        val restored = Json.decodeFromString<SidebarLayout>(Json.encodeToString(layout))
        assertEquals(layout, restored)
        assertEquals(listOf(second), restored.groups.first().pins)
        assertEquals(listOf(first, bookmark), restored.groups.last().pins)
        assertEquals(listOf("B", "A"), restored.groups.last().pins.last().route.lists["mediaIds"])
        assertEquals(listOf(second, first), initial.insert(first, group.id, null).groups.single().pins)
    }

    @Test
    fun legacyBookmarksAndMixedEntriesKeepTheirOrderWhenGroupsMoveOrAreDeleted() {
        val old = Json.decodeFromString<SidebarLayout>(
            """{"groups":[{"id":"group","title":"Discover","pins":[]}],"ungrouped":[{"id":"a","route":{"path":"/a"}}]}"""
        )
        assertEquals(listOf("pin:a", "group:group"), old.topLevel.map { it.key })
        val mixed = old.copy(groups = old.groups + SidebarGroup("lib", "Library", listOf(first)), ungrouped = emptyList())
            .insertOutside(second, "group:lib")
        assertEquals(listOf("group:group", "pin:b", "group:lib"), mixed.topLevel.map { it.key })
        val moved = mixed.moveGroup("lib", "group:group")
        assertEquals(listOf("group:lib", "group:group", "pin:b"), moved.topLevel.map { it.key })
        val deleted = moved.removeEmptyGroup("group").removeEmptyGroup("lib")
        assertEquals(listOf("group:lib", "pin:b"), deleted.topLevel.map { it.key })
        assertEquals(deleted, Json.decodeFromString<SidebarLayout>(Json.encodeToString(deleted)))
    }

    @Test
    fun persistedAlbumPinReopensTheSameAlbumThroughTheAppRouter() {
        KRouter.init(kRouterInjectMap()::getMap)
        val page = ScreenWrapper(
            Page, mutableMapOf("albumId" to "album:2", "sidebarTitle" to "Album Two",
                "sharedMap" to mapOf("old" to "transition")), "/pages/albums/detail"
        )
        val pin = SidebarPin("album", assertNotNull(page.sidebarRoute()), page.sidebarTitle())
        val restored = Json.decodeFromString<SidebarPin>(Json.encodeToString(pin))
        val visit = assertNotNull(restored.route.open(restored.title))
        assertEquals("Album Two", visit.sidebarTitle())
        val reopened = assertIs<AlbumDetailScreen>(visit.actualScreen())
        assertEquals("album:2", reopened.albumId)
        assertTrue(reopened.sharedMap.isEmpty())
    }
}
