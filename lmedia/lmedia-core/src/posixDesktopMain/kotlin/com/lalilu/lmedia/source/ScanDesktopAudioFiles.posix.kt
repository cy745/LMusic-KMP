@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmedia.source

import com.lalilu.common.ext.io
import com.lalilu.lmedia.MagicNumber
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.cinterop.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import platform.posix.*

// An incomplete listing must never be committed as an empty (or smaller) library.
internal fun checkScanError(path: String, error: Int, entry: Boolean = false) {
    if (error == 0 || (entry && error in listOf(ENOENT, ENOTDIR, EACCES, EPERM))) return
    throw IOException("Cannot read $path (errno $error)")
}

internal suspend fun scanDesktopAudioFiles(root: PlatformFile, onFile: suspend (String) -> Unit): Collection<PlatformFile> =
    withContext(Dispatchers.io) {
        val rootPath = root.desktopPath()
        val pending = ArrayDeque<String>()
        pending.add(rootPath)
        buildList {
            while (pending.isNotEmpty()) {
                ensureActive()
                val directory = pending.removeLast()
                val handle = opendir(directory)
                if (handle == null) {
                    checkScanError(directory, posix_errno(), entry = directory != rootPath)
                    continue
                }
                try {
                    memScoped {
                        val info = alloc<stat>()
                        while (true) {
                            ensureActive()
                            set_posix_errno(0)
                            val next = readdir(handle)
                            if (next == null) {
                                checkScanError(directory, posix_errno())
                                break
                            }
                            val name = next.pointed.d_name.toKString()
                            if (name == "." || name == "..") continue
                            val path = directory.trimEnd('/') + "/" + name
                            if (lstat(path, info.ptr) != 0) {
                                checkScanError(path, posix_errno(), entry = true)
                                continue
                            }
                            when (info.st_mode.toInt() and S_IFMT.toInt()) {
                                S_IFDIR.toInt() -> pending.add(path)
                                S_IFREG.toInt() -> {
                                    onFile(name)
                                    if (hasAudioHeader(path, name)) add(PlatformFile(path))
                                }
                            }
                        }
                    }
                } finally {
                    closedir(handle)
                }
            }
        }
    }

private fun hasAudioHeader(path: String, name: String): Boolean = memScoped {
    val file = fopen(path, "rb") ?: run {
        checkScanError(path, posix_errno(), entry = true)
        return false
    }
    try {
        val bytes = ByteArray(MagicNumber.headerSize)
        val count = bytes.usePinned { fread(it.addressOf(0), 1u, bytes.size.convert(), file) }.toInt()
        if (count < bytes.size && ferror(file) != 0) checkScanError(path, posix_errno())
        count == bytes.size && MagicNumber.match(name.substringAfterLast('.', ""), bytes) != null
    } finally {
        fclose(file)
    }
}
