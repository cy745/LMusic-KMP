package com.lalilu.component.waterfall

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class WaterfallPlacement {
    private var previousLanes: WaterfallLanes? = null
    private var previousTarget = Offset.Zero
    private var translation by mutableStateOf(Offset.Zero)
    private var animation: Job? = null

    fun offsetFor(lanes: WaterfallLanes, target: Offset, scope: CoroutineScope, animatePlacement: Boolean): Offset {
        val moved = previousLanes != null && previousLanes !== lanes
        val previous = previousTarget
        previousLanes = lanes
        previousTarget = target
        if (!animatePlacement) {
            animation?.cancel()
            animation = null
            translation = Offset.Zero
            return Offset.Zero
        }
        if (!moved) return translation

        val displacement = translation + previous - target
        animation?.cancel()
        translation = displacement
        if (displacement != Offset.Zero) {
            animation = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                animate(1f, 0f, animationSpec = tween(220, easing = LinearOutSlowInEasing)) { fraction, _ ->
                    translation = displacement * fraction
                }
            }
        }
        return translation
    }
}
