package com.lalilu.lmusic.lmedia.data.database

import com.lalilu.lmedia.data.entity.LAlbumEntity
import com.lalilu.lmedia.data.entity.LAudioEntity
import com.lalilu.lmedia.data.database.relation.CrossRefLAudioXAlbum
import com.lalilu.lmedia.data.repository.AlbumRepositoryImpl
import com.lalilu.lmusic.impl.LMusicDatabase
import com.lalilu.lmusic.impl.requireDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LMediaLAlbumDaoTest {
    private val db = requireDatabase<LMusicDatabase>(forceMemory = true)
    private val albumDao = db.albumDao()

    @Test
    fun testInsertAndQueryAlbum() = runTest {
        val album = LAlbumEntity(id = "album-1", title = "依然范特西", subtitle = "2006")
        albumDao.insert(album)

        val result = albumDao.getAlbum("album-1").firstOrNull()
        assertNotNull(result)
        assertEquals("依然范特西", result.title)
        assertTrue(result.title.isNotEmpty())
    }

    @Test
    fun albumSummaryCountsOnlyExistingSongsLinkedToThisAlbum() = runTest {
        val repository = AlbumRepositoryImpl(db)
        val album = LAlbumEntity(id = "summary", title = "Album")
        val summary = repository.getAlbumSummary(album.id)
        assertNull(summary.first())
        albumDao.insert(album)
        assertEquals(0, summary.first()?.trackCount)

        val first = LAudioEntity(id = "same-id", mediaSourceName = "local")
        val second = LAudioEntity(id = "same-id", mediaSourceName = "remote")
        val other = LAudioEntity(id = "other-song", mediaSourceName = "local")
        db.audioDao().insertAll(listOf(first, second, other))
        albumDao.insertRelation(listOf(
            CrossRefLAudioXAlbum(album.id, first.playbackId),
            CrossRefLAudioXAlbum(album.id, second.playbackId),
            CrossRefLAudioXAlbum(album.id, "missing-song"),
            CrossRefLAudioXAlbum("other-album", other.playbackId)
        ))

        val result = assertNotNull(summary.first())
        assertEquals(album.title, result.album.title)
        assertEquals(2, result.trackCount)
        assertEquals(repository.getAudiosByAlbum(album.id).first().size, result.trackCount)
    }

    @Test
    fun testGetAudiosByAlbum() = runTest {
        val album = LAlbumEntity(id = "album-2", title = "Test Album", subtitle = "")
        val audio = LAudioEntity(id = "audio-album-q", title = "In Album", subtitle = "", mediaSourceName = "test")

        albumDao.insert(album)
        albumDao.insertRelation(listOf(CrossRefLAudioXAlbum(album.id, audio.playbackId)))

        // Need audioDao to insert the audio itself
        db.audioDao().insert(audio)

        val audios = albumDao.getAudiosByAlbum("album-2").firstOrNull()
        assertNotNull(audios)
        assertTrue(audios.any { it.id == "audio-album-q" })
    }
}
