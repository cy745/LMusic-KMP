/*
 * Copyright (c) 2026 lalilu. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.lalilu

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.currentWindowSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.computeWindowSizeClass
import kotlin.jvm.JvmName

/**
 * 屏幕尺寸模式枚举
 *
 * 用于区分不同的屏幕尺寸类型，以适配不同的布局策略
 */
enum class ScreenMode {
    /** 手机等小屏设备 */
    Phone,

    /** 平板等大屏设备 */
    Tablet,

    /** 未知状态（窗口尺寸尚未确定） */
    Unknown
}

@Composable
fun currentScreenMode(): ScreenMode {
    val currentWindowSize = currentWindowSize()
    // 宽高任一为0，则认为处于Unknown模式
    if (currentWindowSize.width == 0 || currentWindowSize.height == 0)
        return ScreenMode.Unknown

    val windowClass = currentWindowAdaptiveInfo().windowSizeClass
    val widthLargerThanMedium = windowClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
    val heightLargerThanMedium = windowClass.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)

    return when {
        // 两条边都不为Compat，则认为处于平板模式
        widthLargerThanMedium && heightLargerThanMedium -> ScreenMode.Tablet
        else -> ScreenMode.Phone
    }
}

/**
 * 屏幕模式处理器
 *
 * 确保应用在获取到正确的窗口尺寸后才开始显示 UI。
 *
 * 在窗口尺寸确定之前（如窗口初始化或调整大小时），screenMode 会处于 Unknown 状态，
 * 此时通过 AnimatedVisibility 隐藏内容，避免出现错误的布局闪烁。
 * 当尺寸确定后（宽高都不为 0），才会淡入显示实际的 UI 内容。
 *
 * 使用方式：
 * ```
 * ScreenModeHandler {
 *     // 你的实际 UI 内容
 *     MainScreen()
 * }
 * ```
 *
 * @param content 需要根据屏幕模式显示的 UI 内容
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun ScreenModeHandler(content: @Composable () -> Unit = {}) {
    val screenMode: ScreenMode = currentScreenMode()

    // 只有当screenMode不为Unknown时，才显示实际内容
    AnimatedVisibility(
        modifier = Modifier.fillMaxSize(),
        visible = screenMode != ScreenMode.Unknown,
        enter = fadeIn(),
        exit = fadeOut(),
        content = { content() }
    )
}

/**
 * 判断窗口宽度是否至少达到中等尺寸阈值
 *
 * @return 如果窗口宽度 >= WIDTH_DP_MEDIUM_LOWER_BOUND 返回 true，否则返回 false
 */
fun WindowSizeClass.atLeastMedium(): Boolean {
    return isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
}

/**
 * 判断窗口宽度是否至少达到展开尺寸阈值
 *
 * @return 如果窗口宽度 >= WIDTH_DP_EXPANDED_LOWER_BOUND 返回 true，否则返回 false
 */
fun WindowSizeClass.atLeastExpanded(): Boolean {
    return isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
}

// 只订阅宽度档位变化，避免连续缩放时每个像素都触发调用方重组。
@Composable
private fun currentWidthClass(): WindowSizeClass {
    val windowInfo = LocalWindowInfo.current
    val density = LocalDensity.current
    return remember(windowInfo, density) {
        derivedStateOf {
            val width = with(density) { windowInfo.containerSize.width.toDp() }
            WindowSizeClass.BREAKPOINTS_V2.computeWindowSizeClass(widthDp = width.value, heightDp = 0f)
        }
    }.value
}

// 先选择提供器再求值，允许选中的提供器有意返回 null。
internal fun <T : Any> WindowSizeClass.selectByWidth(
    compact: T,
    medium: T?,
    expanded: T?,
    large: T?,
    extraLarge: T?,
): T = when {
    extraLarge != null && isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXTRA_LARGE_LOWER_BOUND) -> extraLarge
    large != null && isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_LARGE_LOWER_BOUND) -> large
    expanded != null && atLeastExpanded() -> expanded
    medium != null && atLeastMedium() -> medium
    else -> compact
}

/** 与 [adaptiveValue] 使用相同的宽度档位和回退规则。 */
fun Modifier.adaptive(
    compact: @Composable Modifier.() -> Modifier,
    medium: @Composable (Modifier.() -> Modifier)? = null,
    expanded: @Composable (Modifier.() -> Modifier)? = null,
    large: @Composable (Modifier.() -> Modifier)? = null,
    extraLarge: @Composable (Modifier.() -> Modifier)? = null,
) = composed {
    val selected = currentWidthClass().selectByWidth(compact, medium, expanded, large, extraLarge)
    selected(this)
}

