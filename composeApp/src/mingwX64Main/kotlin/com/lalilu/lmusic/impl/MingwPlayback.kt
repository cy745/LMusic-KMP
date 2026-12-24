package com.lalilu.lmusic.impl

import com.lalilu.lmedia.domain.repository.AudioRepository
import com.lalilu.lmedia.domain.repository.PlaybackFailureRepository
import com.lalilu.lmedia.domain.source.PlatformMediaSource
import com.lalilu.lmusic.windowsCacheDirectory
import com.lalilu.lplayer.core.CorePlayback
import com.lalilu.lplayer.playback.*
import org.koin.core.annotation.Single

@Single(binds = [Playback::class])
fun provideMingwPlayback(audioRepository: AudioRepository, history: PlaybackHistory, sources: PlatformMediaSource,
    tracker: IPlaybackDataTracker, failures: PlaybackFailureRepository): CorePlayback =
    createMingwPlayback(audioRepository, history, sources, tracker, failures,
        (windowsCacheDirectory() / "plan-b-catalog").toString(),
        (windowsCacheDirectory() / "plan-b-content").toString())
