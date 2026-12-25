package com.lalilu.extensions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * 一条待显示的提示。
 */
data class ToastMessage(val id: Long, val text: String)

/**
 * 轻量提示队列。
 *
 * 原先是 `com.dokar.sonner` 的 `ToasterState`。换成自实现的原因见
 * `docs/desktop-native-migration.md` 第十三节：sonner 没有 mingwX64 变体，
 * 而给它补 target 要连带升级 Kotlin / Compose / AGP / Gradle 整条工具链。
 *
 * 全仓库只用到 `show(message: String)` 一个方法，所以这里的 API 面刻意保持最小。
 */
@Stable
class ToasterState {
    private val items = mutableStateListOf<ToastMessage>()
    private var nextId = 0L

    /** 当前排队中的提示，供 [Toaster] 渲染。 */
    val messages: List<ToastMessage> get() = items

    fun show(message: String) {
        items.add(ToastMessage(id = nextId++, text = message))
    }

    fun dismiss(id: Long) {
        items.removeAll { it.id == id }
    }

    fun dismissAll() {
        items.clear()
    }
}

@Composable
fun rememberToasterState(): ToasterState = remember { ToasterState() }

val LocalToaster = staticCompositionLocalOf<ToasterState?> { null }

var GlobalToaster: ToasterState? = null
    private set

@Composable
fun ProvideLocalToaster(
    toasterState: ToasterState = rememberToasterState(),
    content: @Composable () -> Unit
) {
    val parentToaster = LocalToaster.current

    // 如果父级没有提供，则设置为全局
    if (parentToaster == null) {
        GlobalToaster = toasterState
    }

    CompositionLocalProvider(LocalToaster provides toasterState) {
        content()
    }

    Toaster(
        state = toasterState,
        alignment = Alignment.BottomCenter
    )
}

/**
 * 提示渲染层。铺满父容器但只对齐显示一组卡片，不拦截点击。
 */
@Composable
fun Toaster(
    state: ToasterState,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.BottomCenter,
    durationMillis: Long = 2600L,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        contentAlignment = alignment
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            state.messages.forEach { message ->
                key(message.id) {
                    ToastCard(state = state, message = message, durationMillis = durationMillis)
                }
            }
        }
    }
}

@Composable
private fun ToastCard(
    state: ToasterState,
    message: ToastMessage,
    durationMillis: Long,
) {
    LaunchedEffect(message.id) {
        delay(durationMillis)
        state.dismiss(message.id)
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 6.dp
    ) {
        Text(
            text = message.text,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}
