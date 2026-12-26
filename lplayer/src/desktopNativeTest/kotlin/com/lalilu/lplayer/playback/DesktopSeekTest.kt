package com.lalilu.lplayer.playback

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class DesktopSeekTest {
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
