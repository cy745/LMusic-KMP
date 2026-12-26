@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmedia.source

import com.lalilu.lmedia.Taglib
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.cinterop.*
import kotlinx.coroutines.runBlocking
import platform.posix.*
import kotlin.io.encoding.Base64
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith
import kotlinx.io.IOException

class PosixMusicFolderTest {
    @Test
    fun incompleteListingFailsButVanishedEntriesAreSkipped() = runBlocking {
        checkScanError("EOF", 0)
        checkScanError("gone", ENOENT, entry = true)
        checkScanError("protected", EACCES, entry = true)
        assertFailsWith<IOException> { checkScanError("listing", EIO) }
        assertFailsWith<IOException> { checkScanError("subfolder", EIO, entry = true) }
        assertFailsWith<IOException> { checkScanError("root", EACCES) }
        assertFailsWith<IOException> {
            scanDesktopAudioFiles(PlatformFile("/tmp/LMusic-missing-${Random.nextLong()}")) {}
        }
        Unit
    }

    @Test
    fun scansUnicodePathAndKeepsBothArtists() = runBlocking {
        val directory = "/tmp/LMusic-音乐-${Random.nextLong().toULong()}"
        check(mkdir(directory, 448.convert()) == 0)
        val path = "$directory/星☆.flac"
        try {
            // 100 ms of generated mono silence with independent Vorbis ARTIST comments.
            val bytes = Base64.decode(
                "ZkxhQwAAACICQAJAAAAAAASVAfQA8AAAAAAAAAAAAAAAAAAAAAAAAAAAhAAAUwYAAABMTXVz" +
                    "aWMEAAAAEgAAAFRJVExFPVVuaWNvZGUgc2NhbgwAAABBUlRJU1Q9Rmlyc3QNAAAAQVJUSVNU" +
                    "PVNlY29uZAoAAABBTEJVTT1EZW1v//gkCADKAAAAznb/+GQIAd/lAAAAzwo="
            )
            memScoped {
                val file = assertNotNull(fopen(path, "wb"))
                try {
                    assertEquals(bytes.size, bytes.usePinned { fwrite(it.addressOf(0), 1u, bytes.size.convert(), file) }.toInt())
                } finally {
                    fclose(file)
                }
            }
            val config = PlatformFile(directory).directoryConfig()
            assertTrue(config.displayPath.contains("音乐"))
            val found = scanDesktopAudioFiles(config.resolveDirectory()) { set_posix_errno(EIO) }.single()
            assertTrue(found.desktopPath().endsWith("/星☆.flac"))
            val metadata = assertNotNull(Taglib.readMetadata(found.desktopPath()))
            assertEquals("Unicode scan", metadata.title)
            assertEquals("First/Second", metadata.artist)
            assertEquals("Demo", metadata.album)
            val file = memScoped { assertNotNull(fopen(path, "rb")) }
            try {
                assertEquals(metadata, Taglib.readMetadata(fileno(file)))
            } finally {
                fclose(file)
            }
            assertTrue(Taglib.version().isNotBlank())
        } finally {
            unlink(path)
            rmdir(directory)
        }
    }
}
