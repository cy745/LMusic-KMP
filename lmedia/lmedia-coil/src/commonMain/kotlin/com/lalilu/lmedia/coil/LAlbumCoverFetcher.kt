package com.lalilu.lmedia.coil

import coil3.ImageLoader
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.network.HttpException
import coil3.request.Options
import coil3.size.pxOrElse
import coil3.toUri
import com.lalilu.lmedia.domain.model.LAlbum
import com.lalilu.lmedia.domain.source.MediaData
import com.lalilu.lmedia.domain.source.MediaFetchOptions
import com.lalilu.lmedia.domain.source.PlatformMediaSource
import com.lalilu.lmedia.domain.source.resolvePictureData
import com.lalilu.lmedia.domain.usecase.GetAlbumRelatedAudiosUseCase
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Fetches cover art for an [LAlbum] by trying each related audio's picture.
 * Uses [GetAlbumRelatedAudiosUseCase] to resolve the album's songs,
 * then returns the first successful image.
 */
class LAlbumCoverFetcher(
    private val album: LAlbum,
    private val getRelatedAudios: GetAlbumRelatedAudiosUseCase,
    private val platformMediaSource: PlatformMediaSource,
    private val imageLoader: ImageLoader,
    private val options: Options
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        // 专辑/艺人封面来自它名下的某首歌：那首歌的封面可能还要等一会儿才被提取出来，
        // 因此整个"逐首找图"的过程都放在等待窗口里，而不是一次落空就放弃。
        return awaitCover { firstAvailablePicture() }
            ?: throw CoverUnavailableException("album", album.id)
    }

    private suspend fun firstAvailablePicture(): FetchResult? {
        val audios = getRelatedAudios(album)
        val size = MediaFetchOptions(
            width = options.size.width.pxOrElse { 0 },
            height = options.size.height.pxOrElse { 0 },
        )
        val attemptedUrls = mutableSetOf<String>()
        for (audio in audios) {
            val picture = platformMediaSource.resolvePictureData(audio, size) ?: continue
            val data = when (picture) {
                is MediaData.Bytes -> picture.bytes
                is MediaData.Url -> {
                    if (!attemptedUrls.add(picture.url)) continue
                    picture.url.toUri()
                }
            }
            val fetcher = imageLoader.components.newFetcher(data, options, imageLoader)
                ?.first ?: continue
            fetcher.fetchTrackCoverOrNull()?.let { return it }
        }
        return null
    }
}

internal suspend fun Fetcher.fetchTrackCoverOrNull(): FetchResult? = try {
    fetch()?.nonEmptyCoverOrNull()
} catch (e: HttpException) {
    when (e.response.code) {
        404, 410 -> null
        else -> throw e
    }
}

// Some Subsonic servers return HTTP 200 with an empty body for a track without artwork.
// Check without consuming a byte so the decoder sees the complete image from the next candidate.
internal fun FetchResult.nonEmptyCoverOrNull(): FetchResult? {
    if (this !is SourceFetchResult) return this
    var hasData = false
    try {
        hasData = source.source().request(1)
        return if (hasData) this else null
    } finally {
        if (!hasData) source.close()
    }
}

class LAlbumCoverFetcherFactory : Fetcher.Factory<LAlbum>, KoinComponent {
    private val getRelatedAudios by inject<GetAlbumRelatedAudiosUseCase>()
    private val platformMediaSource by inject<PlatformMediaSource>()

    override fun create(
        data: LAlbum,
        options: Options,
        imageLoader: ImageLoader
    ): Fetcher? {
        return LAlbumCoverFetcher(
            album = data,
            getRelatedAudios = getRelatedAudios,
            platformMediaSource = platformMediaSource,
            imageLoader = imageLoader,
            options = options
        )
    }
}

class LAlbumCoverKeyer : Keyer<LAlbum> {
    override fun key(data: LAlbum, options: Options): String? {
        return "album_cover_${data.id}"
    }
}
