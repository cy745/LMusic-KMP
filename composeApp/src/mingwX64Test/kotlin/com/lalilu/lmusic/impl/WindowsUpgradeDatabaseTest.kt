@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic.impl

import androidx.room3.Room
import androidx.room3.migration.Migration
import androidx.sqlite.driver.NativeSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

class WindowsUpgradeDatabaseTest {
    private val fs = FileSystem.SYSTEM
    private val driver = NativeSQLiteDriver()

    private fun files(block: (Path, Path) -> Unit) {
        val temporary = fs.canonicalize(".".toPath()) / "build" / "tmp" / "room-upgrade"
        fs.createDirectories(temporary)
        check(temporary.isAbsolute)
        val root = temporary / ("LMusicRoomTrialTest-" + Random.nextLong().toULong())
        fs.createDirectory(root, mustCreate = true)
        try { block(root / "original.db", root / "trial" / "candidate.db") }
        finally {
            for (dir in listOf(root / "trial", root)) {
                val name = if (dir == root) "original.db" else "candidate.db"
                for (suffix in listOf("", "-wal", "-shm", "-journal", ".lck")) fs.delete(dir / "$name$suffix")
                fs.delete(dir)
            }
        }
    }

    private fun version(path: Path): Int = driver.open(path.toString()).use { db ->
        db.prepare("PRAGMA user_version").use { check(it.step()); it.getLong(0).toInt() }
    }

    private fun createV5(path: Path) = driver.open(path.toString()).use { db ->
        v5Tables.forEach { db.execSQL(it) }
        db.execSQL("PRAGMA user_version = 5")
        db.execSQL("INSERT INTO l_playlist VALUES ('favorites','Preserved playlist','','','[]',0,0)")
    }

    private fun room(path: Path, migration: Migration) =
        Room.databaseBuilder<LMusicDatabase>(path.toString()).setDriver(driver)
            .setQueryCoroutineContext(Dispatchers.IO).addMigrations(migration).build()

    @Test
    fun realRoom5to6ChangesOnlyTheCandidateAndRetainsPlaylists() = files { old, shadow ->
        createV5(old)
        val bytes = fs.read(old) { readByteString() }
        fs.createDirectory(checkNotNull(shadow.parent))
        fs.copy(old, shadow)
        val trial = room(shadow, MIGRATION_5_6)
        try {
            assertEquals("Preserved playlist", runBlocking { trial.playlistDao().getAll() }.single().title)
        } finally { trial.close() }
        assertEquals(6, version(shadow))
        assertEquals(5, version(old))
        assertEquals(bytes, fs.read(old) { readByteString() })
    }

    @Test
    fun failureAfterExecutingRealMigrationDoesNotTouchTheOriginal() = files { old, shadow ->
        createV5(old)
        val bytes = fs.read(old) { readByteString() }
        fs.createDirectory(checkNotNull(shadow.parent))
        fs.copy(old, shadow)
        val trial = room(shadow, Migration(5, 6) { connection ->
            MIGRATION_5_6.migrate(connection)
            error("Injected failure after migration SQL")
        })
        try { assertFails { runBlocking { trial.playlistDao().getAll() } } }
        finally { trial.close() }
        assertEquals(5, version(old))
        assertEquals(5, version(shadow))
        assertEquals(bytes, fs.read(old) { readByteString() })
    }

    companion object {
        // Statements of the checked-in Room schema 5, not those of the candidate.
        private val v5Tables = listOf(
            "CREATE TABLE IF NOT EXISTS `l_audio` (`raw_id` TEXT NOT NULL, `title` TEXT NOT NULL, `subtitle` TEXT NOT NULL, `media_source_name` TEXT NOT NULL, `extra` TEXT, `available` INTEGER NOT NULL, `song_id` TEXT NOT NULL, PRIMARY KEY(`song_id`))",
            "CREATE TABLE IF NOT EXISTS `playback_failure` (`playbackId` TEXT NOT NULL, `reason` TEXT NOT NULL, `occurredAtMillis` INTEGER NOT NULL, PRIMARY KEY(`playbackId`))",
            "CREATE TABLE IF NOT EXISTS `l_artist` (`artist_id` TEXT NOT NULL, `title` TEXT NOT NULL, `subtitle` TEXT NOT NULL, `extra` TEXT, PRIMARY KEY(`artist_id`))",
            "CREATE TABLE IF NOT EXISTS `l_album` (`album_id` TEXT NOT NULL, `title` TEXT NOT NULL, `subtitle` TEXT NOT NULL, `extra` TEXT, PRIMARY KEY(`album_id`))",
            "CREATE TABLE IF NOT EXISTS `l_genre` (`genre_id` TEXT NOT NULL, `title` TEXT NOT NULL, `subtitle` TEXT NOT NULL, `extra` TEXT, PRIMARY KEY(`genre_id`))",
            "CREATE TABLE IF NOT EXISTS `l_folder` (`folder_id` TEXT NOT NULL, `title` TEXT NOT NULL, `subtitle` TEXT NOT NULL, `extra` TEXT, PRIMARY KEY(`folder_id`))",
            "CREATE TABLE IF NOT EXISTS `m_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `contentId` TEXT NOT NULL, `contentTitle` TEXT NOT NULL, `parentId` TEXT NOT NULL, `parentTitle` TEXT NOT NULL, `duration` INTEGER NOT NULL, `repeatCount` INTEGER NOT NULL, `startTime` INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `l_playlist` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `subTitle` TEXT NOT NULL, `coverUri` TEXT NOT NULL, `mediaIds` TEXT NOT NULL, `createTime` INTEGER NOT NULL, `modifyTime` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `cross_ref_audio_x_artist` (`artist_id` TEXT NOT NULL, `song_id` TEXT NOT NULL, PRIMARY KEY(`artist_id`, `song_id`))",
            "CREATE TABLE IF NOT EXISTS `cross_ref_audio_x_album` (`album_id` TEXT NOT NULL, `song_id` TEXT NOT NULL, PRIMARY KEY(`album_id`, `song_id`))",
            "CREATE TABLE IF NOT EXISTS `cross_ref_audio_x_genre` (`genre_id` TEXT NOT NULL, `song_id` TEXT NOT NULL, PRIMARY KEY(`genre_id`, `song_id`))",
            "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)",
            "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '68f6cd5e0f61efc03b4e9bf5e5ace018')",
        )
    }
}
