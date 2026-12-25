@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic

import com.russhwolf.settings.Settings
import io.github.vinceglb.filekit.FileKit
import kotlinx.cinterop.toKString
import okio.Path.Companion.toPath
import platform.posix.getenv

internal fun initDesktopFiles() = FileKit.init("lmusic")
actual fun getPlatform(): Platform = object : Platform { override val name = "Linux" }
internal actual fun persistentAppSettings(): Settings = LinuxSettings(desktopDataDirectory() / "settings.json")

private fun xdg(key: String, fallback: String) =
    (getenv(key)?.toKString()?.takeIf { it.startsWith('/') }?.toPath()
        ?: checkNotNull(getenv("HOME")?.toKString()).toPath() / fallback) / "lmusic/native"

internal fun desktopDataDirectory() = xdg("XDG_DATA_HOME", ".local/share")
internal fun desktopCacheDirectory() = xdg("XDG_CACHE_HOME", ".cache")
