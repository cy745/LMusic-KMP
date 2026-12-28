@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic

import androidx.compose.runtime.*
import com.compose.sdl.ComposeNativeWindow
import com.lalilu.lmusic.media.*
import com.lalilu.lplayer.LPlayer
import com.lalilu.lplayer.action.PlayerAction
import com.lalilu.lplayer.core.SystemMediaSnapshot
import com.lalilu.lplayer.core.systemMediaSnapshots
import kotlinx.cinterop.*
import kotlinx.coroutines.flow.combine

internal fun mediaAction(command: UInt, position: Long): PlayerAction? = when (command) {
    LM_PLAY -> PlayerAction.Play
    LM_PAUSE -> PlayerAction.Pause
    LM_TOGGLE -> PlayerAction.PlayOrPause
    LM_PREVIOUS -> PlayerAction.SkipToPrevious
    LM_NEXT -> PlayerAction.SkipToNext
    LM_SEEK -> PlayerAction.SeekTo(position.coerceAtLeast(0))
    else -> null
}

internal data class MediaInfo(val id: String, val title: String, val artist: String, val png: ByteArray?)
internal data class MediaState(val playing: Boolean, val previous: Boolean, val next: Boolean,
    val duration: Long, val position: Long)

internal class MediaPublisher(
    private val info: (MediaInfo?) -> Unit,
    private val state: (MediaState) -> Unit,
) {
    private var last: MediaInfo? = null
    private var progress: MediaState? = null

    fun publish(snapshot: SystemMediaSnapshot, previous: Boolean, next: Boolean, coverId: String?, png: ByteArray?) {
        val current = snapshot.audio?.let {
            MediaInfo(it.playbackId, it.title.ifBlank { "未知歌曲" }, it.subtitle, png?.takeIf { _ -> coverId == it.playbackId })
        }
        if (current != last) {
            last = current
            info(current)
            progress = null
        }
        if (current == null) return
        val duration = snapshot.durationMs.coerceIn(0, Long.MAX_VALUE / 10000)
        val update = MediaState(snapshot.playing, previous, next, duration, snapshot.positionMs.coerceIn(0, duration))
        if (update != progress) {
            state(update)
            progress = update
        }
    }
}

private class MediaSession(window: ComposeNativeWindow) {
    var handle = lm_media_open(window.mediaHandle(), staticCFunction { command: Int, position: Long ->
        mediaAction(command.toUInt(), position)?.action()
        Unit
    })

    val publisher = MediaPublisher(info = { info ->
        handle?.let { session ->
            val png = info?.png
            if (png == null || png.isEmpty()) lm_media_info(session, info?.title, info?.artist, null, 0)
            else png.usePinned { lm_media_info(session, info.title, info.artist, it.addressOf(0), png.size) }
        }
    }, state = { state ->
        handle?.let { lm_media_state(it, state.playing.flag, state.previous.flag, state.next.flag,
            state.duration, state.position) }
    })

    fun close() {
        handle?.let { lm_media_close(it) }
        handle = null
    }
}

private val Boolean.flag get() = if (this) 1 else 0

@Composable
internal fun BindDesktopMedia(window: ComposeNativeWindow, tray: DesktopTray) {
    val session = remember(window) { MediaSession(window) }
    DisposableEffect(session) { onDispose { session.close() } }
    if (session.handle != null || tray.panel != null) BindArtwork(tray, encode = session.handle != null)
    LaunchedEffect(session) {
        if (session.handle == null) return@LaunchedEffect
        val player = LPlayer.instance
        combine(player.systemMediaSnapshots(), player.canSkipPrevious, player.canSkipNext,
            snapshotFlow { tray.artwork }) { snapshot, previous, next, cover ->
            session.publisher.publish(snapshot, previous, next, cover?.id, cover?.png)
        }.collect {}
    }
}
