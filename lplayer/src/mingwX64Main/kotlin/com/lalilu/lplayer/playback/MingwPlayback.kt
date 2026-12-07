package com.lalilu.lplayer.playback

import com.lalilu.lmedia.domain.repository.AudioRepository
import com.lalilu.lmedia.domain.repository.PlaybackFailureRepository
import com.lalilu.lmedia.domain.source.PlatformMediaSource
import com.lalilu.lplayer.core.*
import com.lalilu.playback.core.OutputCapabilities
import com.lalilu.playback.core.Support
import io.ktor.client.HttpClient
import io.ktor.client.engine.winhttp.WinHttp
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.*

fun createMingwPlayback(audioRepository: AudioRepository, history: PlaybackHistory,
    platformMediaSource: PlatformMediaSource, dataTracker: IPlaybackDataTracker,
    playbackFailureRepository: PlaybackFailureRepository, catalogRoot: String, cacheRoot: String): CorePlayback {
    val scope = CoroutineScope(Dispatchers.IO.limitedParallelism(1) + SupervisorJob())
    val content = NativeContentAccess(scope, platformMediaSource, audioRepository,
        HttpClient(WinHttp) { install(HttpTimeout) { connectTimeoutMillis = 15000; socketTimeoutMillis = 15000; requestTimeoutMillis = 30000 } },
        catalogRoot, cacheRoot, restoreMetadata = { cached ->
            if (cached.isNotEmpty()) restoreNativeCachedMetadata(audioRepository, platformMediaSource, cached)
        }, io = Dispatchers.IO)
    val engine = MingwVlcEngine(scope, content)
    val runtime = EngineAudioRuntime(scope, listOf(engine), volume = { _, gain -> engine.setVolume(gain) },
        canFade = { true }, contentAccess = content)
    PlaybackOutput.report(OutputCapabilities(backend = "libVLC / Windows 系统音频输出",
        original = Support.Unsupported, originalReason = "使用系统混音，未验证独占或位完美输出", gapless = Support.Unknown))
    return CorePlayback(scope, runtime, platformMediaSource, audioRepository, history, dataTracker,
        playbackFailureRepository).also { it.startHistoryPlayback() }
}
