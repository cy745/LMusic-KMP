@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic.settings

import androidx.compose.runtime.*
import com.lalilu.lmusic.*
import kotlinx.coroutines.*
import okio.FileSystem
import okio.Path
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
internal fun BindDesktopUpdates(exit: () -> Unit) {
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
                        step.canOpenPackage -> {
                            openInstaller(checkNotNull(UpdateUi.candidate))
                            if (UpdateUi.step == UpdateStep.PackageReady) exit()
                        }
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
    val cached = result == UpdateStep.Offered && withContext(Dispatchers.IO) {
        FileSystem.SYSTEM.exists(installer(latest)) && runCatching { matchesPackage(latest, installer(latest)) }.getOrDefault(false)
    }
    UpdateUi.step = if (cached) UpdateStep.PackageReady else result
}

private suspend fun transfer(release: AppRelease, intent: UpdateIntent) {
    UpdateUi.step = UpdateStep.Preparing
    UpdateUi.percent = 0
    val job = currentCoroutineContext().job
    UpdateUi.cancel = { job.cancel() }
    withContext(Dispatchers.IO) {
        val fs = FileSystem.SYSTEM
        fs.createDirectories(directory)
        val file = installer(release)
        cleanUpdateDirectory(file, fs)
        updateClient().use { client ->
            downloadPackage(release, intent, file, onProgress = { source, percent ->
                UpdateUi.source = source
                UpdateUi.percent = percent
            }) { url, write ->
                fetchAsset(client, url, release.size, DESKTOP_DOWNLOAD_ORIGIN, write)
            }
        }
    }
    UpdateUi.step = UpdateStep.PackageReady
}

private suspend fun openInstaller(release: AppRelease) {
    UpdateUi.step = UpdateStep.OpeningInstaller
    UpdateUi.step = withContext(Dispatchers.IO) {
        openVerifiedPackage(release, installer(release), ::openExternal)
    }
}

internal fun openVerifiedPackage(release: AppRelease, file: Path, open: (String) -> Boolean): UpdateStep {
    check(matchesPackage(release, file))
    if (open(file.toString())) return UpdateStep.PackageReady
    open(checkNotNull(file.parent).toString())
    return UpdateStep.OpenFailed
}
