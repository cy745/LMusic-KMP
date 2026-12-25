@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmedia

import com.lalilu.taglib.*
import io.ktor.http.decodeURLPart
import kotlinx.cinterop.*

internal fun openPath(path: String): CPointer<TagLib_File>? =
    taglib_file_new(if (path.startsWith("file:///", ignoreCase = true)) path.substring(7).decodeURLPart() else path)

internal fun openFd(fd: Int) = taglib_file_new("/dev/fd/$fd")

internal fun desktopTaglibVersion() = "2.3.1" // Pinned by tools/release/build-taglib.sh
