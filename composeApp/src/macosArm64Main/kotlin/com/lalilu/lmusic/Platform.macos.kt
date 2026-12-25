package com.lalilu.lmusic

import com.russhwolf.settings.NSUserDefaultsSettings
import com.russhwolf.settings.Settings
import okio.Path.Companion.toPath
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSUserDefaults

@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
internal fun initDesktopFiles() {
    platform.Foundation.NSBundle.mainBundle.privateFrameworksPath?.let {
        platform.posix.setenv("VLC_PLUGIN_PATH", "$it/plugins", 1)
    }
}
actual fun getPlatform(): Platform = object : Platform { override val name = "macOS" }
internal actual fun persistentAppSettings(): Settings = NSUserDefaultsSettings(NSUserDefaults.standardUserDefaults)
internal fun desktopDataDirectory() = NSHomeDirectory().toPath() / "Library/Application Support/LMusic/native"
internal fun desktopCacheDirectory() = NSHomeDirectory().toPath() / "Library/Caches/com.lalilu.lmusic/native"
