package com.lalilu.lmedia.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmedia.sortable.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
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
    fun headerFollowsMenuAndCyclesWhileHovered() = runDesktopComposeUiTest(width = 1050, height = 480) {
        val sorter = manager()
        val settings = SongColumnSettings()
        setContent {
            MaterialTheme {
                SongTableHeader(
                    settings.resolve(SongListPage.Songs, 1050.dp, 16.dp)!!,
                    settings, onPreview = {}, onChange = {}, sorter = sorter
                )
            }
        }
        val duration = onNodeWithContentDescription("时长，拖动换序")
        val title = onNodeWithText("歌曲")
        fun SemanticsNodeInteraction.direction(state: String) =
            assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state))

        duration.performMouseInput { moveTo(center) }
        duration.direction("未排序")
        duration.performMouseInput { click() }
        duration.direction("升序")
        assertTrue(sorter.selection.value.config.reverse)
        duration.performMouseInput { click() }
        duration.direction("降序")
        assertFalse(sorter.selection.value.config.reverse)
        duration.performMouseInput { click() }
        duration.direction("未排序")
        assertSame(sorter.defaultAction, sorter.selection.value.action)
        title.performMouseInput { click() }
        title.direction("升序")
        runOnIdle {
            runBlocking { sorter.setAction(actions.filterIsInstance<Duration>().single()) }
        }
        title.direction("未排序")
        duration.direction("降序")
        runOnIdle {
            runBlocking { sorter.setConfig(SortConfig(reverse = true)) }
        }
        duration.direction("升序")
    }

    @Test
    fun mouseExitClearsColumnHighlightEvenWhenClickRetainsFocus() =
        runDesktopComposeUiTest(width = 1050, height = 480) {
            val sorter = manager()
            val settings = SongColumnSettings()
            val input = object : InputModeManager {
                override var inputMode by mutableStateOf(InputMode.Touch)
                override fun requestInputMode(inputMode: InputMode): Boolean {
                    this.inputMode = inputMode
                    return true
                }
            }
            setContent {
                CompositionLocalProvider(LocalInputModeManager provides input) {
                    MaterialTheme {
                        SongTableHeader(
                            settings.resolve(SongListPage.Songs, 1050.dp, 16.dp)!!,
                            settings, onPreview = {}, onChange = {}, sorter = sorter
                        )
                    }
                }
            }
            val title = onNodeWithText("歌曲")
            fun fill() = title.captureToImage().toPixelMap().let { it[it.width / 2, it.height / 2] }
            val idle = fill()
            title.performMouseInput { moveTo(center) }
            assertNotEquals(idle, fill())
            for (direction in listOf("升序", "降序", "未排序")) {
                title.performMouseInput { click() }
                onRoot().performMouseInput { moveTo(Offset(100f, 100f)) }
                title.assertIsFocused()
                assertEquals(idle, fill(), "Mouse focus left a highlighted column")
                title.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, direction))
            }
            runOnIdle { input.requestInputMode(InputMode.Keyboard) }
            assertNotEquals(idle, fill(), "Keyboard focus must remain visible")
        }

    @Test
    fun draggingAndResizingSortableColumnsDoNotSort() = runDesktopComposeUiTest(width = 1050, height = 480) {
        val sorter = manager()
        var settings by mutableStateOf(SongColumnSettings())
        var preview by mutableStateOf<SongColumnSettings?>(null)
        setContent {
            MaterialTheme {
                SongTableHeader(
                    (preview ?: settings).resolve(SongListPage.Songs, 1050.dp, 16.dp)!!,
                    settings, onPreview = { preview = it }, onChange = { settings = it }, sorter = sorter
                )
            }
        }
        fun center(label: String) = onNodeWithContentDescription(label).fetchSemanticsNode().boundsInRoot.center
        val from = center("格式，拖动换序")
        val to = center("专辑，拖动换序")
        onRoot().performMouseInput { moveTo(from); press(); moveTo(to) }
        waitForIdle()
        assertEquals(SongField.Format, preview?.order?.first())
        // The floating label returns to the real text origin, rather than to the grip.
        fun labelDistance(): Float {
            val labels = onAllNodesWithText("格式", useUnmergedTree = true).fetchSemanticsNodes()
            assertEquals(2, labels.size)
            return kotlin.math.abs(labels[0].boundsInRoot.left - labels[1].boundsInRoot.left)
        }
        mainClock.autoAdvance = false
        val before = labelDistance()
        onRoot().performMouseInput { release() }
        mainClock.advanceTimeBy(112)
        val landing = labelDistance()
        assertTrue(landing < before && landing < 12f, "Remaining distance $landing, started at $before")
        mainClock.autoAdvance = true
        waitForIdle()
        onAllNodesWithText("格式", useUnmergedTree = true).assertCountEquals(1)
        assertEquals(SongField.Format, settings.order.first())
        val seam = center("调整歌曲列宽，双击恢复")
        onRoot().performMouseInput { moveTo(seam); press(); moveTo(seam + Offset(20f, 0f)); release() }
        waitForIdle()
        assertTrue(SongField.Format in settings.widths)
        assertNull(preview)
        assertSame(sorter.defaultAction, sorter.selection.value.action)
    }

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
