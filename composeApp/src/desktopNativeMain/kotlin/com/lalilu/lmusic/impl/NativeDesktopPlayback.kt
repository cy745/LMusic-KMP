package com.lalilu.lmusic.impl

import com.lalilu.lmedia.domain.repository.AudioRepository
import com.lalilu.lmedia.domain.repository.PlaybackFailureRepository
import com.lalilu.lmedia.domain.source.PlatformMediaSource
import com.lalilu.lmusic.desktopCacheDirectory
import com.lalilu.lplayer.core.CorePlayback
import com.lalilu.lplayer.playback.*
import org.koin.core.annotation.Single

@Single(binds = [Playback::class])
fun provideNativeDesktopPlayback(audioRepository: AudioRepository, history: PlaybackHistory, sources: PlatformMediaSource,
    tracker: IPlaybackDataTracker, failures: PlaybackFailureRepository): CorePlayback =
    createNativeDesktopPlayback(audioRepository, history, sources, tracker, failures,
        (desktopCacheDirectory() / "plan-b-catalog").toString(),
        (desktopCacheDirectory() / "plan-b-content").toString())
