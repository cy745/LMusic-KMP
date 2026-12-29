package com.lalilu.lmusic.component.impl


import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.lalilu.lmusic.component.PlayingInfoCard
import com.lalilu.lplayer.LPlayer
import com.lalilu.lplayer.action.PlayerAction
import kotlinx.coroutines.isActive


@Composable
fun PlayingInfoCardImpl(
    feature: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {}
) {
    val currentPlaying = remember { LPlayer.instance.queue.currentItemFlow() }
        .collectAsState(null)
    val isPlaying = LPlayer.instance.isPlaying.collectAsState(false)
    val hasNext = LPlayer.instance.canSkipNext.collectAsState(false)
    val currentDuration = LPlayer.instance.currentDuration.collectAsState(0L)
    val currentPosition = remember { mutableStateOf(0L) }

    val active = com.lalilu.component.LocalWindowActive.current
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (isActive) {
            withFrameMillis {
                currentPosition.value = runCatching { LPlayer.instance.currentPosition() }
                    .getOrElse { 0L }
            }
        }
    }

    PlayingInfoCard(
        modifier = modifier,
        feature = feature,
        durationMs = currentDuration.value,
        onSeek = { PlayerAction.SeekTo(it).action() },
        currentPlaying = { currentPlaying.value },
        currentProgress = {
            val duration = currentDuration.value
            if (duration > 0) (currentPosition.value / duration.toFloat()).coerceIn(0f, 1f) else 0f
        },
        isPlaying = { isPlaying.value },
        hasNext = { hasNext.value },
        onClickPlayPause = { PlayerAction.PlayOrPause.action() },
        onClickNext = { PlayerAction.SkipToNext.action() },
        onClick = onClick,
    )
}
