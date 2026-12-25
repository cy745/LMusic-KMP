@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic.impl

import com.lalilu.lhistory.entity.LHistory
import com.lalilu.lmedia.data.entity.LAudioEntity
import com.lalilu.lplaylist.entity.LPlaylist
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import platform.windows.*
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WindowsRoomDatabaseTest {
    @Test
    fun reopensSongsPlaylistsAndHistoryFromDisk() = runBlocking {
        val name = "曲库-${Random.nextLong().toULong()}"
        val path = windowsDatabasePath(name)
        val audio = LAudioEntity(id = "01", title = "星空 🎵", mediaSourceName = "local")
        val playlist = LPlaylist("daily", "每日", "", "", listOf(audio.playbackId))
        val history = LHistory(id = 7, contentId = audio.playbackId, contentTitle = audio.title, duration = 30_000)
        try {
            val first = requireDatabase<LMusicDatabase>(name, forceMemory = false)
            try {
                first.audioDao().insert(audio)
                first.historyDao().save(history)
                first.playlistDao().updatePlaylists(listOf(playlist))
            } finally {
                first.close()
            }
            assertTrue(GetFileAttributesW(path) != INVALID_FILE_ATTRIBUTES)
            val reopened = requireDatabase<LMusicDatabase>(name, forceMemory = false)
            try {
                assertEquals(audio, reopened.audioDao().getAudio(audio.id).first())
                assertEquals(listOf(playlist), reopened.playlistDao().getAll())
                assertEquals(history, reopened.historyDao().getById(history.id))
            } finally {
                reopened.close()
            }
        } finally {
            for (suffix in listOf("", "-wal", "-shm", "-journal", ".lck")) {
                if (DeleteFileW("$path$suffix") == 0) {
                    assertEquals(ERROR_FILE_NOT_FOUND.toUInt(), GetLastError())
                }
            }
        }
    }
}
