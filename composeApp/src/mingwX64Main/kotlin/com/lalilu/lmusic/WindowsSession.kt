@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package com.lalilu.lmusic

import androidx.compose.runtime.*
import com.lalilu.lmusic.settings.*
import dev.nativedesktop.WindowsRuntime
import kotlin.io.encoding.Base64
import kotlinx.cinterop.*
import kotlinx.coroutines.*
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

internal object WindowsSession {
    const val managed = WINDOWS_PACKAGE_BUILD != 0
    private lateinit var runtime: WindowsRuntime
    fun databasePath(path: String) = if (managed) runtime.databasePath(path) else path
    fun selectedAtMillis() = if (managed) runtime.selectedAtMillis() else null
    private var started = false
    private var drawn = false
    private var ready by mutableStateOf(false)
    private var thread = 0u

    fun start(args: Array<String>) {
        if (!managed) {
            require(args.firstOrNull()?.startsWith("--lmusic-setup-") != true)
            return
        }
        runtime = WindowsRuntime(WINDOWS_PACKAGE_BUILD, args)
        UpdateProbe.checking = runtime.validating
        thread = GetCurrentThreadId()
        UpdateUi.installed = parseRelease(Base64.decode(WINDOWS_NOTES).decodeToString(), embedded = true)
            .also { check(it.build == WINDOWS_PACKAGE_BUILD) }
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
    fun run() {
        try {
            runWindowsApplication()
            if (ready) runtime.finish(false)
        } catch (failure: Throwable) {
            if (ready) runtime.finish(true)
            throw failure
        }
    }

    @Composable
    fun BindWindow(close: () -> Unit) {
        if (!managed || !ready) return
        val scope = rememberCoroutineScope()
        DisposableEffect(Unit) {
            UpdateUi.next = {
                val step = UpdateUi.step
                if (!step.busy) scope.launch {
                    try {
                        when (step) {
                            UpdateStep.Offered, UpdateStep.Cancelled -> {
                                UpdateUi.step = UpdateStep.Preparing
                                UpdateUi.percent = 0
                                val job = coroutineContext.job
                                UpdateUi.cancel = { job.cancel() }
                                val release = checkNotNull(UpdateUi.candidate)
                                withContext(Dispatchers.IO) {
                                    runtime.prepare(release.build, release.size, release.sha256,
                                        { percent -> scope.launch { if (job.isActive) UpdateUi.percent = percent } }
                                    ) { write -> downloadWindowsRelease(release, write) }
                                }
                                UpdateUi.step = UpdateStep.Verified
                            }
                            UpdateStep.Verified -> {
                                UpdateUi.step = UpdateStep.Installing
                                runtime.install()
                                close()
                            }
                            else -> {
                                UpdateUi.candidate = null
                                UpdateUi.step = UpdateStep.Checking
                                val release = withContext(Dispatchers.IO) { checkWindowsRelease() }
                                UpdateUi.step = when {
                                    release.build <= WINDOWS_PACKAGE_BUILD -> UpdateStep.Current
                                    runtime.isBlocked(release.build) -> UpdateStep.Blocked
                                    else -> {
                                        UpdateUi.candidate = release
                                        UpdateStep.Offered
                                    }
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        UpdateUi.step = UpdateStep.Cancelled
                        throw e
                    } catch (_: Exception) {
                        UpdateUi.step = if (UpdateUi.step == UpdateStep.Checking) UpdateStep.CheckFailed else UpdateStep.Failed
                    } finally { UpdateUi.cancel = null }
                }
            }
            onDispose { UpdateUi.next = null }
        }
    }
}
