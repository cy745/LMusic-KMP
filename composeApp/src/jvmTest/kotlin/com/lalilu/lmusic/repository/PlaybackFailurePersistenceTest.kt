package com.lalilu.lmusic.repository

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.lalilu.lmedia.data.repository.PlaybackFailureRepositoryImpl
import com.lalilu.lmedia.domain.model.MediaKey
import com.lalilu.lmedia.domain.model.PlaybackFailure
import com.lalilu.lmedia.domain.model.PlaybackFailureReason
import com.lalilu.lmusic.impl.LMusicDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals

class PlaybackFailurePersistenceTest {
    @get:Rule
    val directory = TemporaryFolder()

    @Test fun reopeningDatabaseKeepsFailuresAndSuccessfulRetryClearsOnlyItsOwnSong() = runTest {
        val path = directory.root.resolve("library.db").absolutePath
        fun openDatabase() = Room.databaseBuilder<LMusicDatabase>(name = path)
            .setDriver(BundledSQLiteDriver())
            .build()

        val local = MediaKey("local", "42").stableKey
        val remote = MediaKey("remote", "42").stableKey
        val failure = PlaybackFailure(PlaybackFailureReason.Decode, 123L)
        val network = PlaybackFailure(PlaybackFailureReason.Network, 456L)
        val original = openDatabase()
        try {
            PlaybackFailureRepositoryImpl(original).apply {
                record(local, failure)
                record(remote, network)
            }
        } finally {
            original.close()
        }

        val reopened = openDatabase()
        try {
            val repository = PlaybackFailureRepositoryImpl(reopened)
            assertEquals(mapOf(local to failure, remote to network), repository.failures.first())
            repository.clearAfterSuccessfulPlayback(local)
        } finally {
            reopened.close()
        }

        val reopenedAgain = openDatabase()
        try {
            assertEquals(mapOf(remote to network), PlaybackFailureRepositoryImpl(reopenedAgain).failures.first())
        } finally {
            reopenedAgain.close()
        }
    }
}
