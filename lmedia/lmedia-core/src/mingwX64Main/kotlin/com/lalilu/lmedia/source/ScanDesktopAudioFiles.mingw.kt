@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmedia.source

import com.lalilu.common.ext.io
import com.lalilu.lmedia.MagicNumber
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import kotlinx.cinterop.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import platform.posix._wfopen
import platform.posix.fclose
import platform.posix.fread
import platform.windows.*

/** FileKit delegates directory enumeration and opening to narrow CRT APIs on MinGW. */
internal suspend fun scanDesktopAudioFiles(root: PlatformFile, onFile: suspend (String) -> Unit): Collection<PlatformFile> =
    withContext(Dispatchers.io) {
        val pending = ArrayDeque<String>()
        val rootPath = root.absolutePath().replace('/', '\\')
        pending.add(rootPath)
        buildList {
            while (pending.isNotEmpty()) {
                ensureActive()
                val directory = pending.removeLast()
                val prefix = directory.trimEnd('\\') + "\\"
                memScoped {
                    val entry = alloc<WIN32_FIND_DATAW>()
                    val handle = FindFirstFileW(prefix + "*", entry.ptr)
                    if (handle == INVALID_HANDLE_VALUE || handle == null) {
                        val error = GetLastError()
                        if (error == ERROR_FILE_NOT_FOUND.toUInt()) return@memScoped
                        // A child may be protected or disappear during the scan.
                        if (directory != rootPath && (error == ERROR_ACCESS_DENIED.toUInt() || error == ERROR_PATH_NOT_FOUND.toUInt())) return@memScoped
                        throw IOException("Cannot enumerate $prefix (Win32 $error)")
                    }
                    try {
                        do {
                            ensureActive()
                            val name = entry.cFileName.toKString()
                            if (name == "." || name == "..") continue
                            val path = prefix + name
                            if (entry.dwFileAttributes and FILE_ATTRIBUTE_DIRECTORY.toUInt() != 0u) {
                                // Junctions can point back to an ancestor.
                                if (entry.dwFileAttributes and FILE_ATTRIBUTE_REPARSE_POINT.toUInt() == 0u) pending.add(path)
                            } else {
                                onFile(name)
                                if (hasAudioHeader(path, name)) add(PlatformFile(path))
                            }
                        } while (FindNextFileW(handle, entry.ptr) != 0)
                        val error = GetLastError()
                        if (error != ERROR_NO_MORE_FILES.toUInt()) throw IOException("Cannot enumerate $prefix (Win32 $error)")
                    } finally {
                        FindClose(handle)
                    }
                }
            }
        }
    }

private fun hasAudioHeader(path: String, name: String): Boolean = memScoped {
    val file = _wfopen(path.wcstr.ptr, "rb".wcstr.ptr) ?: return false
    try {
        val bytes = ByteArray(MagicNumber.headerSize)
        val count = bytes.usePinned { fread(it.addressOf(0), 1u, bytes.size.convert(), file) }.toInt()
        count == bytes.size && MagicNumber.match(name.substringAfterLast('.', ""), bytes) != null
    } finally {
        fclose(file)
    }
}
