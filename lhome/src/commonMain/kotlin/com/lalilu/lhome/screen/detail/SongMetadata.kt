package com.lalilu.lhome.screen.detail

import com.lalilu.lhome.lhome.generated.resources.*
import com.lalilu.lmedia.domain.model.*
import com.lalilu.lmedia.domain.model.LAudioExtraKeys as Keys
import com.lalilu.lplayer.components.timeToString
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.StringResource
import kotlin.time.Instant

internal data class MetadataField(
    val key: String,
    val label: StringResource?,
    val value: String,
    val fullWidth: Boolean = false
)

internal fun LAudio.releaseYear(): String? =
    date?.trim()?.takeIf { it.getOrNull(4)?.isDigit() != true }
        ?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) && it != "0000" }

internal fun LAudio.metadataGroups(zone: TimeZone = TimeZone.currentSystemDefault()): List<List<MetadataField>> {
    val remaining = extra.orEmpty().toMutableMap()
    // Library identifiers are internal. Keep unrecognised tags from third-party sources.
    remaining.remove(Keys.ArtistId)
    remaining.remove(Keys.AlbumId)

    fun MutableList<MetadataField>.addField(key: String, label: StringResource, value: String?, fullWidth: Boolean = false) {
        remaining.remove(key)
        if (!value.isNullOrBlank()) add(MetadataField(key, label, value, fullWidth))
    }

    val files = buildList {
        addField("mediaSourceName", Res.string.song_source, mediaSourceName)
        addField(Keys.DateAdded, Res.string.song_added, dateAdded.asTimestamp(zone))
        addField(Keys.DateModified, Res.string.song_modified, dateModified.asTimestamp(zone))
        addField("path", Res.string.song_path, remaining["path"], fullWidth = true)
    }
    val tags = buildList {
        addField(Keys.ArtistName, Res.string.song_artist, artistNames().joinToString(" · "))
        addField(Keys.AlbumName, Res.string.song_album, albumName)
        addField(Keys.AlbumArtist, Res.string.song_album_artist, albumArtist)
        addField(Keys.Composer, Res.string.song_composer, composer)
        addField(Keys.Genre, Res.string.song_genre, genre)
        addField(Keys.Duration, Res.string.song_duration, duration.takeIf { it > 0 }?.let {
            timeToString(it / 3_600_000, it / 60_000 % 60, it / 1000 % 60)
        })
        addField(Keys.Lyricist, Res.string.song_lyricist, lyricist)
        addField(Keys.Disc, Res.string.song_disc, disc)
        addField(Keys.Track, Res.string.song_track, track)
        addField(Keys.Date, Res.string.song_date, date)
        addField(Keys.Comment, Res.string.song_comment, comment)
        remaining.forEach { (key, value) ->
            if (value.isNotBlank()) add(MetadataField(key, null, value))
        }
    }
    return listOf(tags, files).filter { it.isNotEmpty() }
}

@OptIn(kotlin.time.ExperimentalTime::class)
private fun Long.asTimestamp(zone: TimeZone): String? {
    if (this <= 0) return null
    // MediaStore returns seconds. File-system sources use epoch milliseconds.
    val millis = if (this < 10_000_000_000L) this * 1000 else this
    if (millis > 253_402_300_799_999L) return null
    val local = Instant.fromEpochMilliseconds(millis).toLocalDateTime(zone)
    return "${local.date} ${local.hour.toString().padStart(2, '0')}:${local.minute.toString().padStart(2, '0')}"
}
