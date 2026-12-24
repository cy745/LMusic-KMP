@file:OptIn(org.jetbrains.compose.resources.ExperimentalResourceApi::class)

package com.lalilu.lmusic.settings

import androidx.compose.animation.core.*
import com.lalilu.lmusic.ANDROID_ICON
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.Dp
import kotlin.io.encoding.Base64
import org.jetbrains.compose.resources.decodeToImageBitmap

@Composable
internal fun UpdateArtwork(side: Dp, busy: Boolean, version: Int) {
    val icon = remember { Base64.decode(ANDROID_ICON).decodeToImageBitmap() }
    val extension by animateFloatAsState(if (busy) .62f else .56f, tween(360))
    val nudge = remember { Animatable(0f) }
    var previous by remember { mutableIntStateOf(version) }
    LaunchedEffect(version) {
        if (previous != version) {
            previous = version
            nudge.animateTo(.12f, tween(210))
        }
        nudge.animateTo(0f, tween(370))
    }
    val angle = if (busy) {
        rememberInfiniteTransition().animateFloat(
            0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing))
        )
    } else null
    val sheen = remember {
        val faint = Color.White.copy(alpha = .015f)
        val light = Color.White.copy(alpha = .17f)
        Brush.sweepGradient(listOf(faint, light, faint, faint, faint, light, faint, faint, faint))
    }
    Box(Modifier.size(side * 1.56f, side), contentAlignment = Alignment.CenterStart) {
        Canvas(Modifier.size(side)) {
            translate(left = size.width * (extension + nudge.value)) {
                val r = size.width / 2
                drawCircle(Color(0xff130e10))
                repeat(7) { i ->
                    drawCircle(Color(0xff443a3d), r * (.96f - .084f * i), style = Stroke(r * .012f))
                }
                rotate(angle?.value ?: 0f) { drawCircle(sheen) }
                drawCircle(Color(0xffffc096), r * .34f)
                drawCircle(Color(0xffef8062), r * .29f, style = Stroke(r * .022f))
                drawCircle(Color(0xfff38966), r * .12f)
                drawCircle(Color(0xffffeed3), r * .09f)
                drawCircle(Color(0xff211315), r * .05f)
            }
        }
        Image(icon, null, Modifier.size(side).clip(RoundedCornerShape(23)))
    }
}

// Keep the action symbols consistent across the native font fallbacks.
@Composable
internal fun ActionGlyph(step: UpdateStep?, modifier: Modifier) {
    val ink = androidx.compose.material3.LocalContentColor.current
    Canvas(modifier) {
        val unit = size.width / 24
        fun line(x: Int, y: Int, endX: Int, endY: Int) =
            drawLine(ink, Offset(x * unit, y * unit), Offset(endX * unit, endY * unit), 2 * unit, StrokeCap.Round)
        when (step) {
            null -> {
                line(5, 19, 19, 5)
                line(6, 5, 19, 5)
                line(19, 5, 19, 18)
            }
            UpdateStep.Offered -> {
                line(12, 3, 12, 15)
                line(7, 10, 12, 15)
                line(12, 15, 17, 10)
                line(3, 14, 3, 20)
                line(3, 20, 21, 20)
                line(21, 20, 21, 14)
            }
            else -> {
                drawArc(ink, 20f, 298f, false, Offset(3 * unit, 3 * unit),
                    size * .75f, style = Stroke(2 * unit, cap = StrokeCap.Round))
                line(14, 7, 19, 7)
                line(19, 7, 19, 2)
            }
        }
    }
}
