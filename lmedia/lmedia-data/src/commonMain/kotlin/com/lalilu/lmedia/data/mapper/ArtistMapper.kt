package com.lalilu.lmedia.data.mapper

import com.lalilu.lmedia.data.database.relation.QueryLArtistWithAudios
import com.lalilu.lmedia.data.entity.LArtistEntity
import com.lalilu.lmedia.domain.model.LArtist
import com.lalilu.lmedia.domain.model.artistCredit

fun QueryLArtistWithAudios.toDomain(): LArtist =
    artist.toDomain().copy(subtitle = currentCredit(), trackCount = audios.size)

private fun QueryLArtistWithAudios.currentCredit(): String {
    if (audios.isEmpty()) return artist.subtitle
    val credits = audios.asSequence().mapNotNull { it.toDomain().artistCredit }
    if (artist.subtitle.isNotBlank() && credits.any { it == artist.subtitle }) return artist.subtitle

    // 旧库未保存署名，或原署名来自已移除的媒体源。沿用入库时最后一个不同的署名。
    return credits.distinct().lastOrNull().orEmpty()
}

fun LArtistEntity.toDomain(): LArtist = LArtist(
    id = id,
    title = title,
    subtitle = subtitle,
    extra = extra
)

fun LArtist.toEntity(): LArtistEntity = LArtistEntity(
    id = id,
    title = title,
    subtitle = subtitle,
    extra = extra
)
