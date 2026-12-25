package com.lalilu.lplayer.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalInspectionMode
import com.lalilu.lplayer.LPlayer
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
fun currentPlaybackId(): String? {
    if (LocalInspectionMode.current) return null
    return remember {
        LPlayer.instance.queue.currentItemFlow().map { it?.playbackId }.distinctUntilChanged()
    }.collectAsState(null).value
}
