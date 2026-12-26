@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic.settings

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.FileSystem
import okio.HashingSource
import okio.IOException
import okio.Path
import okio.blackholeSink
import okio.buffer
import okio.use
import platform.posix.ESRCH
import platform.posix.kill
import platform.posix.posix_errno

internal fun matchesPackage(
    release: AppRelease,
    file: Path,
    fs: FileSystem = FileSystem.SYSTEM,
): Boolean {
    if (fs.metadata(file).size != release.size) return false
    val source = HashingSource.sha256(fs.source(file))
    source.buffer().use { it.readAll(blackholeSink()) }
    return source.hash.hex() == release.sha256
}

private val partialDownload = Regex("""download-([1-9][0-9]*)\.part""")

internal fun cleanUpdateDirectory(file: Path, fs: FileSystem = FileSystem.SYSTEM) {
    for (path in fs.list(checkNotNull(file.parent))) {
        if (path == file) continue
        if (!updateTarget.isArchive(path.name)) {
            val pid = partialDownload.matchEntire(path.name)?.groupValues?.get(1)?.toIntOrNull() ?: continue
            // Signal 0 only probes the owner. Keep the file on permission errors or PID reuse.
            if (kill(pid, 0) != -1 || posix_errno() != ESRCH) continue
        }
        try {
            if (fs.metadataOrNull(path)?.isRegularFile == true) fs.delete(path)
        } catch (_: IOException) {
            // A stale file may be locked. It should not block the next download.
        }
    }
}

internal suspend fun downloadPackage(
    release: AppRelease,
    intent: UpdateIntent,
    file: Path,
    fs: FileSystem = FileSystem.SYSTEM,
    onProgress: (String, Int) -> Unit = { _, _ -> },
    fetch: suspend (String, (ByteArray, Int) -> Unit) -> Unit,
) {
    val temp = checkNotNull(file.parent) / "download-${platform.posix.getpid()}.part"
    val cdn = release.cloudflare.takeUnless { intent == UpdateIntent.GitHub }
    try {
        for (url in listOfNotNull(cdn, githubArchive(release.version))) {
            currentCoroutineContext().ensureActive()
            val source = if (url == cdn) "Cloudflare" else "GitHub"
            onProgress(source, 0)
            val downloaded = fs.sink(temp).buffer().use { sink ->
                var received = 0L
                var writing = false
                try {
                    fetch(url) { bytes, n ->
                        writing = true
                        sink.write(bytes, 0, n)
                        writing = false
                        received += n
                        onProgress(source, (received * 100 / release.size).toInt())
                    }
                    true
                } catch (e: Exception) {
                    if (e is CancellationException || writing || url != cdn) throw e
                    false
                }
            }
            if (downloaded && matchesPackage(release, temp, fs)) break
            check(url == cdn)
        }
        currentCoroutineContext().ensureActive()
        fs.atomicMove(temp, file)
    } finally {
        fs.delete(temp)
    }
}
