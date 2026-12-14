package com.lalilu.lmedia.component

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import com.lalilu.component.PageMaxWidth
import com.lalilu.lmedia.component.SongField.*
import com.lalilu.lmedia.domain.model.*
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt
import kotlin.time.Instant

enum class SongListPage { Songs, Album, Artist }

enum class SongField(val label: String, val minimum: Int, val preferred: Int, val priority: Int = 0) {
    Track("音轨", 64, 68),
    Title("歌曲", 158, 340),
    Album("专辑", 104, 245, 8),
    Format("格式", 70, 98, 6),
    Duration("时长", 70, 102, 7),
    Added("添加日期", 106, 149, 4),
    Year("年份", 66, 83, 3),
    Bitrate("比特率", 94, 122, 2),
    Artist("歌手", 98, 180, 5);

    val fixed get() = this == Title || this == Track
}

private fun SongListPage.defaults() = when (this) {
    SongListPage.Songs -> listOf(Album, Format, Duration, Added, Year, Bitrate, Artist)
    SongListPage.Album -> listOf(Format, Duration, Bitrate, Year, Artist, Added, Album)
    SongListPage.Artist -> listOf(Album, Format, Duration, Year, Added, Bitrate, Artist)
}

@Serializable
internal data class SongColumnSettings(
    val order: List<SongField> = emptyList(),
    val enabled: List<SongField> = emptyList(),
    val disabled: Set<SongField> = emptySet(),
    val widths: Map<SongField, Int> = emptyMap(),
    val cover: Boolean = true,
) {
    fun ordered(page: SongListPage) = (order + page.defaults()).filterNot { it.fixed }.distinct()

    fun toggle(field: SongField, show: Boolean) = copy(
        enabled = if (show) enabled - field + field else enabled - field,
        disabled = if (show) disabled - field else disabled + field,
    )

    fun move(page: SongListPage, field: SongField, target: SongField, after: Boolean): SongColumnSettings {
        if (field.fixed || target.fixed || field == target) return this
        val result = ordered(page).toMutableList()
        result.remove(field)
        result.add(result.indexOf(target) + if (after) 1 else 0, field)
        return copy(order = result)
    }

    fun resize(layout: SongTableLayout, right: SongField, delta: Int?): SongColumnSettings {
        val left = layout.fields[layout.fields.indexOf(right) - 1]
        if (delta == null) return copy(widths = widths - left - right)
        val a = layout.widths.getValue(left)
        val b = layout.widths.getValue(right)
        val shift = delta.coerceIn(left.minimum - a, b - right.minimum)
        // 歌名始终填满剩余空间，不把当前窗口的可用宽度保存为固定值。
        return copy(widths = (widths + (left to a + shift) + (right to b - shift)) - Title)
    }

    fun resolve(page: SongListPage, width: Dp, padding: Dp): SongTableLayout? {
        if (width < WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND.dp) return null
        val expanded = width >= WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND.dp
        val large = width >= WindowSizeClass.WIDTH_DP_LARGE_LOWER_BOUND.dp
        val requested = ordered(page).filter {
            when (it) {
                in enabled -> true
                in disabled -> false
                Duration -> true
                Album -> page != SongListPage.Album
                Format -> expanded || page == SongListPage.Album
                Added -> large && page == SongListPage.Songs
                Bitrate -> large && page == SongListPage.Album
                Year -> large && page == SongListPage.Artist
                else -> false
            }
        }
        val fixed = if (page == SongListPage.Album) listOf(Track, Title) else listOf(Title)
        val budget = (minOf(width, PageMaxWidth) - padding * 2).value.roundToInt() - if (cover) 64 else 44
        val visible = requested.toMutableList()
        // 窄窗口只临时折叠列，最近主动勾选的列优先，放宽后自动恢复。
        while (visible.isNotEmpty() && (fixed + visible).sumOf { it.minimum } > budget) {
            visible.remove(visible.minBy { if (it in enabled) 50 + enabled.indexOf(it) else it.priority })
        }
        val fields = fixed + visible
        val sizes = (fields - Title).associateWith {
            val preferred = if (it == Album && !expanded) (width.value * .29f).roundToInt() else it.preferred
            (widths[it] ?: preferred).coerceIn(it.minimum, PageMaxWidth.value.toInt())
        }.toMutableMap()
        val excess = sizes.values.sum() + Title.minimum - budget
        if (excess > 0) {
            val room = sizes.entries.sumOf { (field, size) -> size - field.minimum }
            for ((field, size) in sizes) {
                val shrink = ((size - field.minimum) * excess + room - 1) / room
                sizes[field] = size - shrink
            }
        }
        sizes[Title] = budget - sizes.values.sum()
        return SongTableLayout(page, fields, sizes, requested, cover)
    }
}

data class SongTableLayout(
    val page: SongListPage,
    val fields: List<SongField>,
    val widths: Map<SongField, Int>,
    val requested: List<SongField>,
    val cover: Boolean,
) {
    val showSubtitle get() = page != SongListPage.Artist && Artist !in widths
}

// Sources can provide either epoch seconds or epoch milliseconds.
internal fun Long.addedMillisOrNull(): Long? = when (this) {
    in 1L..9_999_999_999L -> this * 1000
    in 10_000_000_000L..253_402_300_799_999L -> this
    else -> null
}

@OptIn(kotlin.time.ExperimentalTime::class)
internal fun Long.addedDay(zone: TimeZone = TimeZone.currentSystemDefault()): String =
    Instant.fromEpochMilliseconds(this).toLocalDateTime(zone).date.toString()

internal fun LAudio.columnText(field: SongField): String = when (field) {
    Title -> title
    Artist -> artistName
    Album -> albumName
    Track -> track?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf { it > 0 }
        ?.toString()?.padStart(2, '0')
    Format -> (extra?.get("suffix")?.trim()?.trimStart('.')?.takeIf { it.isNotBlank() }
        ?: extra?.get("path")?.substringAfterLast('/')?.substringAfterLast('\\')
            ?.substringAfterLast('.', "")?.takeIf { it.isNotBlank() }
        ?: extra?.get("content_type")?.substringBefore(';')?.substringAfter('/')?.removePrefix("x-"))
        ?.uppercase()?.let { if (it == "MPEG") "MP3" else it }
    Year -> date?.take(4)?.toIntOrNull()?.takeIf { it in 1000..9999 }?.toString()
    Duration -> duration.takeIf { it > 0 }?.let {
        val seconds = it / 1000
        val parts = listOfNotNull((seconds / 3600).takeIf { it > 0 }, seconds / 60 % 60, seconds % 60)
        parts.joinToString(":") { part -> part.toString().padStart(2, '0') }
    }
    Added -> dateAdded.addedMillisOrNull()?.addedDay()
    Bitrate -> bitrateKbps()?.let { "$it kbps" }
}?.takeIf { it.isNotBlank() } ?: "—"

internal fun LAudio.bitrateKbps(): Long? =
    (extra?.get("bitRate") ?: extra?.get("bitrate"))?.toLongOrNull()?.takeIf { it > 0 }
        ?.let { if (it >= 10_000) it / 1000 else it }
