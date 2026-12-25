@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic.impl

import com.lalilu.lmusic.windowsAppData
import kotlinx.cinterop.*
import kotlinx.coroutines.*
import kotlinx.io.files.Path
import kotlin.test.*
import platform.posix._wfopen
import platform.posix.fclose
import platform.posix.fwrite
import platform.windows.DeleteFileW
import platform.windows.ERROR_SHARING_VIOLATION
import platform.windows.GetEnvironmentVariableW
import platform.windows.GetLastError

internal fun testBase() = windowsAppData(local = true)
internal fun writeWav(file: Path, wav: ByteArray): String {
    // Use the wide Windows API so the fixture really has the requested Unicode filename.
    memScoped {
        val output = assertNotNull(_wfopen(file.toString().wcstr.ptr, "wb".wcstr.ptr))
        try {
            assertEquals(wav.size, wav.usePinned { fwrite(it.addressOf(0), 1u, wav.size.convert(), output) }.toInt())
        } finally { fclose(output) }
    }
    return  memScoped {
        val buf = allocArray<UShortVar>(32768)
        GetEnvironmentVariableW("LMUSIC_NATIVE_AUDIO_FIXTURE", buf, 32768u)
            .takeIf { it in 1u..32767u }?.let { buf.toKString() }
    } ?: file.toString()
}

internal suspend fun releaseWav(file: Path) {
    withTimeout(5000) {
        while (DeleteFileW(file.toString()) == 0) {
            assertEquals(ERROR_SHARING_VIOLATION.toUInt(), GetLastError())
            delay(25)
        }
    }
}
