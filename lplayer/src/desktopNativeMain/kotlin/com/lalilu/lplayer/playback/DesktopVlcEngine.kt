@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.experimental.ExperimentalNativeApi::class)

package com.lalilu.lplayer.playback

import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmedia.domain.source.MediaData
import com.lalilu.lplayer.core.NativeContentAccess
import com.lalilu.lplayer.libvlc.*
import kotlinx.cinterop.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.abs

// libvlc_state_t in the bundled libVLC 3 ABI.
private const val OPENING = 1
private const val BUFFERING = 2
private const val PLAYING = 3
private const val PAUSED = 4
private const val ENDED = 6
private const val ERROR = 7
private val scheme = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")
private val library by lazy { checkNotNull(lm_vlc_open()) { "Cannot load libVLC 3" } }

// The cache proxy URL has no extension. Keep the original format hint for these streams.
internal fun isOggSource(source: MediaData, extra: Map<String, String>?): Boolean {
    fun String?.isOggPath(): Boolean {
        val path = this?.substringBefore('?')?.substringBefore('#') ?: return false
        return path.endsWith(".ogg", true) || path.endsWith(".oga", true)
    }
    return when (source) {
        is MediaData.Bytes -> source.bytes.run {
            size >= 4 && this[0] == 0x4f.toByte() && this[1] == 0x67.toByte() &&
                this[2] == 0x67.toByte() && this[3] == 0x53.toByte()
        }
        is MediaData.Url -> source.url.isOggPath() || extra?.get("path").isOggPath() ||
            extra?.get("suffix")?.trim()?.removePrefix(".")?.lowercase() in setOf("ogg", "oga")
    }
}

internal fun oggSeekFraction(targetMs: Long, durationMs: Long): Float? =
    if (durationMs > 0) (targetMs.coerceIn(0, durationMs).toDouble() / durationMs).toFloat() else null

// A stream may reject a seek or land on a distant keyframe. Keep playing at the actual position.
internal suspend fun seekVlc(seekable: Boolean, seek: () -> Unit, settled: () -> Boolean) {
    if (!seekable) return
    seek()
    withTimeoutOrNull(5000) {
        while (!settled()) delay(20)
    }
}

