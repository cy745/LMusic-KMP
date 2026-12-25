package com.lalilu.lhome.screen

import com.lalilu.lhome.screen.detail.metadataGroups
import com.lalilu.lhome.screen.detail.releaseYear
import com.lalilu.lmedia.domain.model.LAudio
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SongMetadataTest {
    @Test
    fun tagsAndFileInformationAreOrderedIndependentlyOfTheSource() {
        val song = LAudio(
            mediaSourceName = "Local",
            extra = mapOf(
                "path" to "/Music/song.flac", "artistId" to "123", "albumId" to "42",
                "genre" to "Electronic", "date" to "2024-01-02", "duration" to "222000",
                "dateModified" to "1704067260000", "dateAdded" to "1704067200",
                "albumArtist" to "Kirara Magic", "composer" to "Kirara Magic",
                "artistName" to "Kirara Magic/Elvira", "albumName" to "Sunny Rain",
                "format" to "FLAC", "blank" to " "
            )
        )
        val (tags, files) = song.metadataGroups(TimeZone.UTC)
        assertEquals("2024", song.releaseYear())
        assertEquals(
            listOf("artistName", "albumName", "albumArtist", "composer", "genre", "duration", "date", "format"),
            tags.map { it.key }
        )
        assertEquals("Kirara Magic · Elvira", tags.first().value)
        assertEquals("03:42", tags.single { it.key == "duration" }.value)
        assertNull(tags.last().label)
        assertEquals("FLAC", tags.last().value)
        assertEquals(
            listOf("Local", "2024-01-01 00:00", "2024-01-01 00:01", "/Music/song.flac"),
            files.map { it.value }
        )
        assertEquals("path", files.single { it.fullWidth }.key)
    }

    @Test
    fun invalidOrMissingFieldsLeaveNoEmptyFileGroupOrInventedAlbumArtist() {
        val song = LAudio(
            subtitle = "Performer",
            extra = mapOf(
                "dateAdded" to "0", "dateModified" to Long.MAX_VALUE.toString(),
                "albumArtist" to " ", "duration" to "invalid", "path" to ""
            )
        )
        val fields = song.metadataGroups(TimeZone.UTC).single()
        assertEquals(listOf("Performer"), fields.map { it.value })
        assertTrue(fields.none { it.fullWidth })
        assertNull(song.releaseYear())
        for (date in listOf("0000", "?", "123", "1704067200")) {
            assertNull(song.copy(extra = mapOf("date" to date)).releaseYear())
        }
    }

    @Test
    fun longRecordingsKeepTheHourInTheirDuration() {
        val song = LAudio(extra = mapOf("duration" to "3723000", "date" to "2023"))
        assertEquals("2023", song.releaseYear())
        assertEquals("01:02:03", song.metadataGroups().single().single { it.key == "duration" }.value)
    }
}
