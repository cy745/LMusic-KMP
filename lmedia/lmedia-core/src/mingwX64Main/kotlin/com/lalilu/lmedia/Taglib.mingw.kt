@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmedia

import com.lalilu.taglib.*
import io.ktor.http.decodeURLPart
import kotlinx.cinterop.*

internal fun openPath(path: String): CPointer<TagLib_File>? = memScoped {
    val localPath = when {
        path.startsWith("file:///", ignoreCase = true) -> path.substring(8).decodeURLPart()
        path.startsWith("file://", ignoreCase = true) -> "//" + path.substring(7).decodeURLPart()
        else -> path
    }
    taglib_file_new_wchar(localPath.wcstr.ptr)
}

internal fun openFd(fd: Int) = lmusic_taglib_open_fd(fd)

internal fun desktopTaglibVersion() =
    taglib_runtime_version()?.toKString().orEmpty().also { taglib_tag_free_strings() }