/** The runtime serializes all transport and observation calls on the playback dispatcher. */
internal class DesktopVlcEngine(
    private val scope: CoroutineScope,
    private val content: NativeContentAccess? = null,
) : PlaybackEngine {
    override val state = MutableStateFlow(PlaybackEngineState.EMPTY)
    override var onEvent: (suspend (PlaybackEngineEvent) -> Unit)? = null
    private var instance: COpaquePointer? = null
    private var player: COpaquePointer? = null
    private var callback: VlcCallbackSource? = null
    private var watch: Job? = null
    private var data: MediaData? = null
    private var seekByPosition = false
    private var volume = 1f

    override fun canHandle(mediaData: MediaData, audio: LAudio) = true

    override suspend fun load(mediaData: MediaData, audio: LAudio) {
        release()
        state.value = PlaybackEngineState(isLoading = true)
        try {
            val api = library.pointed
            val vlc = checkNotNull(lm_vlc_instance(library)) { "VLC audio plugins could not be initialized" }
            instance = vlc
            data = mediaData
            seekByPosition = kotlin.native.Platform.osFamily == kotlin.native.OsFamily.WINDOWS &&
                isOggSource(mediaData, audio.extra)
            val source = when (mediaData) {
                is MediaData.Bytes -> VlcCallbackSource(mediaData.bytes)
                is MediaData.Url -> content?.takeIf { it.descriptor(mediaData.url) != null }
                    ?.let { VlcCallbackSource(it, mediaData.url) }
            }
            callback = source
            val media = checkNotNull(memScoped {
                if (source != null) {
                    api.media_new_callbacks_fn!!(vlc, VlcCallbackSource.open, VlcCallbackSource.read,
                        VlcCallbackSource.seek, VlcCallbackSource.close, source.opaque)
                } else {
                    val url = (mediaData as MediaData.Url).url
                    if (scheme.containsMatchIn(url)) api.media_new_location_fn!!(vlc, url.cstr.ptr)
                    else api.media_new_path_fn!!(vlc, (if (kotlin.native.Platform.osFamily == kotlin.native.OsFamily.WINDOWS) url.replace('/', '\\') else url).cstr.ptr)
                }
            }) { "VLC rejected the audio source" }
            val native = try {
                memScoped { api.media_add_option_fn!!(media, ":start-paused".cstr.ptr) }
                checkNotNull(api.media_player_new_from_media_fn!!(media)) { "Cannot create VLC audio player" }
            } finally { api.media_release_fn!!(media) }
            player = native
            setVolume(volume)
            check(api.media_player_play_fn!!(native) == 0) { "VLC could not open the audio" }
            watch = scope.launch { observe(native) }
        } catch (failure: Throwable) {
            release()
            state.value = PlaybackEngineState(error = failure.message ?: "VLC initialization failed")
            throw failure
        }
    }

    private suspend fun observe(native: COpaquePointer) {
        val api = library.pointed
        var ready = false
        while (currentCoroutineContext().isActive) {
            val status = api.media_player_get_state_fn!!(native)
            if (status == ERROR || (!ready && status == ENDED)) {
                val error = "VLC could not decode the audio"
                state.value = state.value.copy(isLoading = false, isPlaying = false, error = error)
                return
            }
            if (status == ENDED) {
                state.value = state.value.copy(isPlaying = false)
                onEvent?.invoke(PlaybackEngineEvent.Completion)
                return
            }
            if (!ready && api.audio_get_track_fn!!(native) >= 0) {
                // Seekable files may briefly report PLAYING on the way to :start-paused.
                ready = status == PAUSED || (status == PLAYING && api.media_player_can_pause_fn!!(native) == 0)
            }
            val position = currentPosition()
            val duration = api.media_player_get_length_fn!!(native).coerceAtLeast(0)
            state.value = PlaybackEngineState(
                isLoading = !ready || status == OPENING || status == BUFFERING,
                isPlaying = status == PLAYING,
                position = position,
                duration = duration,
                bufferedPosition = bufferedPositionAt(position),
            )
            delay(50)
        }
    }

    override suspend fun play() { player?.let { library.pointed.media_player_set_pause_fn!!(it, 0) } }
    override suspend fun pause() { player?.let { library.pointed.media_player_set_pause_fn!!(it, 1) } }
    override suspend fun stop() { pause(); seekTo(0) }

    override suspend fun seekTo(positionMs: Long) {
        val native = player ?: return
        val target = positionMs.coerceAtLeast(0)
        val api = library.pointed
        seekVlc(
            seekable = api.media_player_is_seekable_fn!!(native) != 0,
            seek = {
                // VLC 3 can use Vorbis nominal bitrate for time seeks and overshoot even past EOF.
                val fraction = if (seekByPosition) oggSeekFraction(target, api.media_player_get_length_fn!!(native)) else null
                if (fraction != null) api.media_player_set_position_fn!!(native, fraction)
                else api.media_player_set_time_fn!!(native, target)
            },
            settled = { player != native || abs(currentPosition() - target) <= 500 },
        )
    }

    fun setVolume(value: Float) {
        volume = value.coerceIn(0f, 1f)
        player?.let { library.pointed.audio_set_volume_fn!!(it, (volume * 100).toInt()) }
    }

    override fun currentPosition() = player?.let { library.pointed.media_player_get_time_fn!!(it).coerceAtLeast(0) } ?: 0L
    override fun bufferedPositionAt(positionMs: Long): Long =
        if (callback != null && data?.let { content?.canPreloadAfter(it) } == true)
            maxOf(positionMs, state.value.duration) else positionMs

    override suspend fun release() {
        watch?.cancel()
        watch = null
        callback?.job?.cancel()
        player?.let {
            library.pointed.media_player_stop_fn!!(it)
            library.pointed.media_player_release_fn!!(it)
        }
        player = null
        callback?.dispose()
        callback = null
        instance?.let { library.pointed.release_fn!!(it) }
        instance = null
        data = null
        state.value = PlaybackEngineState.EMPTY
    }
}
