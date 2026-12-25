@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic.settings

import androidx.compose.runtime.*
import com.lalilu.lmusic.*
import kotlinx.coroutines.*
import okio.FileSystem
import okio.HashingSource
import okio.blackholeSink
import okio.buffer
import okio.use
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.io.encoding.Base64

@OptIn(org.jetbrains.compose.resources.ExperimentalResourceApi::class)
@Composable
internal fun rememberUpdateIcon() = remember { Base64.decode(ANDROID_ICON).decodeToImageBitmap() }

internal fun selectionTime(): String? = null
internal fun openRepository() = openExternal(REPOSITORY)

private fun openExternal(path: String): Boolean {
    val opener = if (updateTarget == UpdateTarget.MacOS) "/usr/bin/open" else "/usr/bin/xdg-open"
    val quoted = path.replace("'", "'\\''")
    return platform.posix.system("$opener '$quoted'") == 0
}

@Composable
internal fun BindDesktopUpdates() {
    if (DESKTOP_PACKAGE_BUILD == 0) return
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) {
        UpdateUi.installed = parseRelease(Base64.decode(DESKTOP_NOTES).decodeToString(), embedded = true)
        UpdateUi.next = { intent ->
            val step = UpdateUi.step
            if (!step.busy) scope.launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    when {
                        intent == UpdateIntent.Recheck -> checkRelease()
                        step.canDownload -> transfer(checkNotNull(UpdateUi.candidate), intent)
                        step == UpdateStep.PackageReady -> openInstaller(checkNotNull(UpdateUi.candidate))
                        else -> checkRelease()
                    }
                } catch (e: CancellationException) {
                    UpdateUi.step = UpdateStep.Cancelled
                    throw e
                } catch (_: Exception) {
                    UpdateUi.step = if (UpdateUi.step == UpdateStep.Checking) UpdateStep.CheckFailed else UpdateStep.Failed
                } finally {
                    UpdateUi.cancel = null
                }
            }
        }
        UpdateUi.next?.invoke(UpdateIntent.Recheck)
        onDispose { UpdateUi.next = null }
    }
}

private val directory get() = desktopCacheDirectory() / "updates"
private fun installer(release: AppRelease) = directory / updateTarget.archiveName(release.version)

private suspend fun checkRelease() {
    UpdateUi.step = UpdateStep.Checking
    UpdateUi.candidate = null
    val installed = checkNotNull(UpdateUi.installed)
    val latest = withContext(Dispatchers.IO) {
        updateClient().use { latestRelease(it, DESKTOP_DOWNLOAD_ORIGIN, "-beta." in installed.version) }
    }
    val result = releaseStep(installed.build, latest) { false }
    if (result != UpdateStep.Current) UpdateUi.candidate = latest
    UpdateUi.step = result
}

private fun verify(release: AppRelease, file: okio.Path = installer(release)) {
    check(FileSystem.SYSTEM.metadata(file).size == release.size)
    val source = HashingSource.sha256(FileSystem.SYSTEM.source(file))
    source.buffer().use { it.readAll(blackholeSink()) }
    check(source.hash.hex() == release.sha256)
}

private suspend fun transfer(release: AppRelease, intent: UpdateIntent) {
    val cdn = release.cloudflare.takeUnless { intent == UpdateIntent.GitHub }
    UpdateUi.source = if (cdn == null) "GitHub" else "Cloudflare"
    UpdateUi.step = UpdateStep.Preparing
    UpdateUi.percent = 0
    val job = currentCoroutineContext().job
    UpdateUi.cancel = { job.cancel() }
    withContext(Dispatchers.IO) {
        val fs = FileSystem.SYSTEM
        fs.createDirectories(directory)
        fs.list(directory).filter { it.name.startsWith("LMusic-") && it != installer(release) }.forEach { fs.delete(it) }
        val temp = directory / "download.part"
        val file = installer(release)
        try {
            fs.sink(temp).buffer().use { sink ->
                var received = 0L
                updateClient().use { client ->
                    fetchAsset(client, cdn ?: githubArchive(release.version), release.size, DESKTOP_DOWNLOAD_ORIGIN) { bytes, n ->
                        sink.write(bytes, 0, n)
                        received += n
                        UpdateUi.percent = (received * 100 / release.size).toInt()
                    }
                }
            }
            verify(release, temp)
            fs.atomicMove(temp, file)
        } finally {
            fs.delete(temp)
        }
    }
    UpdateUi.step = UpdateStep.PackageReady
}

private suspend fun openInstaller(release: AppRelease) {
    UpdateUi.step = UpdateStep.OpeningInstaller
    withContext(Dispatchers.IO) {
        verify(release)
        check(openExternal(installer(release).toString()))
    }
    UpdateUi.step = UpdateStep.PackageReady
}
