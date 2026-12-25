package com.lalilu.extensions

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.positionInRoot

val SharedEdgeFadeEasing = Easing { t -> t * t * (3f - 2f * t) }

// sharedBounds 会同时绘制源端与目标端，源端也需要使用点击时的渐隐范围。
val LocalOutgoingSharedMap = compositionLocalOf<SharedMap> { emptyMap() }

private const val FadeStart = "_edgeFadeStart"
private const val FadeEnd = "_edgeFadeEnd"

// 以根布局为参照，保证共享元素离开列表时，渐隐仍停在原来的视口边缘。
fun SharedMap.withEdgeFade(opaque: Float, transparent: Float): SharedMap =
    this + mapOf(FadeStart to opaque.toString(), FadeEnd to transparent.toString())

// 快速松手时焦点滚动还未结束。共享层已经脱离列表，首帧需承接原来的遮罩，随后随入场淡出。
@Composable
internal fun Modifier.sharedEdgeFade(
    map: SharedMap,
    scope: AnimatedVisibilityScope,
    outgoing: Boolean = false,
    isMatchFound: () -> Boolean,
): Modifier {
    val opaque = map[FadeStart]?.toFloatOrNull() ?: return this
    val transparent = map[FadeEnd]?.toFloatOrNull() ?: return this
    val from = if (outgoing) EnterExitState.Visible else EnterExitState.PreEnter
    if (scope.transition.currentState != from) return this

    val strength = scope.transition.animateFloat({ tween(120) }, label = "Shared edge fade") {
        if (it == from) 1f else 0f
    }
    val stops = remember { createFadeStops(SharedEdgeFadeEasing, reversed = false) }
    var start by remember { mutableFloatStateOf(opaque) }
    var end by remember { mutableFloatStateOf(transparent) }
    return onPlaced { coordinates ->
        // sharedBounds 在移动的同时会缩放文字，两个端点都需要转换到局部坐标。
        if (outgoing) {
            val root = coordinates.findRootCoordinates()
            start = coordinates.localPositionOf(root, Offset(opaque, 0f)).x
            end = coordinates.localPositionOf(root, Offset(transparent, 0f)).x
        } else {
            val left = coordinates.positionInRoot().x
            start = opaque - left
            end = transparent - left
        }
    }.graphicsLayer {
        compositingStrategy = CompositingStrategy.Offscreen
    }.drawWithCache {
        val mask = Brush.horizontalGradient(
            colorStops = stops,
            startX = start,
            endX = end
        )
        onDrawWithContent {
            drawContent()
            // 首帧组合时配对可能尚未完成，绘制时再判断，避免恢复单个页面时重播渐隐。
            if (isMatchFound() && strength.value > 0f) {
                drawRect(mask, alpha = strength.value, blendMode = BlendMode.DstOut)
            }
        }
    }
}
