@file:OptIn(ExperimentalCoroutinesApi::class)

package com.lalilu.lmedia.domain.fake

import com.lalilu.lmedia.domain.model.LAlbum
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmedia.domain.repository.AlbumRepository
import com.lalilu.lmedia.domain.repository.AlbumSummary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest

class FakeAlbumRepository : AlbumRepository {
    private val store = MutableStateFlow<List<LAlbum>>(emptyList())
    private val albumAudioMap = MutableStateFlow<Map<String, List<LAudio>>>(emptyMap())

    fun seed(vararg albums: LAlbum) {
        store.value = albums.toList()
    }

    fun seedWithAudios(albumId: String, audios: List<LAudio>) {
        albumAudioMap.value = albumAudioMap.value + (albumId to audios)
    }

    fun clear() {
        store.value = emptyList()
        albumAudioMap.value = emptyMap()
    }

    override fun getAlbums(): Flow<List<LAlbum>> = store

    override fun getAlbums(ids: List<String>): Flow<List<LAlbum>> =
        store.mapLatest { list -> list.filter { it.id in ids } }

    override fun getAlbum(id: String): Flow<LAlbum?> =
        store.mapLatest { list -> list.firstOrNull { it.id == id } }

    override fun getAlbumSummary(id: String): Flow<AlbumSummary?> =
        combine(getAlbum(id), getAudiosByAlbum(id)) { album, audios ->
            album?.let { AlbumSummary(it, audios.size) }
        }

    override fun getAudiosByAlbum(albumId: String): Flow<List<LAudio>> =
        albumAudioMap.mapLatest { it[albumId].orEmpty() }
}
