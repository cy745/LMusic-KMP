@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package androidx.room3.concurrent

import kotlinx.cinterop.cValue
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import platform.windows.*

internal actual class FileLock actual constructor(filename: String) {
    private val path = "$filename.lck"
    private var handle: HANDLE? = null

    actual fun lock() {
        if (handle != null) return
        val file = CreateFileW(path, GENERIC_READ or GENERIC_WRITE.toUInt(),
            FILE_SHARE_READ.toUInt() or FILE_SHARE_WRITE.toUInt(), null,
            OPEN_ALWAYS.toUInt(), FILE_ATTRIBUTE_NORMAL.toUInt(), null)
        check(file != INVALID_HANDLE_VALUE && file != null) { "Opening '$path' failed (${GetLastError()})" }
        try {
            memScoped {
                val offset = cValue<OVERLAPPED>()
                check(LockFileEx(file, LOCKFILE_EXCLUSIVE_LOCK.toUInt(), 0u, 1u, 0u, offset.ptr) != 0) {
                    "Locking '$path' failed (${GetLastError()})"
                }
            }
            handle = file
        } catch (failure: Throwable) {
            CloseHandle(file)
            throw failure
        }
    }

    actual fun unlock() {
        val file = handle ?: return
        try {
            memScoped {
                val offset = cValue<OVERLAPPED>()
                check(UnlockFileEx(file, 0u, 1u, 0u, offset.ptr) != 0) {
                    "Unlocking '$path' failed (${GetLastError()})"
                }
            }
        } finally {
            handle = null
            CloseHandle(file)
        }
    }
}
