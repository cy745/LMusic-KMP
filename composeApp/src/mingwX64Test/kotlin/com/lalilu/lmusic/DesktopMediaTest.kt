@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic

import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmusic.media.*
import com.lalilu.lplayer.action.PlayerAction
import com.lalilu.lplayer.core.SystemMediaSnapshot
import kotlin.test.*

class DesktopMediaTest {
    private val first = LAudio(id = "1", title = "First", subtitle = "Artist", mediaSourceName = "a")
    private val snapshot = SystemMediaSnapshot(first, 3000, 1000, true)
    private val info = mutableListOf<MediaInfo?>()
    private val states = mutableListOf<MediaState>()
    private val session = MediaPublisher({ info.add(it) }, { states.add(it) })

    @Test fun coverMustMatchSourceAndTrackAndClearWithQueue() {
        val second = first.copy(mediaSourceName = "b")
        val png = byteArrayOf(1)
        session.publish(snapshot, false, true, first.playbackId, png)
        assertSame(png, info.last()?.png)
        session.publish(snapshot.copy(audio = second), false, true, first.playbackId, png)
        assertEquals(second.playbackId, info.last()?.id)
        assertNull(info.last()?.png)
        session.publish(snapshot.copy(audio = second), false, true, second.playbackId, png)
        assertSame(png, info.last()?.png)
        session.publish(snapshot.copy(audio = null), false, false, second.playbackId, png)
        assertNull(info.last())
        assertEquals(4, info.size)
        assertEquals(3, states.size)
    }

    @Test fun ticksDoNotRepublishMetadataAndPositionStaysInRange() {
        repeat(2) { session.publish(snapshot, false, true, null, null) }
        assertEquals(1, states.size)
        session.publish(snapshot.copy(positionMs = 4000, playing = false), true, false, null, null)
        assertEquals(MediaState(false, true, false, 3000, 3000), states.last())
        session.publish(snapshot.copy(durationMs = -1), true, false, null, null)
        assertEquals(0L, states.last().position)
        assertEquals(1, info.size)
    }

    @Test fun commandsUseExplicitPlayAndPauseAndMillisecondSeek() {
        assertEquals(PlayerAction.Play, mediaAction(LM_PLAY, 0))
        assertEquals(PlayerAction.Pause, mediaAction(LM_PAUSE, 0))
        assertEquals(PlayerAction.PlayOrPause, mediaAction(LM_TOGGLE, 0))
        assertEquals(PlayerAction.SkipToPrevious, mediaAction(LM_PREVIOUS, 0))
        assertEquals(PlayerAction.SkipToNext, mediaAction(LM_NEXT, 0))
        assertEquals(PlayerAction.SeekTo(1234), mediaAction(LM_SEEK, 1234))
        assertEquals(PlayerAction.SeekTo(0), mediaAction(LM_SEEK, -1))
        assertNull(mediaAction(999u, 0))
    }
}
