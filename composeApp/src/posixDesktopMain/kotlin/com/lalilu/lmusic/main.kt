@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import kotlinx.cinterop.reinterpret
import kotlinx.coroutines.delay
import sdl3.SDL_GetWindowFlags
import sdl3.SDL_WINDOW_MINIMIZED
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.rememberWindowState
import coil3.disk.DiskCache
import coil3.network.NetworkFetcher
import coil3.network.ktor3.asNetworkClient
import com.compose.sdl.ApplicationScope
import com.compose.sdl.ComposeWindowScope
import com.compose.sdl.Window
import com.compose.sdl.nativeComposeApp
import com.lalilu.ScreenModeHandler
import com.lalilu.component.scrollbar.ProvideDesktopScrollbars
import com.lalilu.lalbum.screen.LocalResizableAlbumWaterfall
import com.lalilu.lhome.component.LocalDesktopRowPaging
import com.lalilu.lmusic.impl.CoverNetworkClient
import com.lalilu.lmusic.impl.installDesktopImageLoader
import com.lalilu.lmusic.settings.BindDesktopUpdates
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.flow.MutableStateFlow
import org.koin.core.context.startKoin

@OptIn(coil3.annotation.ExperimentalCoilApi::class)
fun main() {
    initDesktopFiles()
    val draggingScrollbar = MutableStateFlow(false)
    val cacheRoot = desktopCacheDirectory()
    startKoin { koinSetup() }
    platformSetupCoil(components = {
        add(NetworkFetcher.Factory(networkClient = {
            val client = HttpClient { install(HttpTimeout) { requestTimeoutMillis = 30_000 } }
            CoverNetworkClient(client.asNetworkClient(), draggingScrollbar)
        }))
    }) {
        diskCache { DiskCache.Builder().directory(cacheRoot / "covers").build() }
    }
    installDesktopImageLoader()
    nativeComposeApp {
        val state = rememberWindowState(width = 1280.dp, height = 800.dp)
        val tray = remember { DesktopTray { exitApplication() } }
        withWindowDispatcher {
            Window(onCloseRequest = tray::closeWindow, visible = !tray.hidden, title = "LMusic", state = state) {
                LaunchedEffect(window, tray.hidden) {
                    val handle = window.rawSdlHandles().window ?: return@LaunchedEffect
                    while (true) {
                        if (tray.hidden) {
                            delay(3000)
                            if (tray.hidden && tray.icon?.isAvailable() != true) tray.restore()
                        } else {
                            // A restore can cancel a pending host check before hidden ever changes.
                            this@nativeComposeApp.enableNextClose(window)
                            tray.minimized = SDL_GetWindowFlags(handle.reinterpret()) and SDL_WINDOW_MINIMIZED != 0uL
                            delay(300)
                        }
                    }
                }
                DesktopSession(tray) { DesktopContent(this@nativeComposeApp, draggingScrollbar) }
            }
            TrayPanel(tray)
        }
    }
}

// desktop-native-window 1.13.0-2 dispatches close only once per WindowInstance.
// Restoring from the tray reuses that instance, including its previous close flag.
@Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")
private fun ApplicationScope.enableNextClose(window: com.compose.sdl.ComposeNativeWindow) {
    (this as? com.compose.sdl.ApplicationScopeImpl)?.runtime?.windows
        ?.firstOrNull { it.facade === window }?.closeDispatched = false
}

@Composable
private fun ComposeWindowScope.DesktopContent(
    app: ApplicationScope,
    draggingScrollbar: MutableStateFlow<Boolean>,
) {
    BindDesktopUpdates { app.exitApplication() }
    CompositionLocalProvider(
        LocalResizableAlbumWaterfall provides true,
        LocalDesktopRowPaging provides true,
    ) {
        ProvideDesktopScrollbars(onDragChanged = { draggingScrollbar.value = it }) {
            AppTheme {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    DesktopWindowFrame(app) {
                        ScreenModeHandler { AppContent(Modifier) }
                    }
                }
            }
        }
    }
}
