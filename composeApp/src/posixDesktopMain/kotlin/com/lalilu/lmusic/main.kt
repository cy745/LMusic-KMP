package com.lalilu.lmusic

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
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
        withWindowDispatcher {
            Window(onCloseRequest = { exitApplication() }, title = "LMusic", state = state) {
                DesktopContent(this@nativeComposeApp, draggingScrollbar)
            }
        }
    }
}

@Composable
private fun ComposeWindowScope.DesktopContent(
    app: ApplicationScope,
    draggingScrollbar: MutableStateFlow<Boolean>,
) {
    BindDesktopUpdates()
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
