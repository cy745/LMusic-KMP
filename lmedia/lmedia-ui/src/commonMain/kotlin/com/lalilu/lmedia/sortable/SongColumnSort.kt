package com.lalilu.lmedia.sortable

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.intl.Locale
import com.lalilu.common.ext.PlatformCollator
import com.lalilu.lmedia.component.SongField
import com.lalilu.lmedia.component.bitrateKbps
import com.lalilu.lmedia.component.columnText
import com.lalilu.lmedia.domain.model.LAudio
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single

internal val SongField.sortKey: String
    get() = when (this) {
        SongField.Title -> "sort_rule_title"
        SongField.Track -> "sort_rule_album"
        SongField.Duration -> "sort_rule_duration"
        SongField.Added -> "sort_rule_add_time"
        SongField.Album -> "sort_rule_album_name"
        SongField.Artist -> "sort_rule_artist_name"
        SongField.Format -> "sort_rule_format"
        SongField.Year -> "sort_rule_year"
        SongField.Bitrate -> "sort_rule_bitrate"
    }

private val SongField.descendingByDefault get() = this == SongField.Duration || this == SongField.Added

internal fun SortSelection.descending(field: SongField): Boolean? =
    if (action?.key() == field.sortKey) config.reverse xor field.descendingByDefault else null

internal suspend fun SortManager.cycleColumn(field: SongField) {
    val current = selection.value
    val descending = current.descending(field)
    val action = if (descending == true) defaultAction else supportedActions.firstOrNull { it.key() == field.sortKey }
    if (action == null) return
    val reverse = if (descending == true) false else (descending == false) xor field.descendingByDefault
    setAction(action, current.config.copy(reverse = reverse))
}

// Additional song metadata participates in exactly the same SortManager menu and preferences.
abstract class SongMetadataSort(private val field: SongField) : SortAction {
    override fun key() = field.sortKey

    @Composable
    override fun getActionInfo() = ActionInfo(title = field.label, subTitle = "按${field.label}排序")

    override suspend fun <T> doSortInternal(items: List<T>, config: SortConfig): SortResult<T> {
        // Extract metadata once per item. Missing fields stay at the end in either direction.
        fun <K : Any> sorted(comparator: Comparator<K>, keyOf: (LAudio) -> K?): SortResult<T> {
            val order = nullsLast(if (config.reverse) comparator.reversed() else comparator)
            val keyed = items.map { it to (it as? LAudio)?.let(keyOf) }
            return SortResult.flat(keyed.sortedWith(compareBy(order) { it.second }).map { it.first })
        }
        if (field == SongField.Bitrate) return sorted(naturalOrder(), LAudio::bitrateKbps)
        val collator = PlatformCollator(localeTag = Locale.current.toLanguageTag())
        return sorted(Comparator<String> { a, b -> collator.compare(a, b) }) { song ->
            song.columnText(field).takeUnless { it == "—" }
        }
    }
}

@Named("sort_rule_album_name")
@Single(binds = [SortAction::class])
class SortByAlbum : SongMetadataSort(SongField.Album)

@Named("sort_rule_artist_name")
@Single(binds = [SortAction::class])
class SortByArtist : SongMetadataSort(SongField.Artist)

@Named("sort_rule_format")
@Single(binds = [SortAction::class])
class SortByFormat : SongMetadataSort(SongField.Format)

@Named("sort_rule_year")
@Single(binds = [SortAction::class])
class SortByYear : SongMetadataSort(SongField.Year)

@Named("sort_rule_bitrate")
@Single(binds = [SortAction::class])
class SortByBitrate : SongMetadataSort(SongField.Bitrate)
