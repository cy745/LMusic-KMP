package com.lalilu.lmedia.component

import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmedia.sortable.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class SongColumnSortTest {
    private class Pref<T> : SimplePreference<T> {
        private var stored: T? = null
        override fun get() = stored
        override fun set(value: T) { stored = value }
    }

    private val actions = listOf(
        SortRuleNormal(), Title(), Duration(), AddTime(), Album(), SortByAlbum(), SortByArtist(),
        SortByYear(), SortByFormat(), SortByBitrate()
    )
    private val action = Pref<SortAction>()
    private val config = Pref<SortConfig>()
    private fun manager() = SortManager(supportedActions = actions, sortActionPf = action, sortConfigPf = config)

    @Test
    fun samePipelineSortsAndRestoresPreferencesForEveryColumn() = runBlocking {
        val sorter = manager()
        val options = SortConfig(hideGroup = true, hideItemExtra = true)
        sorter.setConfig(options)
        val songs = listOf(
            LAudio(id = "b", title = "B", extra = mapOf(
                "duration" to "62000", "albumName" to "A", "artistName" to "B", "suffix" to "mp3",
                "bitRate" to "1024000", "date" to "2020", "track" to "10/12", "disc" to "1",
                "dateAdded" to "1700000000000"
            )),
            LAudio(id = "a", title = "A", extra = mapOf(
                "duration" to "31000", "albumName" to "B", "artistName" to "A", "suffix" to "flac",
                "bitRate" to "320", "date" to "2019", "track" to "02/12", "disc" to "1",
                "dateAdded" to "1800000000"
            ))
        )
        suspend fun ids() = flowOf(songs).doSort(sorter).first().itemList.map { it.id }
        for (field in SongField.entries) {
            val expected = if (field == SongField.Album || field == SongField.Added) listOf("b", "a")
                else listOf("a", "b")
            sorter.cycleColumn(field)
            assertEquals(false, sorter.selection.value.descending(field))
            assertEquals(expected, ids(), field.name)
            sorter.cycleColumn(field)
            assertEquals(true, sorter.selection.value.descending(field))
            assertEquals(expected.reversed(), ids(), field.name)
            assertEquals(sorter.selection.value, manager().selection.value)
            sorter.cycleColumn(field)
            assertEquals(SortSelection(sorter.defaultAction, options), sorter.selection.value)
            assertEquals(listOf("b", "a"), ids())
        }
    }

    @Test
    fun titleGroupsKeepNonLatinInitialsAndProvideAFallback() = runBlocking {
        val songs = listOf(
            LAudio(id = "one", title = "雨の歌"), LAudio(id = "two", title = "雨天"),
            LAudio(id = "three", title = "晴天"), LAudio(id = "empty", title = "")
        )
        val sorter = manager()
        sorter.cycleColumn(SongField.Title)
        val groups = flowOf(songs).doSort(sorter).first().groups
        assertEquals(mapOf("雨" to 2, "晴" to 1, "#" to 1), groups.associate { it.groupId!!.text to it.items.size })
    }

    @Test
    fun olderAddedDatesUseTheColumnDateAndKeepUnknownLast() = runBlocking {
        val first = LAudio(id = "seconds", extra = mapOf("dateAdded" to "1704067200"))
        val sameDay = LAudio(id = "millis", extra = mapOf("dateAdded" to "1704067200000"))
        val later = LAudio(id = "later", extra = mapOf("dateAdded" to "1704326400000"))
        val songs = listOf(LAudio(id = "unknown"), later, first, sameDay)
        val sorter = manager()
        val dates = listOf(first, later).map { it.columnText(SongField.Added) }
        repeat(2) { direction ->
            sorter.cycleColumn(SongField.Added)
            val groups = flowOf(songs).doSort(sorter).first().groups
            val expected = if (direction == 0) dates else dates.reversed()
            assertEquals(expected + "—", groups.map { it.groupId!!.text })
            assertEquals(listOf(first, sameDay), groups[direction].items)
        }
    }

    @Test
    fun missingValuesStayLastAndEqualValuesKeepInputOrder() = runBlocking {
        val songs = listOf(
            LAudio(id = "unknown"), LAudio(id = "x", extra = mapOf("bitRate" to "96000")),
            LAudio(id = "y", extra = mapOf("bitRate" to "96")), LAudio(id = "z", extra = mapOf("bitrate" to "320"))
        )
        val sorter = manager()
        suspend fun cycle(): List<String> {
            sorter.cycleColumn(SongField.Bitrate)
            return flowOf(songs).doSort(sorter).first().itemList.map { it.id }
        }
        assertEquals(listOf("x", "y", "z", "unknown"), cycle())
        assertEquals(listOf("z", "x", "y", "unknown"), cycle())
    }
}
