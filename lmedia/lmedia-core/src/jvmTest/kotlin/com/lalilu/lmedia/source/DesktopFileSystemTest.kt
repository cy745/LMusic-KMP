package com.lalilu.lmedia.source

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DesktopFileSystemTest {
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
