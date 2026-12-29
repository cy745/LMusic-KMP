@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package com.lalilu.lmusic

import androidx.compose.runtime.*
import com.lalilu.lmusic.settings.*
import com.lalilu.lmusic.win32.lm_reopen_player
import dev.nativedesktop.WindowsRuntime
import kotlin.io.encoding.Base64
import kotlinx.cinterop.*
import kotlinx.coroutines.*
import okio.Path
import platform.windows.*
import kotlin.system.exitProcess

internal object UpdateProbe {
    var checking = false
    private var pending = false
    private var frames = 0
    private val revision = mutableIntStateOf(0)
    fun draw() { revision.intValue; pending = true }
    fun needsDraw() = frames < 2
    fun invalidate() { if (needsDraw()) revision.intValue++ }
    fun presented(ok: Boolean, hwnd: COpaquePointer?) {
        if (checking && pending && ok && IsWindowVisible(hwnd?.reinterpret()) != 0 && needsDraw()) frames++
        pending = false
    }
    fun failed(): Nothing = exitProcess(20)
}

internal class StartupCheck {
    private var started = false
    fun once(check: () -> Unit) {
        if (started) return
        started = true
        check()
    }
}

internal object WindowsSession {
    private val startupCheck = StartupCheck()
    var portableData: Path? = null
        private set
    val managed get() = ::runtime.isInitialized
    private lateinit var runtime: WindowsRuntime
    fun databasePath(path: String) = if (managed) runtime.databasePath(path) else path
    fun selectedAtMillis() = if (managed) runtime.selectedAtMillis() else null
    private var started = false
    private var drawn = false
    private var ready by mutableStateOf(false)
    private var thread = 0u

    fun start(args: Array<String>) {
        if (DESKTOP_PACKAGE_BUILD == 0) {
            require(args.firstOrNull()?.startsWith("--lmusic-setup-") != true)
            return
        }
        // Only a direct launch of the full ZIP bypasses SetupKit. Never fall
        // back to a portable profile if the launcher's handshake fails.
        if (args.isEmpty()) {
            portableData = executableDirectory() / "data"
            return
        }
        runtime = WindowsRuntime(DESKTOP_PACKAGE_BUILD, args)
        UpdateProbe.checking = runtime.validating
        thread = GetCurrentThreadId()
        UpdateUi.installed = parseRelease(Base64.decode(DESKTOP_NOTES).decodeToString(), embedded = true)
            .also { check(it.build == DESKTOP_PACKAGE_BUILD) }
    }

    suspend fun release() {
        check(!UpdateProbe.needsDraw())
        withContext(Dispatchers.Default) { runtime.confirmCandidate() }
        UpdateProbe.checking = false
        UpdateUi.step = UpdateStep.Done
    }

    fun servicesReady() { started = true }
    fun drawn() { if (!ready && started && GetCurrentThreadId() == thread) drawn = true }
    fun presented(success: Boolean) {
        if (!managed || !drawn || ready || GetCurrentThreadId() != thread) return
        drawn = false
        if (success) {
            runtime.markReady()
            ready = true
        }
    }
    // The window used for reactivation does not exist during cold startup.
    // Lock the profile itself so separate portable copies can still run together.
    private fun lockProfile(directory: Path): HANDLE? {
        check(CreateDirectoryW(directory.toString(), null) != 0 || GetLastError() == ERROR_ALREADY_EXISTS.toUInt()) {
            "Cannot create portable data directory (${GetLastError()})"
        }
        val lock = CreateFileW((directory / "player.lock").toString(), GENERIC_WRITE.toUInt(),
            0u, null, OPEN_ALWAYS.toUInt(), FILE_ATTRIBUTE_NORMAL.toUInt(), null)
        if (lock != null && lock != INVALID_HANDLE_VALUE) return lock
        val error = GetLastError()
        check(error == ERROR_SHARING_VIOLATION.toUInt()) { "Cannot lock portable data directory ($error)" }
        return null
    }

    fun run() {
        val lock = portableData?.let { directory ->
            lockProfile(directory) ?: run {
                repeat(50) {
                    if (lm_reopen_player()) return
                    Sleep(100u)
                }
                return
            }
        }
        try {
            runWindowsApplication()
            if (ready) runtime.finish(false)
        } catch (failure: Throwable) {
            if (ready) runtime.finish(true)
            throw failure
        } finally {
            if (lock != null) CloseHandle(lock)
        }
    }

    @Composable
    fun BindWindow(close: () -> Unit) {
        if (!managed || !ready) return
        val scope = rememberCoroutineScope()
        DisposableEffect(Unit) {
            fun execute(intent: UpdateIntent, automatic: Boolean = false) {
                val step = UpdateUi.step
                if (automatic && step != UpdateStep.Idle && step != UpdateStep.Done) return
                if (step.busy || (intent != UpdateIntent.Primary && !step.canDownload)) return
                // Set the busy state before another click or a second window binding can run.
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        when {
                            step.canDownload && intent != UpdateIntent.Recheck -> {
                                val release = checkNotNull(UpdateUi.candidate)
                                val github = intent == UpdateIntent.GitHub || release.cloudflare == null
                                UpdateUi.source = if (github) "GitHub" else "Cloudflare"
                                UpdateUi.step = UpdateStep.Preparing
                                UpdateUi.percent = 0
                                val job = coroutineContext.job
                                UpdateUi.cancel = { job.cancel() }
                                withContext(Dispatchers.IO) {
                                    runtime.prepare(release.build, release.size, release.sha256,
                                        { percent -> scope.launch { if (job.isActive) UpdateUi.percent = percent } }
                                    ) { write -> downloadWindowsRelease(release, github, write) }
                                }
                                UpdateUi.step = UpdateStep.Verified
                            }
                            step == UpdateStep.Verified -> {
                                UpdateUi.step = UpdateStep.Installing
                                runtime.install()
                                close()
                            }
                            else -> {
                                UpdateUi.candidate = null
                                UpdateUi.step = UpdateStep.Checking
                                val installed = checkNotNull(UpdateUi.installed)
                                val (release, result) = withContext(Dispatchers.IO) {
                                    val latest = checkWindowsRelease(installed)
                                    latest to releaseStep(installed.build, latest, runtime::isBlocked)
                                }
                                if (result == UpdateStep.Offered || result == UpdateStep.OtherPlatforms) {
                                    UpdateUi.candidate = release
                                }
                                UpdateUi.step = if (step == UpdateStep.Done && automatic &&
                                    result == UpdateStep.Current) step else result
                            }
                        }
                    } catch (e: CancellationException) {
                        UpdateUi.step = if (UpdateUi.step == UpdateStep.Preparing) UpdateStep.Cancelled else UpdateStep.Idle
                        throw e
                    } catch (_: Exception) {
                        UpdateUi.step = when {
                            automatic -> step
                            UpdateUi.step == UpdateStep.Checking -> UpdateStep.CheckFailed
                            else -> UpdateStep.Failed
                        }
                    } finally { UpdateUi.cancel = null }
                }
            }
            UpdateUi.next = { execute(it) }
            startupCheck.once { execute(UpdateIntent.Primary, automatic = true) }
            onDispose { UpdateUi.next = null }
        }
    }
}
