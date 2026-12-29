package com.lalilu.lplayer.core

import com.lalilu.lmedia.content.contentReadFailure

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.Util
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import com.lalilu.playback.core.*
import kotlinx.coroutines.*

/** The native playlist is a bounded execution window, never the application's business queue. */
class Media3CoreRuntime(
    context: Context,
    dataSourceFactory: androidx.media3.datasource.DataSource.Factory? = null,
    private val itemFactory: (LoadTicket, PlayableResource) -> MediaItem = { ticket, resource ->
        MediaItem.Builder().setMediaId("${ticket.key.source.length}:${ticket.key.source}${ticket.key.id}").setUri(resource.uri).build()
    },
    private val gain: Float = 1f,
    renderersFactory: androidx.media3.exoplayer.RenderersFactory? = null,
    private val cachedBufferTimeline: CachedBufferTimeline? = null,
    private val contentAccess: PlaybackContentAccess? = null,
) : PreloadingAudioRuntime {
    override var onEvent: ((RuntimeEvent) -> Unit)? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val player = ExoPlayer.Builder(context.applicationContext,
        renderersFactory ?: ContinuousAudioRenderersFactory(context))
        .apply {
            val factory = dataSourceFactory ?: DefaultDataSource.Factory(context.applicationContext)
            val extractors = cachedBufferTimeline?.extractors ?: DefaultExtractorsFactory()
            val fallback = DefaultMediaSourceFactory(factory, extractors)
            // The FLAC extension queues decoded PCM. Media3 checks load control in compressed
            // bytes, so its default 1 MiB interval can expand beyond the heap on silent tracks.
            fun progressive() = ProgressiveMediaSource.Factory(factory, extractors)
                .setContinueLoadingCheckIntervalBytes(8 * 1024)
            val ordinary = progressive()
            val cached = progressive().setLoadErrorHandlingPolicy(ContentLoadErrorPolicy())
            setMediaSourceFactory(object : MediaSource.Factory by fallback {
                override fun createMediaSource(item: MediaItem): MediaSource {
                    val config = item.localConfiguration ?: return fallback.createMediaSource(item)
                    return when {
                        config.uri.scheme == "lmusic-content" -> cached
                        Util.inferContentTypeForUriAndMimeType(config.uri, config.mimeType) == C.CONTENT_TYPE_OTHER -> ordinary
                        else -> fallback
                    }.createMediaSource(item)
                }
            })
        }
        .build().apply { preloadConfiguration = ExoPlayer.PreloadConfiguration(5_000_000) }
    private var owner: LoadTicket? = null
    private var loaded: LoadTicket? = null
    private var staged: NextPlan? = null
    private var deferredNext: Pair<NextPlan, PlayableResource>? = null
    private var awaitingConfirmation: NextPlan? = null
    private var listener: Player.Listener? = null
    private var transition: Job? = null
    private var fade: Job? = null
    private var pendingLoad: Job? = null
    private var desiredPlaying = false
    private val pendingSeeks = ArrayDeque<Long>()
    private var prepared = false
    private var preparationTimeout: Job? = null

    init {
        player.volume = gain
        scope.launch {
            while (isActive) {
                delay(100)
                appendDeferredNext()
                val ticket = loaded ?: continue
                if (ticket == owner && prepared) onEvent?.invoke(RuntimeEvent.Position(ticket, player.currentPosition, duration(),
                    cachedBufferTimeline?.bufferedPosition(player.currentMediaItem?.localConfiguration?.uri.toString(),
                        player.currentPosition, duration(), player.bufferedPosition) ?: player.bufferedPosition))
            }
        }
    }

    override fun confirmNext(plan: NextPlan) {
        if (awaitingConfirmation == plan) awaitingConfirmation = null
    }

    override fun cancelNext() {
        awaitingConfirmation?.let { plan ->
            // A policy command won the race with native boundary delivery. Stop that uncommitted
            // successor and let the core traverse from the completed item under its newest policy.
            awaitingConfirmation = null
            fade?.cancel()
            player.pause()
            player.volume = 0f
            onEvent?.invoke(RuntimeEvent.Ended(plan.from))
        }
        deferredNext = null
        staged = null
        // Setting the boundary guard is synchronous on the application thread, before native removal.
        player.pauseAtEndOfMediaItems = true
        val index = player.currentMediaItemIndex
        if (index >= 0 && player.mediaItemCount > index + 1) player.removeMediaItems(index + 1, player.mediaItemCount)
    }

    override fun stageNext(plan: NextPlan, resource: PlayableResource) {
        if (plan.from != owner || plan.from != loaded || !prepared) return
        cancelNext()
        deferredNext = plan to resource
        appendDeferredNext()
    }

    private fun appendDeferredNext() {
        val (plan, resource) = deferredNext ?: return
        if (plan.from != owner || plan.from != loaded || !prepared) return
        if (contentAccess?.canPreloadAfter(player.currentMediaItem?.localConfiguration?.uri.toString()) == false) return
        deferredNext = null
        try {
            staged = plan
            player.addMediaItem(itemFactory(plan.next, resource).buildUpon().setTag(plan).build())
            player.pauseAtEndOfMediaItems = !desiredPlaying
        } catch (error: Exception) {
            cancelNext()
            co.touchlab.kermit.Logger.w("Deferred next-song preparation failed", error)
        }
    }

    override fun silence(next: LoadTicket?) {
        contentAccess?.selectCurrent(null)
        owner = next
        desiredPlaying = false
        pendingLoad?.cancel()
        preparationTimeout?.cancel()
        fade?.cancel()
        transition?.cancel()
        listener?.let(player::removeListener)
        listener = null
        cancelNext()
        loaded = null
        prepared = false
        pendingSeeks.clear()
        transition = scope.launch {
            if (player.isPlaying) ramp(0f, VolumeTransition.TrackChange)
            player.stop()
            player.clearMediaItems()
        }
    }

    override fun prepare(ticket: LoadTicket, resource: PlayableResource) {
        if (ticket != owner) return
        pendingLoad?.cancel()
        pendingLoad = scope.launch {
            transition?.join()
            if (ticket != owner) return@launch
            contentAccess?.selectCurrent(resource.uri)
            loaded = ticket
            prepared = false
            val callback = object : Player.Listener {
                private var ended = false
                private fun valid() = listener === this && loaded == owner
                private fun advance() {
                    val plan = staged ?: return
                    if (!valid() || plan.from != loaded || player.currentMediaItem?.localConfiguration?.tag != plan) return
                    staged = null
                    contentAccess?.selectCurrent(player.currentMediaItem?.localConfiguration?.uri.toString())
                    awaitingConfirmation = plan
                    loaded = plan.next
                    owner = plan.next
                    ended = false
                    prepared = player.playbackState == Player.STATE_READY
                    pendingSeeks.clear()
                    player.pauseAtEndOfMediaItems = true
                    if (!desiredPlaying) player.pause()
                    onEvent?.invoke(RuntimeEvent.Transitioned(plan, duration(), player.currentPosition, player.isPlaying))
                    // Retire only the consumed prefix. The continuous sink and current decoder remain alive.
                    player.removeMediaItems(0, player.currentMediaItemIndex)
                }
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) advance()
                }
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (!valid()) return
                    val active = loaded ?: return
                    if (!playWhenReady && (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS || reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)) {
                        desiredPlaying = false
                        onEvent?.invoke(RuntimeEvent.PausedBySystem(active))
                    } else if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && !ended) {
                        // No authorized successor (or pause-at-end): expose the actual boundary to the core.
                        ended = true
                        onEvent?.invoke(RuntimeEvent.Ended(active))
                    }
                }
                override fun onPlaybackSuppressionReasonChanged(reason: Int) {
                    if (valid() && reason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) loaded?.let { onEvent?.invoke(RuntimeEvent.Suppressed(it)) }
                }
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (!valid()) return
                    advance()
                    val active = loaded ?: return
                    when (playbackState) {
                        Player.STATE_READY -> {
                            if (!prepared) {
                                prepared = true
                                preparationTimeout?.cancel()
                                onEvent?.invoke(RuntimeEvent.Prepared(active, duration()))
                            }
                            if (player.isPlaying) onEvent?.invoke(RuntimeEvent.Started(active))
                        }
                        Player.STATE_BUFFERING -> onEvent?.invoke(RuntimeEvent.Buffering(active))
                        Player.STATE_ENDED -> if (!ended) {
                            ended = true
                            onEvent?.invoke(RuntimeEvent.Ended(active))
                        }
                    }
                }
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (valid() && isPlaying) {
                        advance()
                        loaded?.let { onEvent?.invoke(RuntimeEvent.Started(it)) }
                    }
                }
                override fun onPlayerError(error: PlaybackException) {
                    if (valid()) {
                        advance()
                        preparationTimeout?.cancel()
                        loaded?.let { onEvent?.invoke(RuntimeEvent.Failed(it, error.contentReadFailure()?.message ?: error.message ?: error.errorCodeName)) }
                    }
                }
                override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                    if (!valid()) return
                    if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) { advance(); return }
                    if (reason != Player.DISCONTINUITY_REASON_SEEK) return
                    val seek = pendingSeeks.removeFirstOrNull() ?: return
                    ended = false
                    loaded?.let { onEvent?.invoke(RuntimeEvent.SeekSettled(it, seek, newPosition.positionMs)) }
                }
            }
            listener = callback
            player.addListener(callback)
            player.playWhenReady = false
            player.volume = 0f
            player.setMediaItem(itemFactory(ticket, resource).buildUpon().setTag(ticket).build())
            player.prepare()
            preparationTimeout = scope.launch {
                delay(30_000)
                if (ticket == owner && !prepared) onEvent?.invoke(RuntimeEvent.Failed(ticket, "Media preparation timed out"))
            }
        }
    }

    override fun setPlaying(ticket: LoadTicket, playing: Boolean, transition: VolumeTransition) {
        if (ticket != owner && ticket != awaitingConfirmation?.from) return
        val unchangedIntent = desiredPlaying == playing
        desiredPlaying = playing
        player.pauseAtEndOfMediaItems = !playing || staged == null
        if ((ticket != loaded && ticket != awaitingConfirmation?.from) || !prepared) return
        if (unchangedIntent && fade?.isActive == true && transition != VolumeTransition.Immediate) return
        fade?.cancel()
        if (playing) {
            if (transition == VolumeTransition.Immediate) player.volume = gain
            player.play()
            if (player.isPlaying) loaded?.let { onEvent?.invoke(RuntimeEvent.Started(it)) }
            if (transition != VolumeTransition.Immediate) fade = scope.launch { ramp(gain, transition) }
        } else if (transition == VolumeTransition.Immediate || !player.isPlaying) {
            // No audible output to fade while buffered/suppressed. Revoke native auto-resume now.
            // Reissuing pause when the system already paused also changes Media3's reason and
            // can cause a focus-loss -> core pause -> native pause notification feedback loop.
            if (player.playWhenReady) player.pause()
            player.volume = 0f
        } else {
            fade = scope.launch {
                ramp(0f, transition)
                if (!desiredPlaying && player.playWhenReady) player.pause()
            }
        }
    }

    override fun bufferedPositionAt(ticket: LoadTicket, positionMs: Long): Long {
        if (ticket != owner || ticket != loaded) return positionMs
        val nativeEnd = if (positionMs in player.currentPosition..player.bufferedPosition) player.bufferedPosition else positionMs
        return cachedBufferTimeline?.bufferedPosition(player.currentMediaItem?.localConfiguration?.uri.toString(),
            positionMs, duration(), nativeEnd) ?: nativeEnd
    }

    override fun seek(ticket: LoadTicket, seekId: Long, positionMs: Long) {
        if (ticket != owner || ticket != loaded || !prepared) return
        if (player.currentPosition == positionMs) onEvent?.invoke(RuntimeEvent.SeekSettled(ticket, seekId, player.currentPosition))
        else { pendingSeeks.addLast(seekId); player.seekTo(positionMs) }
    }

    private fun duration() = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0
    private suspend fun ramp(target: Float, transition: VolumeTransition) =
        rampVolume(player.volume, target, transition) { player.volume = it }
    override fun release() {
        contentAccess?.selectCurrent(null)
        onEvent = null
        scope.cancel()
        player.release()
    }
}
