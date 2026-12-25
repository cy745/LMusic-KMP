@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic.impl

import com.lalilu.common.kv.KVContext
import com.lalilu.common.kv.testing.InMemoryKVSaver
import com.lalilu.lmedia.domain.model.*
import com.lalilu.lmedia.domain.repository.*
import com.lalilu.lmedia.domain.source.*
import com.lalilu.lplayer.playback.*
import com.lalilu.playback.core.Phase
import kotlinx.cinterop.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.io.files.*
import kotlin.math.abs
import kotlin.test.*

class NativeVlcPlaybackTest {
    @Test fun bundledDecoderPlaysSeeksPausesAndAdvancesQueue() = runBlocking {
        val root = Path(testBase(), "LMusicPlaybackTest", kotlin.random.Random.nextLong().toString())
        SystemFileSystem.createDirectories(root)
        KVContext.registerSaver(InMemoryKVSaver())
        val wav = silentWav()
        val file = Path(root, "原生音频.wav")
        val fixture = writeWav(file, wav)
        val songs = listOf("local", "memory").map { LAudio(id = it, mediaSourceName = "fixture") }
        val source = object : MediaSource {
            override val name = "fixture"
            override val state = MutableStateFlow<SnapshotState>(SnapshotState.Idle)
            override val snapshot = MutableStateFlow<Snapshot?>(null)
            override val contentState = MutableStateFlow(MediaContentState(MediaContentAvailability.Ready))
            override val dataSource = object : MediaDataSource {
                override suspend fun getMedia(song: LAudio) = if (song == songs.first()) MediaData.Url(fixture) else MediaData.Bytes(wav)
            }
        }
        val repository = object : AudioRepository {
            override fun getAudios() = flowOf(songs)
            override fun getAudios(ids: List<String>) = flowOf(songs.filter { it.id in ids })
            override fun getAudio(id: String) = flowOf(songs.find { it.id == id })
            override suspend fun clearUnavailableAudio() {}
        }
        val history = PlaybackHistoryImpl(object : HistoryStorage {
            override fun savedPosition() = 0L
            override fun savePosition(position: Long) {}
        })
        val tracker = object : IPlaybackDataTracker {
            override fun onIsPlayingChanged(isPlaying: Boolean) {}
            override fun onMediaItemTransition(mediaId: String?, title: String?, isRepeating: Boolean, isNormalTransition: Boolean) {}
        }
        val failures = object : PlaybackFailureRepository {
            override val failures = flowOf(emptyMap<String, PlaybackFailure>())
            override suspend fun record(playbackId: String, failure: PlaybackFailure) {}
            override suspend fun clearAfterSuccessfulPlayback(playbackId: String) {}
        }
        val playback = createNativeDesktopPlayback(repository, history, PlatformMediaSource.provide(source), tracker, failures,
            Path(root, "catalog").toString(), Path(root, "cache").toString())
        suspend fun until(label: String, check: () -> Boolean) {
            try { withTimeout(15000) { while (!check()) delay(25) } }
            catch (failure: TimeoutCancellationException) { throw AssertionError("$label: ${playback.core.state.value}", failure) }
        }
        try {
            playback.updatePlaylist(songs, 0, false)
            until("paused preparation") { playback.core.state.value.phase == Phase.ReadyPaused }
            until("decoded duration") { playback.currentDuration.value >= 2900 }
            val duration = playback.currentDuration.value
            assertFalse(playback.isPlaying.value)
            playback.play()
            until("local audio advances") { playback.isPlaying.value && playback.currentPosition() > 350 }
            playback.pause()
            until("native pause") { playback.core.state.value.phase == Phase.ReadyPaused }
            // The shared transport fades down before pausing the device.
            delay(500)
            val paused = playback.currentPosition()
            delay(350)
            assertTrue(abs(playback.currentPosition() - paused) < 200, "Paused clock moved from $paused to ${playback.currentPosition()}")
            playback.seekTo(1500)
            until("paused seek") {
                playback.core.state.value.pendingSeekId == null && abs(playback.currentPosition() - 1500) < 250
            }
            playback.skipToNext()
            until("next prepared") { playback.queue.currentItem() == songs.last() && playback.core.state.value.phase == Phase.ReadyPaused }
            playback.play()
            until("callback audio advances") { playback.isPlaying.value && playback.currentPosition() > 350 }
            until("next track plays after natural completion") {
                playback.queue.currentItem() == songs.first() && playback.isPlaying.value &&
                    playback.currentPosition() in 350L..2000L
            }
            println("Native libVLC: local duration=${duration}ms, pause=${paused}ms, seek=1500ms; memory WAV and automatic next passed")
        } finally {
            playback.stop()
            playback.core.close()
            releaseWav(file)
            removeTestDirectory(root)
        }
    }

    private fun removeTestDirectory(path: Path) {
        if (SystemFileSystem.metadataOrNull(path)?.isDirectory == true) {
            SystemFileSystem.list(path).forEach(::removeTestDirectory)
        }
        SystemFileSystem.delete(path, mustExist = false)
    }

    private fun silentWav(): ByteArray {
        val pcmSize = 3 * 8000 * 2
        val bytes = ByteArray(44 + pcmSize)
        fun tag(offset: Int, value: String) = value.encodeToByteArray().copyInto(bytes, offset)
        fun little(offset: Int, size: Int, value: Int) {
            repeat(size) { bytes[offset + it] = (value ushr (8 * it)).toByte() }
        }
        tag(0, "RIFF"); little(4, 4, pcmSize + 36); tag(8, "WAVE"); tag(12, "fmt ")
        little(16, 4, 16); little(20, 2, 1); little(22, 2, 1); little(24, 4, 8000)
        little(28, 4, 16000); little(32, 2, 2); little(34, 2, 16)
        tag(36, "data"); little(40, 4, pcmSize)
        return bytes
    }
}
