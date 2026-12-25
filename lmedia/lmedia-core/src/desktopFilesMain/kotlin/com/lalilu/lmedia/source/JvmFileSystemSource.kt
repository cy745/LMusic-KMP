package com.lalilu.lmedia.source

import co.touchlab.kermit.Logger
import com.lalilu.common.ext.io
import com.lalilu.common.ext.md5
import com.lalilu.common.kv.KVItem
import com.lalilu.lmedia.LMediaKV
import com.lalilu.lmedia.Taglib
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmedia.domain.source.MediaData
import com.lalilu.lmedia.domain.source.MediaDataSource
import com.lalilu.lmedia.domain.source.MediaSource
import com.lalilu.lmedia.domain.source.MediaSourceStateStore
import com.lalilu.lmedia.domain.source.Snapshot
import com.lalilu.lmedia.domain.source.SnapshotState
import com.lalilu.lmedia.domain.model.toAudioExtra
import io.github.vinceglb.filekit.*
import io.ktor.http.decodeURLPart
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.koin.core.annotation.Single
import kotlinx.io.files.FileNotFoundException
import kotlin.io.encoding.Base64

// FileKit on macOS returns a percent-encoded file URL. POSIX and VLC need the filesystem path.
internal fun PlatformFile.desktopPath(): String {
    val value = absolutePath()
    return if (value.startsWith("file:///")) value.substring(7).decodeURLPart() else value
}

internal suspend fun PlatformFile.directoryConfig(): FileSystemSourceConfig {
    val path = desktopPath()
    val bytes = bookmarkData().bytes
    return FileSystemSourceConfig(
        directoryBookmark = path,
        bookmarkBase64 = if (bytes.contentEquals(path.encodeToByteArray())) "" else Base64.encode(bytes),
    )
}

// 旧版把二进制书签当成 UTF-8 保存，含 NUL 的内容不能再当成路径显示或使用。
internal val FileSystemSourceConfig.displayPath: String
    get() = directoryBookmark.takeUnless { '\u0000' in it }.orEmpty()

internal suspend fun FileSystemSourceConfig.resolveDirectory(): PlatformFile {
    require(displayPath.isNotBlank()) { "目录授权信息已损坏，请重新选择音乐文件夹" }
    try {
        val bytes = if (bookmarkBase64.isEmpty()) directoryBookmark.encodeToByteArray() else Base64.decode(bookmarkBase64)
        return PlatformFile.fromBookmarkData(bytes)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        throw IllegalStateException("无法打开音乐文件夹，请检查目录和访问权限或重新选择文件夹", error)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@Single(binds = [MediaSource::class, MediaDataSource::class])
class JvmFileSystemSource(
    kv: LMediaKV,
) : MediaSource, MediaDataSource {
    // 已用于配置前缀和数据库来源归属；虽然名称不够准确，但不能在无迁移时直接改动。
    override val name: String = "AndroidFileSystemSource"
    override val dataSource: MediaDataSource = this

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val stateStore = MediaSourceStateStore()
    override val state: StateFlow<SnapshotState> = stateStore.state
    override val snapshot: StateFlow<Snapshot?> = stateStore.snapshot
    override val contentState = stateStore.contentState
    private var loadingJob: Job? = null

    val directoryPath: String get() = config.value.displayPath

    private val config: KVItem<FileSystemSourceConfig> = kv.obtain(
        key = "${name}Config",
        defaultValue = FileSystemSourceConfig(),
    ).apply { disableAutoSave() }

    override fun init() {
        if (config.value.directoryBookmark.isNotBlank()) {
            refresh(preserveReady = false)
        } else {
            stateStore.content.unavailable("Directory not configured")
        }
    }

    override suspend fun deactivate() {
        loadingJob?.cancelAndJoin()
        loadingJob = null
        stateStore.reset()
        stateStore.content.unavailable("Source disabled")
    }

    suspend fun selectDirectory(directory: PlatformFile) {
        config.value = directory.directoryConfig()
        config.save()
        refresh(preserveReady = false)
    }

    fun cancel() {
        Logger.i(tag = name, messageString = "Cancel requested")
        loadingJob?.cancel()
        stateStore.content.unavailable("Cancelled", preserveReady = true)
    }

    fun reset() {
        Logger.i(tag = name, messageString = "Reset requested")
        loadingJob?.cancel()
        stateStore.content.unavailable("Directory not configured")
        loadingJob = scope.launch { stateStore.reset() }
    }

    fun refresh(preserveReady: Boolean = true) {
        val taskId = stateStore.tryBegin() ?: return
        loadingJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                yield()
                if (!stateStore.isActive(taskId)) return@launch
                stateStore.content.preparing(preserveReady = preserveReady)
                if (stateStore.succeed(taskId, load(taskId)) != null) {
                    stateStore.content.ready()
                }
            } catch (cancelled: CancellationException) {
                if (stateStore.cancel(taskId)) {
                    stateStore.content.unavailable("Cancelled", preserveReady = true)
                }
                throw cancelled
            } catch (throwable: Throwable) {
                Logger.e(tag = name, throwable = throwable, messageString = "Scan failed")
                if (stateStore.fail(taskId, throwable.message ?: "Unknown error")) {
                    stateStore.content.unavailable(
                        throwable.message ?: "Unknown error",
                        preserveReady = preserveReady,
                    )
                }
            }
        }
    }

    private suspend fun load(taskId: Long): List<LAudio> = withContext(Dispatchers.Unconfined) {
        val root = config.value.resolveDirectory()
        val files = scanDesktopAudioFiles(root) { name ->
            stateStore.updateLoading(taskId, name, 0f)
        }

        val semaphore = Semaphore(8)
        files.mapIndexed { index, file ->
            async(Dispatchers.io) {
                semaphore.withPermit {
                    val path = file.desktopPath()
                    val metadata = Taglib.readMetadata(path = path)
                        ?: return@async null
                    ensureActive()
                    val title = metadata.title?.takeIf { it.isNotBlank() }
                        ?: file.name.substringBeforeLast('.').ifBlank { file.name }
                    stateStore.updateLoading(
                        taskId = taskId,
                        message = title,
                        progress = (index + 1).toFloat() / files.size.coerceAtLeast(1),
                    )
                    LAudio(
                        id = "${LAudio.ID_PREFIX}${path.md5()}",
                        title = title,
                        subtitle = metadata.artist.orEmpty().ifBlank { "Unknown" },
                        mediaSourceName = name,
                        extra = metadata.toAudioExtra(mapOf("path" to path)),
                    )
                }
            }
        }.awaitAll().filterNotNull()
    }

    override suspend fun getLyric(song: LAudio): String? = withContext(Dispatchers.io) {
        val path = song.extra?.get("path") ?: return@withContext null
        Taglib.getLyric(path = path)
            ?: throw FileNotFoundException("Not found lyric for $path")
    }

    override suspend fun getPicture(song: LAudio): MediaData? = withContext(Dispatchers.io) {
        val path = song.extra?.get("path") ?: return@withContext null
        val picture = Taglib.getPicture(path = path)
            ?: throw FileNotFoundException("Not found picture for $path")
        MediaData.Bytes(picture)
    }

    override suspend fun getMedia(song: LAudio): MediaData? = withContext(Dispatchers.io) {
        song.extra?.get("path")?.let(MediaData::Url)
    }
}
