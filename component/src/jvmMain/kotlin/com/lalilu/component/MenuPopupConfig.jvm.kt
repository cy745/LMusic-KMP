package com.lalilu.component

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.window.PopupProperties

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun menuPopupConfig(active: Boolean, touchTargets: Boolean) = MenuPopupConfig(
    properties = PopupProperties(
        focusable = active,
        dismissOnBackPress = active,
        dismissOnClickOutside = active,
        consumePointerInputOutside = active && touchTargets,
    ),
    // Desktop routes presses by layer bounds before hit testing its contents.
    // Give the outgoing layer no hit area, but still draw the original panel.
    modifier = if (active) Modifier else Modifier.layout { measurable, constraints ->
        val panel = measurable.measure(constraints)
        layout(0, 0) { panel.place(0, 0) }
    },
)
