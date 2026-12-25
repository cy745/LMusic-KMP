package com.lalilu.lmedia.source

import com.lalilu.common.kv.KVContext
import com.lalilu.common.kv.testing.InMemoryKVSaver
import com.lalilu.lmedia.LMediaKV
import com.lalilu.lmedia.domain.source.SnapshotState
import com.lalilu.lmedia.writeMiniWav
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.name
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.io.IOException
import java.nio.file.Files
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DesktopFileSystemTest {
    @Test
    fun missingRootCannotReplaceTheLibraryWithAnEmptyScan() = runBlocking {
        val dir = createTempDirectory().toFile()
        dir.delete()
        assertFailsWith<IOException> { scanDesktopAudioFiles(PlatformFile(dir.absolutePath)) {} }
        Unit
    }

    @Test
    fun disappearingFileDoesNotAbortOtherTracks() = runBlocking {
        val dir = createTempDirectory().toFile()
        try {
            val removed = dir.resolve("removed.wav")
            writeMiniWav(removed, 1, 8000)
            writeMiniWav(dir.resolve("keep.WAV"), 1, 8000)
            val files = scanDesktopAudioFiles(PlatformFile(dir.absolutePath)) {
                if (it == removed.name) check(removed.delete())
            }
            assertEquals("keep.WAV", files.single().name)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun directoryLinksDoNotDuplicateTracks() = runBlocking {
        if (java.io.File.separatorChar != '/') return@runBlocking
        val dir = createTempDirectory()
        val link = dir.resolve("loop")
        try {
            writeMiniWav(dir.resolve("song.wav").toFile(), 1, 8000)
            Files.createSymbolicLink(link, dir)
            val files = withTimeout(5000) { scanDesktopAudioFiles(PlatformFile(dir.toString())) {} }
            assertEquals(1, files.size)
        } finally {
            Files.deleteIfExists(link)
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun untaggedTrackCanBeFoundAfterReopeningTheSource() = runBlocking {
        // Windows 正式版用 MinGW 的宽字符接口，中文路径由 WindowsMusicFolderTest 验证。
        val windowsJvm = System.getProperty("os.name").startsWith("Windows")
        val dir = createTempDirectory(if (windowsJvm) "library" else "音乐 目录").toFile().canonicalFile
        val saver = InMemoryKVSaver()
        KVContext.kvMap.clear()
        startKoin { modules(module { single { Json { ignoreUnknownKeys = true } } }) }
        try {
            val song = dir.resolve(if (windowsJvm) "untagged #100%.wav" else "无标题 #100%.wav")
            writeMiniWav(song, 1, 8000)
            repeat(2) { index ->
                val source = JvmFileSystemSource(LMediaKV(saver))
                try {
                    if (index == 0) source.selectDirectory(PlatformFile(dir.absolutePath)) else source.init()
                    val state = withTimeout(10000) { source.state.first { it !is SnapshotState.Loading } }
                    assertEquals(SnapshotState.Success, state)
                    val audio = source.snapshot.value!!.audios.single()
                    assertEquals(song.nameWithoutExtension, audio.title)
                    assertTrue(audio.subtitle.isNotBlank())
                    assertEquals(song.absolutePath, audio.extra?.get("path"))
                    if (index == 1) {
                        val before = source.snapshot.value
                        check(song.delete() && dir.delete())
                        source.refresh()
                        val failure = withTimeout(10000) { source.state.first { it !is SnapshotState.Loading } }
                        assertTrue(failure is SnapshotState.Error)
                        assertEquals(before, source.snapshot.value)
                        assertTrue("音乐文件夹" in failure.message)
                    }
                } finally {
                    source.deactivate()
                    KVContext.kvMap.clear()
                }
            }
        } finally {
            stopKoin()
            dir.deleteRecursively()
        }
    }

    @Test
    fun selectedFolderSurvivesRestartAndCanBeScanned() = runBlocking {
        val dir = createTempDirectory("音乐 文件夹").toFile().canonicalFile
        try {
            val song = dir.resolve("专辑/song.mp3")
            song.parentFile.mkdirs()
            song.writeBytes("ID3".encodeToByteArray() + ByteArray(48))
            dir.resolve("ignore.txt").writeText("not an audio file")
            val config = PlatformFile(dir.absolutePath).directoryConfig()
            val restored = Json.decodeFromString<FileSystemSourceConfig>(Json.encodeToString(config))
            assertEquals(dir.absolutePath, restored.displayPath)
            if (System.getProperty("os.name").startsWith("Mac")) {
                assertTrue(restored.bookmarkBase64.isNotEmpty())
            }
            val files = scanDesktopAudioFiles(restored.resolveDirectory()) {}
            assertEquals(song.absolutePath, files.single().absolutePath())
            assertEquals(dir.absolutePath, FileSystemSourceConfig(dir.absolutePath).resolveDirectory().absolutePath())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun corruptLegacyBookmarkPromptsReselectionWithoutShowingBinaryData() = runBlocking {
        val config = FileSystemSourceConfig("\u0000FileKitBookmark\u0000book\ufffd")
        assertEquals("", config.displayPath)
        val error = assertFailsWith<IllegalArgumentException> { config.resolveDirectory() }
        assertTrue(error.message.orEmpty().contains("重新选择"))
    }
}
