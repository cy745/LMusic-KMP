@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.compose.sdl.*
import com.lalilu.common.kv.KVContext
import com.lalilu.common.settings.SettingsGroup
import com.lalilu.common.settings.settingsGroup
import com.lalilu.component.LocalWindowActive
import com.lalilu.lmusic.deeplink.PlayerBottomSheetCommand
import com.lalilu.lmusic.deeplink.PlayerBottomSheetController
import com.lalilu.lplayer.LPlayer
import com.lalilu.lplayer.action.PlayerAction
import com.lalilu.lplayer.screen.LocalPlaybackWhileUnfocused
import com.lalilu.navigation.AppRouter
import kotlinx.cinterop.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.core.annotation.Factory
import org.koin.core.annotation.Named
import sdl3.*
import kotlin.math.roundToInt

private object DesktopPreferences : KVContext("desktop") {
    val background = obtain("closeToTray", true)
}

@Factory
@Named("settings_desktop")
fun desktopSettings(): SettingsGroup = settingsGroup(
    key = "desktop", order = 6, title = { "桌面窗口" },
) {
    switch(
        kv = DesktopPreferences.background,
        title = { "关闭窗口后继续在后台运行" },
        summary = { "可从系统托盘或菜单栏恢复窗口。托盘不可用时关闭将退出 LMusic。" },
    )
}

internal interface TrayIcon {
    suspend fun isAvailable(): Boolean
    fun tooltip(text: String)
    fun close()
    suspend fun prepareHide(): Boolean = isAvailable()
    fun restored() {}
}

// A timeout is not evidence that the desktop has lost its indicator host.
// Retry only inconclusive probes, with a bounded fallback for a broken session bus.
internal suspend fun probeTrayHost(query: suspend () -> Int): Boolean {
    repeat(3) { attempt ->
        if (attempt > 0) delay(100)
        val status = query()
        if (status >= 0) return status != 0
    }
    return false
}

internal class DesktopTray(val exit: () -> Unit) {
    lateinit var actions: CoroutineScope
    var artwork by mutableStateOf<TrayArtwork?>(null)
    var main: ComposeNativeWindow? = null
    var icon: TrayIcon? = null
    var hidden by mutableStateOf(false)
        private set
    var minimized by mutableStateOf(false)
    var panel by mutableStateOf<PanelBounds?>(null)

    private var closing: Job? = null

    fun closeWindow() {
        if (closing?.isActive == true || hidden) return
        val current = icon
        if (main == null || current == null || !DesktopPreferences.background.value) return exit()
        // Windows and macOS finish inline. Linux can suspend while querying D-Bus.
        closing = actions.launch(start = CoroutineStart.UNDISPATCHED) {
            val ready = current.prepareHide()
            if (icon !== current) return@launch
            val window = main?.rawSdlHandles()?.window
            if (!ready || window == null || !SDL_HideWindow(window.reinterpret())) exit()
            else hidden = true
        }
    }

    fun restore() {
        closing?.cancel()
        panel = null
        val window = main?.rawSdlHandles()?.window?.reinterpret<cnames.structs.SDL_Window>() ?: return
        hidden = false
        icon?.restored()
        SDL_ShowWindow(window)
        if (SDL_GetWindowFlags(window) and SDL_WINDOW_MINIMIZED != 0uL) SDL_RestoreWindow(window)
        SDL_RaiseWindow(window)
    }

    fun settings(playerSheet: PlayerBottomSheetController) {
        restore()
        // The panel scope is disposed on restore. Collapse from the main window instead.
        actions.launch { playerSheet.execute(PlayerBottomSheetCommand.Collapse) }
        AppRouter.route("/settings").jump()
    }

    fun togglePlayback() {
        if (LPlayer.instance.queue.currentItem() != null) PlayerAction.PlayOrPause.action()
    }

