@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmedia.source

import com.lalilu.lmedia.Taglib
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import kotlinx.cinterop.*
import kotlinx.coroutines.runBlocking
import platform.posix._wfopen
import platform.posix.fclose
import platform.posix.fileno
import platform.posix.fwrite
import platform.windows.*
import kotlin.io.encoding.Base64
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WindowsMusicFolderTest {
    @Test
    fun scansUnicodePathAndKeepsBothArtists() = runBlocking {
        val temp = memScoped {
            val buffer = allocArray<WCHARVar>(MAX_PATH + 1)
            val length = GetTempPathW((MAX_PATH + 1).toUInt(), buffer)
            check(length in 1u..MAX_PATH.toUInt()) { "GetTempPathW returned $length (Win32 ${GetLastError()})" }
            buffer.toKString()
        }
        val directory = "${temp}LMusic-音乐-${Random.nextLong().toULong()}"
        check(CreateDirectoryW(directory, null) != 0) { "Cannot create $directory (Win32 ${GetLastError()})" }
        val path = "$directory\\星☆.flac"
        try {
            // 100 ms of generated mono silence with independent Vorbis ARTIST comments.
            val bytes = Base64.decode(
                "ZkxhQwAAACICQAJAAAAAAASVAfQA8AAAAAAAAAAAAAAAAAAAAAAAAAAAhAAAUwYAAABMTXVz" +
                    "aWMEAAAAEgAAAFRJVExFPVVuaWNvZGUgc2NhbgwAAABBUlRJU1Q9Rmlyc3QNAAAAQVJUSVNU" +
                    "PVNlY29uZAoAAABBTEJVTT1EZW1v//gkCADKAAAAznb/+GQIAd/lAAAAzwo="
            )
            memScoped {
                val file = assertNotNull(_wfopen(path.wcstr.ptr, "wb".wcstr.ptr))
                try {
                    assertEquals(bytes.size, bytes.usePinned { fwrite(it.addressOf(0), 1u, bytes.size.convert(), file) }.toInt())
                } finally {
                    fclose(file)
                }
            }
            val found = scanDesktopAudioFiles(PlatformFile(directory)) {}.single()
            val metadata = assertNotNull(Taglib.readMetadata(found.absolutePath()))
            assertEquals("Unicode scan", metadata.title)
            assertEquals("First/Second", metadata.artist)
            assertEquals("Demo", metadata.album)
            val file = memScoped { assertNotNull(_wfopen(path.wcstr.ptr, "rb".wcstr.ptr)) }
            try {
                assertEquals(metadata, Taglib.readMetadata(fileno(file)))
            } finally {
                fclose(file)
            }
            assertTrue(Taglib.version().isNotBlank())
        } finally {
            DeleteFileW(path)
            RemoveDirectoryW(directory)
        }
    }
}
