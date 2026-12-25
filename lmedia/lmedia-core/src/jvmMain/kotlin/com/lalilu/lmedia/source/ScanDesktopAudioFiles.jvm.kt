package com.lalilu.lmedia.source

import com.lalilu.lmedia.MagicNumber
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path

internal suspend fun scanDesktopAudioFiles(root: PlatformFile, onFile: suspend (String) -> Unit): Collection<PlatformFile> =
    withContext(Dispatchers.IO) {
        val rootPath = Path.of(root.absolutePath())
        val pending = ArrayDeque<Path>()
        pending.add(rootPath)
        buildList {
            while (pending.isNotEmpty()) {
                ensureActive()
                val directory = pending.removeLast()
                val entries = try {
                    Files.newDirectoryStream(directory)
                } catch (error: IOException) {
                    // 和 Windows 一致，跳过失效的子目录，但不能把根目录失效当作空曲库。
                    if (directory == rootPath) throw IOException("无法打开音乐文件夹，请检查目录和访问权限", error)
                    if (error is AccessDeniedException || error is NoSuchFileException) continue
                    throw error
                }
                entries.use {
                    for (path in it) {
                        ensureActive()
                        if (Files.isDirectory(path, NOFOLLOW_LINKS)) {
                            pending.add(path)
                        } else if (Files.isRegularFile(path)) {
                            onFile(path.fileName.toString())
                            if (hasAudioHeader(path)) add(PlatformFile(path.toString()))
                        }
                    }
                }
            }
        }
    }

private fun hasAudioHeader(path: Path): Boolean {
    val bytes = try {
        Files.newInputStream(path).use { it.readNBytes(MagicNumber.headerSize) }
    } catch (_: IOException) {
        return false
    }
    return bytes.size == MagicNumber.headerSize &&
        MagicNumber.match(path.fileName.toString().substringAfterLast('.', ""), bytes) != null
}
