package com.lalilu.component

import com.lalilu.animateThemeColor
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import kotlinx.coroutines.delay

fun Modifier.trackTooltipPointer(cursor: MutableState<IntOffset>): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            // Observe without consuming the underlying drag, click or long-press gestures.
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Enter || event.type == PointerEventType.Move) {
                event.changes.firstOrNull()?.let { cursor.value = it.position.round() }
            }
        }
    }
}

@Composable
fun PointerTooltip(
    title: String,
    subtitle: String?,
    cursor: State<IntOffset>,
    modifier: Modifier = Modifier,
) {
    var visible by remember(title, subtitle) { mutableStateOf(false) }
    LaunchedEffect(title, subtitle) {
        delay(400)
        visible = true
    }
    if (visible) {
        val density = LocalDensity.current
        val position = remember(density, cursor) {
            with(density) {
                PointerPopupPositionProvider(
                    gap = IntOffset(8.dp.roundToPx(), 16.dp.roundToPx()),
                    margin = 4.dp.roundToPx(),
                ) { cursor.value }
            }
        }
        Popup(popupPositionProvider = position) {
            Surface(
                color = animateThemeColor(MaterialTheme.colorScheme.surfaceContainerHighest).value,
                shape = RoundedCornerShape(7.dp), shadowElevation = 4.dp,
                modifier = modifier.widthIn(max = 256.dp),
            ) { TooltipDescription(title, subtitle, Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) }
        }
    }
}

@Composable
fun TooltipDescription(title: String, subtitle: String?, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(title, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
        subtitle?.let {
            Text(it, fontSize = 11.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
