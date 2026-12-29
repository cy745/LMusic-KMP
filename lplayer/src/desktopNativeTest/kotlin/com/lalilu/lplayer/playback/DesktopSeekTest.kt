package com.lalilu.lplayer.playback

import com.lalilu.lmedia.domain.source.MediaData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class DesktopSeekTest {
    @Test
    fun oggDetectionHandlesLocalFilesCachedStreamsAndCallbackData() {
        assertTrue(isOggSource(MediaData.Url("C:/Music/song.OGG"), null))
        assertTrue(isOggSource(MediaData.Url("https://example.org/a.oga?x=1#t=12"), null))
        assertFalse(isOggSource(MediaData.Url("https://example.org/a.mp3?title=song.ogg"), null))
        val cached = MediaData.Url("http://127.0.0.1:8000/file/123")
        assertTrue(isOggSource(cached, mapOf("suffix" to ".OGG")))
        assertTrue(isOggSource(cached, mapOf("path" to "/music/a.ogg")))
        assertFalse(isOggSource(cached, mapOf("suffix" to "flac")))
        assertTrue(isOggSource(MediaData.Bytes("OggS\u0000".encodeToByteArray()), null))
        assertFalse(isOggSource(MediaData.Bytes("ID3".encodeToByteArray()), mapOf("suffix" to "ogg")))
    }

    @Test
    fun oggSeekUsesBoundedFractionOnlyForKnownLengths() {
        assertEquals(0.75f, oggSeekFraction(90_000, 120_000))
        assertEquals(0.25f, oggSeekFraction(30_000, 120_000))
        assertEquals(0f, oggSeekFraction(-1, 120_000))
        assertEquals(1f, oggSeekFraction(Long.MAX_VALUE, 120_000))
        assertNull(oggSeekFraction(1, 0))
        assertNull(oggSeekFraction(1, -1))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun unsupportedAndUnsettledSeeksDoNotFailPlayback() = runTest {
        seekVlc(false, { fail("non-seekable") }, { fail("must not wait") })
        var seeks = 0
        seekVlc(true, { seeks++ }, { false })
        assertEquals(1, seeks)
        assertEquals(5000L, testScheduler.currentTime)
        seekVlc(true, { seeks++ }, { true })
        assertEquals(2, seeks)
        assertEquals(5000L, testScheduler.currentTime)
        assertFailsWith<CancellationException> {
            seekVlc(true, {}, { throw CancellationException("track changed") })
        }
    }
}
