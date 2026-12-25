package com.lalilu.lmusic.settings

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.graphics.drawable.toBitmap
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.*
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal val updateEngine = OkHttp
internal val updateTarget = UpdateTarget.Android

class UpdateFileProvider : FileProvider()

@Composable
internal fun rememberUpdateIcon(): androidx.compose.ui.graphics.ImageBitmap {
    val context = LocalContext.current
    return remember(context) {
        context.packageManager.getApplicationIcon(context.applicationInfo).toBitmap(192, 192).asImageBitmap()
    }
}

internal fun openRepository() = AndroidUpdates.open(Intent(Intent.ACTION_VIEW, Uri.parse(REPOSITORY)))
internal fun selectionTime() = AndroidUpdates.lastUpdate

object AndroidUpdates {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var app: Context
    private lateinit var origin: String
    private val directory get() = File(app.cacheDir, "updates")
    internal var lastUpdate: String? = null
        private set

    // One check per foreground app process. Activity recreation must not restart a transfer.
    fun start(context: Context, downloadOrigin: String) {
        if (::app.isInitialized) return
        app = context.applicationContext
        origin = downloadOrigin
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        val build = PackageInfoCompat.getLongVersionCode(info).toInt()
        val date = build.toString().takeIf { it.length == 10 }?.let {
            it.take(4) + "-" + it.substring(4, 6) + "-" + it.substring(6, 8)
        }.orEmpty()
        lastUpdate = SimpleDateFormat("M 月 d 日 HH:mm", Locale.CHINA).format(Date(info.lastUpdateTime))
        UpdateUi.installed = AppRelease(info.versionName.orEmpty(), build, date, 0, "", emptyList(), emptyList(), emptyList())
        UpdateUi.next = ::execute
        execute(UpdateIntent.Recheck)
    }

    private fun execute(intent: UpdateIntent) {
        val step = UpdateUi.step
        if (step.busy) return
        scope.launch {
            try {
                when {
                    intent == UpdateIntent.Recheck -> checkRelease()
                    step.canDownload -> download(checkNotNull(UpdateUi.candidate), intent)
                    step == UpdateStep.PackageReady || step == UpdateStep.InstallPermission ->
                        install(checkNotNull(UpdateUi.candidate))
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

    private fun apk(release: AppRelease) = File(directory, "${release.build}.apk")

    private suspend fun checkRelease() {
        UpdateUi.step = UpdateStep.Checking
        UpdateUi.candidate = null
        val installed = checkNotNull(UpdateUi.installed)
        val latest = withContext(Dispatchers.IO) {
            directory.listFiles()?.filter { it.name == "download.part.apk" ||
                (it.nameWithoutExtension.toIntOrNull() ?: Int.MAX_VALUE) <= installed.build }?.forEach { it.delete() }
            updateClient().use { latestRelease(it, origin, "-beta." in installed.version) }
        }
        val result = releaseStep(installed.build, latest) { false }
        if (result != UpdateStep.Current) UpdateUi.candidate = latest
        if (latest.build == installed.build && latest.version == installed.version) UpdateUi.installed = latest
        val cached = withContext(Dispatchers.IO) {
            val file = apk(latest)
            directory.listFiles()?.filter {
                it.extension == "apk" && (it.nameWithoutExtension.toIntOrNull() ?: Int.MAX_VALUE) < latest.build
            }?.forEach { it.delete() }
            result == UpdateStep.Offered && file.isFile && runCatching { validApk(file, latest) }.getOrDefault(false)
        }
        UpdateUi.step = if (cached) UpdateStep.PackageReady else result
    }

    private suspend fun download(release: AppRelease, intent: UpdateIntent) {
        val cdn = release.cloudflare.takeUnless { intent == UpdateIntent.GitHub }
        UpdateUi.source = if (cdn == null) "GitHub" else "Cloudflare"
        UpdateUi.step = UpdateStep.Preparing
        UpdateUi.percent = 0
        val job = currentCoroutineContext().job
        UpdateUi.cancel = { job.cancel() }
        withContext(Dispatchers.IO) {
            directory.mkdirs()
            val part = File(directory, "download.part.apk")
            try {
                var received = 0L
                var percent = 0
                part.outputStream().buffered().use { output ->
                    updateClient().use { client ->
                        fetchAsset(client, cdn ?: githubArchive(release.version), release.size, origin) { bytes, n ->
                            output.write(bytes, 0, n)
                            received += n
                            val next = (received * 100 / release.size).toInt()
                            if (next > percent) {
                                percent = next
                                scope.launch { if (job.isActive) UpdateUi.percent = next }
                            }
                        }
                    }
                }
                check(validApk(part, release))
                ensureActive()
                check(part.renameTo(apk(release)))
            } finally {
                part.delete()
            }
        }
        UpdateUi.step = UpdateStep.PackageReady
    }

    @Suppress("DEPRECATION") // GET_SIGNATURES works down to API 24 and returns the original signer after rotation.
    private fun validApk(file: File, release: AppRelease): Boolean {
        if (file.length() != release.size) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        if (digest.digest().toHexString() != release.sha256) return false
        val pm = app.packageManager
        val flags = PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(file.path, flags) ?: return false
        val current = pm.getPackageInfo(app.packageName, flags)
        return archive.packageName == app.packageName && archive.versionName == release.version &&
            PackageInfoCompat.getLongVersionCode(archive) == release.build.toLong() &&
            release.build > PackageInfoCompat.getLongVersionCode(current) &&
            !archive.signatures.isNullOrEmpty() && archive.signatures.contentEquals(current.signatures)
    }

    private fun canInstall() = Build.VERSION.SDK_INT < 26 || app.packageManager.canRequestPackageInstalls()

    fun refreshInstallPermission() {
        if (UpdateUi.step == UpdateStep.InstallPermission && canInstall()) {
            UpdateUi.step = UpdateStep.PackageReady
        }
    }

    private fun install(release: AppRelease) {
        val file = apk(release)
        check(file.isFile && file.length() == release.size)
        if (!canInstall()) {
            UpdateUi.step = UpdateStep.InstallPermission
            check(open(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))))
            return
        }
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.updates", file)
        check(open(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }))
        // The user can cancel the OS dialog. Only the next process can report a new version.
        UpdateUi.step = UpdateStep.PackageReady
    }

    internal fun open(intent: Intent): Boolean = runCatching {
        app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
}
