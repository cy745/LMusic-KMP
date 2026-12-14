package com.lalilu.lmedia.component

import androidx.compose.ui.unit.dp
import com.lalilu.lmedia.component.SongField.*
import com.lalilu.lmedia.domain.model.LAudio
import kotlinx.serialization.json.Json
import kotlin.test.*

class SongColumnsTest {
    private fun SongColumnSettings.layout(width: Int, page: SongListPage = SongListPage.Songs) =
        assertNotNull(resolve(page, width.dp, 16.dp))

    @Test
    fun defaultColumnsReflectThePageAndContentWidth() {
        val defaults = SongColumnSettings()
        SongListPage.entries.forEach { assertNull(defaults.resolve(it, 599.dp, 16.dp)) }
        assertEquals(listOf(Title, Album, Duration), defaults.layout(600).fields)
        assertEquals(listOf(Title, Album, Format, Duration), defaults.layout(840).fields)
        assertEquals(listOf(Title, Album, Format, Duration, Added), defaults.layout(1200).fields)
        assertEquals(listOf(Track, Title, Format, Duration), defaults.layout(600, SongListPage.Album).fields)
        assertEquals(listOf(Track, Title, Format, Duration, Bitrate), defaults.layout(1300, SongListPage.Album).fields)
        val artist = defaults.layout(1200, SongListPage.Artist)
        assertEquals(listOf(Title, Album, Format, Duration, Year), artist.fields)
        assertFalse(artist.showSubtitle)
        assertTrue(defaults.layout(840).showSubtitle)
        assertFalse(defaults.toggle(Artist, true).layout(840).showSubtitle)
    }

    @Test
    fun narrowWindowsTemporarilyCollapseColumnsWithoutLosingPreferences() {
        val optional = SongField.entries.filterNot { it.fixed }
        val settings = SongColumnSettings(enabled = optional, widths = optional.associateWith { 610 })
        for (page in SongListPage.entries) {
            for (width in listOf(600, 730, 839, 840, 1050, 1199, 1200, 1650)) {
                for (cover in listOf(false, true)) {
                    val layout = settings.copy(cover = cover).layout(width, page)
                    val budget = minOf(1200, width) - 32 - if (cover) 64 else 44
                    assertEquals(budget, layout.widths.values.sum())
                    assertEquals(layout.fields.toSet(), layout.widths.keys)
                    assertTrue(layout.fields.all { layout.widths.getValue(it) >= it.minimum })
                    assertEquals(optional.toSet(), layout.requested.toSet())
                    assertTrue(optional.last() in layout.fields)
                    if (width == 600) assertTrue(layout.fields.size < optional.size)
                    if (width >= 1200) assertTrue(layout.fields.containsAll(optional))
                }
            }
        }
    }

    @Test
    fun preserveOrderAndClampedWidthsAcrossSessionsAndRestoreDefaults() {
        val page = SongListPage.Songs
        val defaults = SongColumnSettings()
        val settings = defaults.move(page, Format, Album, after = false)
            .toggle(Duration, false).toggle(Year, true).copy(cover = false)
        assertEquals(settings, settings.move(page, Format, Title, after = false))
        assertEquals(settings, settings.move(page, Title, Format, after = true))
        val initial = settings.layout(900)
        assertEquals(listOf(Title, Format, Album, Year), initial.fields)
        val resized = settings.resize(initial, Album, 5000)
        val restored = Json.decodeFromString(SongColumnSettings.serializer(),
            Json.encodeToString(SongColumnSettings.serializer(), resized))
        assertEquals(resized, restored)
        val layout = restored.layout(900)
        assertEquals(Album.minimum, layout.widths[Album])
        assertEquals(initial.widths[Title], layout.widths[Title])
        assertEquals(settings, restored.resize(layout, Album, null))
        assertFalse(Duration in restored.layout(1400).fields)
    }

    @Test
    fun formatCommonLocalAndNetworkMetadataAndMissingValues() {
        val song = LAudio(id = "one", title = "Short track", mediaSourceName = "test", extra = mapOf(
            "duration" to "221000", "date" to "2024-05-01", "bitRate" to "1711000",
            "track" to "1/8", "path" to "D:\\Music\\01.flac", "dateAdded" to "1704067200"
        ))
        assertEquals("03:41", song.columnText(Duration))
        assertEquals("2024", song.columnText(Year))
        assertEquals("1711 kbps", song.columnText(Bitrate))
        assertEquals("01", song.columnText(Track))
        assertEquals("FLAC", song.columnText(Format))
        val network = song.copy(extra = mapOf(
            "bitRate" to "320", "duration" to "3661000", "content_type" to "audio/mpeg",
            "dateAdded" to "1704067200000"
        ))
        assertEquals("MP3", network.columnText(Format))
        assertEquals("320 kbps", network.columnText(Bitrate))
        assertEquals("01:01:01", network.columnText(Duration))
        assertEquals("—", network.columnText(Track))
        assertEquals("—", network.columnText(Year))
        assertNotEquals("—", network.columnText(Added))
        assertEquals(song.columnText(Added), network.columnText(Added))
    }
}
