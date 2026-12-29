package com.lalilu.navigation.smartbar

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.lalilu.animateThemeColor

internal const val SmartBarOpacity = .9f

/** 功能色保留原来的色相，明暗由 SmartBar 统一适配。 */
object SmartBarColors {
    val Sort = Color(0xFF1793FF)
    val Select = Color(0xFF009673)
    val Search = Color(0xFF8BC34A)
    val Locate = Color(0xFF8700FF)
    val SelectAll = Color(0xFF00ACF0)
    val DeselectAll = Color(0xFFFF5100)
    val ToggleTitle = Color(0xFF6E4AC3)
    val AddToPlaylist = Color(0xFF24A800)
    val Favorite = Color(0xFFE64C78)
    val PlayNext = Color(0xFF8759DC)
    val Confirm = Color(0xFF008521)
    val Save = Color(0xFF0074FF)
}

@Composable
fun animateActionColor(color: Color): Color {
    // 使用与 NavigationSmartBar 相同的动画底色。只校正两端无法保证中间帧的对比度。
    val background = animateThemeColor(MaterialTheme.colorScheme.background.copy(alpha = SmartBarOpacity)).value
    val ink = animateThemeColor(color).value
    return remember(ink, background) { readableActionColor(ink, background) }
}

// 半透明底栏背后可能有任意封面，按最不利的底图和最浓的按钮底色计算。
internal fun readableActionColor(color: Color, background: Color): Color {
    val anchor = if (background.luminance() < 0.5f) Color.White else Color.Black
    val bar = background.copy(alpha = SmartBarOpacity).compositeOver(anchor)
    fun readable(ink: Color): Boolean {
        val foreground = ink.luminance()
        val fill = ink.copy(alpha = 0.2f).compositeOver(bar).luminance()
        // 为底栏和按钮两次 8 位合成的舍入误差留出余量，保证实际文字达到 4.5:1。
        return maxOf(foreground, fill) + .05f >= 4.65f * (minOf(foreground, fill) + .05f)
    }
    if (readable(color)) return color
    var low = 0
    var high = 255
    while (high - low > 1) {
        val mid = (low + high) / 2
        if (readable(anchor.copy(alpha = mid / 255f).compositeOver(color))) high = mid else low = mid
    }
    return anchor.copy(alpha = high / 255f).compositeOver(color)
}
