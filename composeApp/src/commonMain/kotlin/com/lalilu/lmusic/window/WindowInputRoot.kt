package com.lalilu.lmusic.window

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInputModeManager
import com.lalilu.lplayer.screen.LocalPadImmersion
import com.lalilu.lplayer.screen.PadImmersion

/**
 * Native hosts can report Keyboard for mouse clicks. Classify pointer presses as Touch
 * before clickable requests focus so only keyboard focus is highlighted.
 */
@Composable
internal fun WindowInputRoot(content: @Composable BoxScope.() -> Unit) {
    val input = remember { WindowInputModeManager() }
    val rest = remember { PadImmersion() }
    CompositionLocalProvider(LocalInputModeManager provides input, LocalPadImmersion provides rest) {
        Box(
            modifier = rest.observeInput(Modifier.fillMaxSize())
                .pointerInput(input) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type == PointerEventType.Press) input.requestInputMode(InputMode.Touch)
                        }
                    }
                }
                .onPreviewKeyEvent {
                    if (it.type == KeyEventType.KeyDown) input.requestInputMode(InputMode.Keyboard)
                    false
                },
            content = content,
        )
    }
}

private class WindowInputModeManager : InputModeManager {
    override var inputMode by mutableStateOf(InputMode.Keyboard)
        private set

    override fun requestInputMode(inputMode: InputMode): Boolean {
        this.inputMode = inputMode
        return true
    }
}
