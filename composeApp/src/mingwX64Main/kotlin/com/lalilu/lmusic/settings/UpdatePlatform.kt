@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic.settings

import com.lalilu.lmusic.DESKTOP_DOWNLOAD_ORIGIN
import com.lalilu.lmusic.WindowsSession
import io.ktor.client.engine.winhttp.WinHttp
import kotlinx.cinterop.*
import platform.windows.*

internal val updateEngine = WinHttp
internal val updateTarget = UpdateTarget.Windows

internal suspend fun checkWindowsRelease(installed: AppRelease) = updateClient().use {
    latestRelease(it, DESKTOP_DOWNLOAD_ORIGIN, "-beta." in installed.version)
}

internal suspend fun downloadWindowsRelease(release: AppRelease, github: Boolean, write: (ByteArray, Int) -> Unit) {
    val url = if (github) githubArchive(release.version) else release.cloudflare ?: githubArchive(release.version)
    updateClient().use { fetchAsset(it, url, release.size, DESKTOP_DOWNLOAD_ORIGIN, write) }
}

internal fun openRepository(suffix: String = ""): Boolean {
    val result = ShellExecuteW(null, "open", REPOSITORY + suffix, null, null, SW_SHOWNORMAL)
    return (result?.rawValue?.toLong() ?: 0L) > 32L
}

// Display only. Do not open the database or look at the user's regular installation.
internal fun selectionTime(): String? {
    val millis = WindowsSession.selectedAtMillis() ?: return null
    return memScoped {
        val ticks = (millis + 11644473600000L) * 10000L
        val file = alloc<FILETIME>()
        file.dwLowDateTime = ticks.toUInt()
        file.dwHighDateTime = (ticks shr 32).toUInt()
        val utc = alloc<SYSTEMTIME>()
        val local = alloc<SYSTEMTIME>()
        if (FileTimeToSystemTime(file.ptr, utc.ptr) == 0 ||
            SystemTimeToTzSpecificLocalTime(null, utc.ptr, local.ptr) == 0) return@memScoped null
        with(local) {
            wMonth.toString() + " 月 " + wDay + " 日 " + wHour.toString().padStart(2, '0') + ":" +
                wMinute.toString().padStart(2, '0')
        }
    }
}
