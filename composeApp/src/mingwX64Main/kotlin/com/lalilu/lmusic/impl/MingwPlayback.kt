package com.lalilu.lmusic.impl

import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lplayer.playback.PlayableQueue
import com.lalilu.lplayer.playback.PlayableQueueImpl
import com.lalilu.lplayer.playback.Playback
import com.lalilu.lplayer.playback.PlaybackMode
import com.lalilu.lplayer.playback.QueueState
import com.lalilu.lplayer.playback.QueueUpdateRequest
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.koin.core.annotation.Single

/**
 * mingwX64（Windows 原生桌面端）的**静音**播放器实现。
 *
 * 当前阶段 native 桌面端还没有音频输出后端（没有 Media3 / VLC / AVPlayer 可用的产品），
 * 而 `Playback` 是 UI 启动路径上的硬依赖（底部播放条、播放页、列表行都会读它），
 * 缺一个实现 Koin 就起不来。所以这里提供一个"只有状态、没有声音"的实现：
 *
 * - **队列是真的**：选歌、切歌、增删、排序都走 [PlayableQueueImpl]，UI 能正常显示当前歌曲；
 * - **传输控制是空的**：[play] / [pause] / [seekTo] 等什么都不做，也不抛异常；
 * - **播放信息恒为零**：时长、缓冲、播放位置始终是 0 / false，UI 因此显示"未播放 + 未知时长"，
 *   而不是假装在放一首没有声音的歌。
 *
 * 等 native 侧接上真正的音频引擎（例如 miniaudio / SDL3 audio）之后，把这里换成
 * `CorePlayback` + 一个真实的 `PlaybackEngine` 即可，接口层不用动。
 */
class MingwPlayback : Playback {
    /** 没有音频引擎，isPlaying 永远是 false。 */
    private val _isPlaying = MutableStateFlow(false)

    /** 空的错误流：静音实现不会产生播放错误。 */
    private val _errors = MutableSharedFlow<Throwable>(extraBufferCapacity = 8)
    private val _playbackMode = MutableStateFlow(PlaybackMode.SEQUENTIAL)

    /** 引擎上报的原始时长：没有引擎，恒为 0。 */
    private val _currentDuration = MutableStateFlow(0L)

    /** 缓冲位置：本地静音播放没有"缓冲"概念，恒为 0。 */
    private val _currentBufferedPosition = MutableStateFlow(0L)

    /**
     * 播放队列。用 commonMain 里的标准实现，行为与其它平台一致，
     * 上层（列表、播放页、历史）拿到的是一份真正会变的队列。
     */
    override val queue: PlayableQueue = PlayableQueueImpl()

    override val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()
    override val errors: SharedFlow<Throwable> = _errors.asSharedFlow()
    override val playbackMode: StateFlow<PlaybackMode> = _playbackMode.asStateFlow()
    override val currentDuration: StateFlow<Long> = _currentDuration.asStateFlow()
    override val currentBufferedPosition: StateFlow<Long> = _currentBufferedPosition.asStateFlow()

    /** 没有音频时钟，播放位置恒为 0，UI 的进度条因此停在开头。 */
    override fun currentPosition(): Long = 0L

    /* ---------------------------------------------------------------------------------------------
     * 传输控制：全部为空实现（不发声音，也不抛异常）
     * ------------------------------------------------------------------------------------------ */

    override suspend fun play() = Unit

    override suspend fun pause() = Unit

    override suspend fun togglePlayPause() = Unit

    override suspend fun stop() = Unit

    /** 没有可定位的音频流，跳转只是吞掉请求。 */
    override suspend fun seekTo(positionMs: Long) = Unit

    /* ---------------------------------------------------------------------------------------------
     * 队列 / 模式：这些是 UI 真实需要的状态，照常维护
     * ------------------------------------------------------------------------------------------ */

    override suspend fun skipTo(index: Int, start: Boolean) {
        val state = queue.stateSnapshot()
        if (index !in state.list.indices || index == state.index) return
        // start 表示"选中后立刻播放"，静音实现里只把当前项换成它
        queue.update { switchTo(index) }
    }

    override suspend fun skipToNext() {
        val state = queue.stateSnapshot()
        if (state.list.isEmpty()) return
        val next = when (_playbackMode.value) {
            // 队列顺序就是展示顺序；SHUFFLE 的随机序列还没做，先按顺序走一步
            PlaybackMode.SHUFFLE, PlaybackMode.LOOP -> (state.index + 1) % state.list.size
            PlaybackMode.SEQUENTIAL, PlaybackMode.SINGLE_LOOP -> state.index + 1
        }
        if (next in state.list.indices) queue.update { switchTo(next) }
    }

    override suspend fun skipToPrevious() {
        val state = queue.stateSnapshot()
        if (state.list.isEmpty()) return
        val previous = when (_playbackMode.value) {
            PlaybackMode.SHUFFLE, PlaybackMode.LOOP -> (state.index - 1 + state.list.size) % state.list.size
            PlaybackMode.SEQUENTIAL, PlaybackMode.SINGLE_LOOP -> state.index - 1
        }
        if (previous in state.list.indices) queue.update { switchTo(previous) }
    }

    override suspend fun updatePlaylist(playlist: List<LAudio>, startIndex: Int, start: Boolean) {
        if (playlist.isEmpty()) {
            queue.update { clear() }
            return
        }
        val index = if (startIndex in playlist.indices) startIndex else 0
        queue.update { replaceAll(playlist, index) }
    }

    /**
     * 队列编辑。
     *
     * 接口里的默认实现会走 `stop()` + `skipTo()` 这套播放器语义，这里直接落到队列上，
     * 顺带避开 `editQueueWithReceipt` 那个"不支持可恢复编辑"的默认 `error(...)`。
     */
    override suspend fun editQueue(block: QueueUpdateRequest.() -> Unit) {
        editQueueWithReceipt(block) {}
    }

    override suspend fun editQueueWithReceipt(
        block: QueueUpdateRequest.() -> Unit,
        onApplied: (QueueState) -> Unit,
    ) {
        queue.update(block = block)
        onApplied(queue.stateSnapshot())
    }

    override suspend fun setPlaybackMode(mode: PlaybackMode) {
        _playbackMode.value = mode
    }

    /** 没有"播完"这回事，暂停意图记下也不起作用。 */
    override suspend fun setPauseWhenCompletion(cancel: Boolean) = Unit
}

/**
 * mingwX64 的 `Playback` 绑定。
 *
 * 不需要额外依赖：静音实现只维护队列与播放模式，历史 / 数据源等仍然由
 * `PlaybackHistoryImpl`、`HistoryStorageImpl` 等公共定义提供。
 */
@Single(binds = [Playback::class])
fun provideMingwPlayback(): MingwPlayback = MingwPlayback()
