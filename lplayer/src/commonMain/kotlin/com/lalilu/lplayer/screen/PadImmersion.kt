package com.lalilu.lplayer.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow

// 每个窗口独立计时。桌面由窗口根节点观察输入，包含自绘标题栏；其他宿主直接观察播放页。
val LocalPadImmersion = staticCompositionLocalOf<PadImmersion?> { null }

@Stable
class PadImmersion {
    var quiet by mutableStateOf(false)
        private set
    private var wakeKey: Key? = null
    private var held by mutableStateOf(false)
    private val activity = Channel<Unit>(Channel.CONFLATED)

    private fun wake() {
        quiet = false
        activity.trySend(Unit)
    }

    @Composable
    internal fun Timer(enabled: Boolean) {
        LaunchedEffect(enabled, held) {
            if (!enabled || held) return@LaunchedEffect
            try {
                activity.receiveAsFlow().onStart { emit(Unit) }.collectLatest {
                    delay(10_000L)
                    quiet = true
                }
            } finally {
                quiet = false
                wakeKey = null
            }
        }
    }

    fun observeInput(modifier: Modifier): Modifier = modifier.onPreviewKeyEvent {
        if (it.type == KeyEventType.KeyDown) {
            if (quiet && (it.key == Key.Escape || it.key == Key.Enter || it.key == Key.Spacebar)) {
                wakeKey = it.key
            }
            wake()
        }
        val handled = it.key == wakeKey
        if (handled && it.type == KeyEventType.KeyUp) wakeKey = null
        handled
    }.pointerInput(this) {
        try {
            awaitPointerEventScope {
                var waking = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    when (event.type) {
                        PointerEventType.Press -> {
                            if (quiet) waking = true
                            held = true
                        }
                        PointerEventType.Release -> {
                            if (!held) continue
                            held = event.changes.any { it.pressed }
                        }
                        // 悬停移动不重置计时。完全沉浸时拦住滚轮，避免歌词进入滚动模式。
                        PointerEventType.Move -> if (!waking) continue
                        PointerEventType.Scroll -> if (quiet) {
                            event.changes.forEach { it.consume() }
                            continue
                        }
                        else -> continue
                    }
                    // 唤醒用的第一次轻触不切歌、不定位歌词，也不下拉播放页。
                    if (waking) event.changes.forEach { it.consume() }
                    if (!held) waking = false
                    wake()
                }
            }
        } finally {
            held = false
        }
    }
}

@Composable
fun PadControls(quiet: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = !quiet,
        modifier = modifier,
        enter = fadeIn(tween(230, easing = PadToolEase)),
        exit = fadeOut(tween(400, easing = PadToolEase)),
    ) { content() }
}
