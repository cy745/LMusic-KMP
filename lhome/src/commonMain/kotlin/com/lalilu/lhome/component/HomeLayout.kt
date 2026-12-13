package com.lalilu.lhome.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lalilu.adaptiveValue

internal val HomeMaxWidth = 1200.dp
internal val DailyCardWidth = 250.dp
internal val LatestCardWidth = 120.dp

/** 断点只控制入口列数和滚动提示，横向列表始终按卡片原宽排布。 */
internal enum class HomeLayout(
    val entryColumns: Int,
    val showPaging: Boolean = true,
    val fadeWidth: Dp = 0.dp,
) {
    Compact(2, showPaging = false),
    Medium(2),
    Expanded(3),
    Large(3, fadeWidth = 48.dp),
}

@Composable
internal fun homeLayout(): HomeLayout = adaptiveValue(
    compact = { HomeLayout.Compact },
    medium = { HomeLayout.Medium },
    expanded = { HomeLayout.Expanded },
    large = { HomeLayout.Large },
).value
