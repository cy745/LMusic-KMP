package com.lalilu.lmedia.source

import com.lalilu.lmedia.MagicNumber
import com.lalilu.lmedia.task.FileScannerTask
import io.github.vinceglb.filekit.*
import kotlinx.io.buffered

internal suspend fun scanDesktopAudioFiles(root: PlatformFile, onFile: suspend (String) -> Unit): Collection<PlatformFile> =
    FileScannerTask(predicate = { file ->
        if (file.isDirectory() || file.size() < 10) return@FileScannerTask false
        onFile(file.name)
        MagicNumber.match(file.extension, file.source().buffered()) != null
    }).scan(root)
