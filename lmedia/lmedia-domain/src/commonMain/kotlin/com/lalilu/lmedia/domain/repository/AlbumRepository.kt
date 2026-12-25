package com.lalilu.lmedia.domain.repository

import com.lalilu.lmedia.domain.model.LAlbum
import com.lalilu.lmedia.domain.model.LAudio
import kotlinx.coroutines.flow.Flow

data class AlbumSummary(val album: LAlbum, val trackCount: Int)

interface AlbumRepository {
    fun getAlbums(): Flow<List<LAlbum>>
    fun getAlbums(ids: List<String>): Flow<List<LAlbum>>
    fun getAlbum(id: String): Flow<LAlbum?>
    fun getAlbumSummary(id: String): Flow<AlbumSummary?>
    fun getAudiosByAlbum(albumId: String): Flow<List<LAudio>>
}
