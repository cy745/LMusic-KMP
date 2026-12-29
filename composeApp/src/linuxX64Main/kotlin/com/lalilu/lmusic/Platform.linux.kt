@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic

import androidx.compose.runtime.Composable
import com.compose.sdl.ApplicationScope
import com.compose.sdl.ComposeWindowScope
import com.russhwolf.settings.Settings
import io.github.vinceglb.filekit.FileKit
import kotlinx.cinterop.toKString
import okio.Path.Companion.toPath
import platform.posix.getenv

internal fun initDesktopFiles() = FileKit.init("lmusic")

internal inline fun <T> withWindowDispatcher(create: () -> T): T = create()

@Composable
internal fun ComposeWindowScope.DesktopWindowFrame(app: ApplicationScope, content: @Composable () -> Unit) = content()

actual fun getPlatform(): Platform = object : Platform { override val name = "Linux" }
internal actual fun persistentAppSettings(): Settings = DesktopFileSettings(desktopDataDirectory() / "settings.json")

private fun xdg(key: String, fallback: String) =
    (getenv(key)?.toKString()?.takeIf { it.startsWith('/') }?.toPath()
        ?: checkNotNull(getenv("HOME")?.toKString()).toPath() / fallback) / "lmusic/native"

internal fun desktopDataDirectory() = xdg("XDG_DATA_HOME", ".local/share")
internal fun desktopCacheDirectory() = xdg("XDG_CACHE_HOME", ".cache")