/**
 * 按最近一层 [WindowWrapper] 的可用宽度选值，外层使用整个窗口宽度。
 *
 * compact 为默认值，medium、expanded、large、extraLarge 的起点依次为
 * 600、840、1200、1600 dp。未指定的档位沿用最近的较小档位。
 */
@Composable
fun <T> adaptiveValue(
    compact: () -> T,
    medium: (() -> T)? = null,
    expanded: (() -> T)? = null,
    large: (() -> T)? = null,
    extraLarge: (() -> T)? = null,
): State<T> {
    val selected = currentWidthClass().selectByWidth(compact, medium, expanded, large, extraLarge)
    val provider = rememberUpdatedState(selected)
    return remember { derivedStateOf { provider.value() } }
}

/**
 * 为 [Dp] 类型的状态值添加动画支持
 *
 * 此扩展函数允许对 [State<Dp>] 类型的值进行动画过渡，
 * 当状态值发生变化时，会自动应用平滑的动画效果。
 *
 * @param animationSpec 动画规格，控制动画的类型和行为
 *                     默认使用弹簧动画，具有良好的物理特性
 * @param label 动画的标识名称，用于调试和性能分析
 *             默认值为 "DpAnimation"
 * @param finishedListener 动画完成时的回调函数
 *                        接收最终的 [Dp] 值作为参数
 *                        可用于执行动画结束后的操作
 *
 * @return 包含动画值的新 [State<Dp>] 对象
 *         其 [value] 属性会随着时间平滑过渡到目标值
 *
 * 使用示例：
 * ```
 * val animatedSize = someDpState.animated(
 *     animationSpec = tween(durationMillis = 300),
 *     label = "ButtonSizeAnimation"
 * ) { finalValue ->
 *     println("Animation finished with value: $finalValue")
 * }
 * ```
 */
@JvmName("animatedDp")
@Composable
fun State<Dp>.animated(
    animationSpec: AnimationSpec<Dp> = spring(visibilityThreshold = Dp.VisibilityThreshold),
    label: String = "DpAnimation",
    finishedListener: ((Dp) -> Unit)? = null,
): State<Dp> = animateDpAsState(
    targetValue = value,
    animationSpec = animationSpec,
    label = label,
    finishedListener = finishedListener
)

/**
 * 为 [Float] 类型的状态值添加动画支持
 *
 * 此扩展函数允许对 [State<Float>] 类型的值进行动画过渡，
 * 当状态值发生变化时，会自动应用平滑的动画效果。
 *
 * @param animationSpec 动画规格，控制动画的类型和行为
 *                     默认使用弹簧动画，具有良好的物理特性
 * @param label 动画的标识名称，用于调试和性能分析
 *             默认值为 "FloatAnimation"
 * @param finishedListener 动画完成时的回调函数
 *                        接收最终的 [Float] 值作为参数
 */
@JvmName("animatedFloat")
@Composable
fun State<Float>.animated(
    animationSpec: AnimationSpec<Float> = spring(),
    label: String = "FloatAnimation",
    finishedListener: ((Float) -> Unit)? = null,
): State<Float> = animateFloatAsState(
    targetValue = value,
    animationSpec = animationSpec,
    label = label,
    finishedListener = finishedListener
)

/**
 * 填满父布局分配的内容区域，在测量时向后代提供这块区域的 [LocalWindowInfo]。
 * 无界的轴沿用外层窗口尺寸。焦点、键盘等信息仍来自外层窗口。
 *
 * @param modifier 应用于包装器的修饰符
 * @param content 包装的子组件内容，作用域为 [BoxScope]
 */
@Composable
fun WindowWrapper(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val density = LocalDensity.current
    val host = LocalWindowInfo.current
    BoxWithConstraints(modifier.fillMaxSize()) {
        val size = rememberUpdatedState(
            IntSize(
                if (constraints.hasBoundedWidth) constraints.maxWidth else host.containerSize.width,
                if (constraints.hasBoundedHeight) constraints.maxHeight else host.containerSize.height,
            )
        )
        // 保持窗口对象稳定，仅使读取尺寸的组件感知本次测量的变化。
        val contentWindow = remember(host, density) {
            object : WindowInfo by host {
                override val containerSize: IntSize get() = size.value
                override val containerDpSize: DpSize get() = with(density) { containerSize.toSize().toDpSize() }
            }
        }
        CompositionLocalProvider(LocalWindowInfo provides contentWindow) {
            content()
        }
    }
}
