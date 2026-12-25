@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic.impl

import kotlinx.io.files.Path
import okio.FileSystem
import okio.Path.Companion.toPath

internal fun testBase() = FileSystem.SYSTEM_TEMPORARY_DIRECTORY.toString()
internal fun writeWav(file: Path, wav: ByteArray): String {
    FileSystem.SYSTEM.write(file.toString().toPath()) { write(wav) }
    return file.toString()
}

internal suspend fun releaseWav(file: Path) = Unit