    fun openPanel() = memScoped {
        val x = alloc<FloatVar>()
        val y = alloc<FloatVar>()
        SDL_GetGlobalMouseState(x.ptr, y.ptr)
        val point = alloc<SDL_Point>()
        point.x = x.value.roundToInt()
        point.y = y.value.roundToInt()
        val display = SDL_GetDisplayForPoint(point.ptr)
        val work = alloc<SDL_Rect>()
        if (!SDL_GetDisplayUsableBounds(display, work.ptr)) return@memScoped restore()
        panel = panelBounds(point.x, point.y, work.x, work.y, work.w, work.h, panelScale(display))
    }
}

internal const val TRAY_PANEL_WIDTH = 310
internal const val TRAY_CORNER_RADIUS = 17

internal data class PanelBounds(val x: Int, val y: Int, val width: Int, val height: Int, val scale: Float)

internal fun panelBounds(x: Int, y: Int, left: Int, top: Int, width: Int, height: Int, dpi: Float): PanelBounds {
    val scale = minOf(dpi.takeIf { it > 0 } ?: 1f, width.toFloat() / TRAY_PANEL_WIDTH, height / 366f)
    val w = (TRAY_PANEL_WIDTH * scale).roundToInt()
    val h = (366 * scale).roundToInt()
    val gap = (10 * scale).roundToInt().coerceAtMost(minOf(width - w, height - h) / 2)
    val origin = if (y - top < height / 2) y + gap else y - gap - h
    return PanelBounds(
        (x - w / 2).coerceIn(left + gap, left + width - gap - w),
        origin.coerceIn(top + gap, top + height - gap - h), w, h, scale,
    )
}

@Composable
internal fun ComposeWindowScope.DesktopSession(tray: DesktopTray, content: @Composable () -> Unit) {
    val icon = remember(window) { createTrayIcon(window, tray) }
    val scope = rememberCoroutineScope()
    BindDesktopMedia(window, tray)
    DisposableEffect(window) {
        tray.actions = scope
        tray.main = window
        tray.icon = icon
        onDispose {
            tray.main = null
            tray.icon = null
            icon.close()
        }
    }
    LaunchedEffect(icon) {
        LPlayer.instance.queue.currentItemFlow().collect { song ->
            icon.tooltip(if (song == null) "LMusic" else listOf(song.title, song.subtitle)
                .filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "LMusic" })
        }
    }
    val active = !tray.hidden && !tray.minimized
    CompositionLocalProvider(
        LocalWindowActive provides active,
        LocalPlaybackWhileUnfocused provides true,
    ) {
        Box(Modifier.fillMaxSize().drawWithContent { if (active) drawContent() }) { content() }
    }
}

@Composable
internal fun ApplicationScope.TrayPanel(tray: DesktopTray) {
    val bounds = tray.panel ?: return
    val dismiss = remember { { tray.panel = null } }
    key(bounds) {
        val state = rememberWindowState(
            position = WindowPosition.Absolute(bounds.x.dp, bounds.y.dp),
            width = bounds.width.dp, height = bounds.height.dp,
        )
        Window(
            title = "LMusic", state = state, onCloseRequest = dismiss,
            undecorated = true, transparent = true, resizable = false, alwaysOnTop = true,
            gpu = panelGpu(),
            onPreviewKeyEvent = {
                (it.key == Key.Escape && it.type == KeyEventType.KeyDown).also { escape -> if (escape) dismiss() }
            },
        ) {
            DisposableEffect(window) {
                configurePanel(window)
                onDispose {}
            }
            LaunchedEffect(window) {
                val handle = window.rawSdlHandles().window ?: return@LaunchedEffect
                SDL_RaiseWindow(handle.reinterpret())
                // Wait for activation before treating focus loss as an outside click.
                var attempts = 0
                while (SDL_GetKeyboardFocus() != handle && attempts++ < 15) delay(40)
                while (SDL_GetKeyboardFocus() == handle) delay(60)
                dismiss()
            }
            CompositionLocalProvider(LocalDensity provides Density(bounds.scale * window.pixelDensity)) {
                TrayContent(tray)
            }
        }
    }
}
