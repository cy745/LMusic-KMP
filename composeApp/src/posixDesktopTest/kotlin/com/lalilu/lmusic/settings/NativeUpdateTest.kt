@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic.settings

import kotlinx.cinterop.toKString
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException
import okio.Buffer
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.ForwardingFileSystem
import okio.IOException
import okio.Path
import okio.Sink
import okio.use
import platform.posix.getenv
import platform.posix.getpid
import kotlin.random.Random
import kotlin.test.*

class NativeUpdateTest {
    private val release = AppRelease(
        "1.2.3", 3, "2026-12-25", 2, "ok".encodeUtf8().sha256().hex(),
        emptyList(), emptyList(), emptyList(), cloudflare = "https://example.com/test",
    )
    private fun withPackage(test: suspend (Path) -> Unit) = runBlocking {
        val fs = FileSystem.SYSTEM
        val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "lmusic-update-${Random.nextLong()}"
        fs.createDirectory(dir, mustCreate = true)
        val file = dir / "test.pkg"
        try {
            test(file)
            assertTrue(fs.list(dir).all { it == file })
        } finally {
            fs.deleteRecursively(dir)
        }
    }

    @Test fun cleanupOnlyRemovesOldPackagesAndAbandonedDownloads() = withPackage { file ->
        val fs = FileSystem.SYSTEM
        val dir = checkNotNull(file.parent)
        val keep = listOf(
            updateTarget.archiveName(release.version), updateTarget.archiveName("personal"), "LMusic-notes.txt",
            "download-${getpid()}.part", "other.part",
            "download-0.part", "download-2147483648.part", "download-9999999.part.bak",
        )
        val remove = listOf(updateTarget.archiveName("1.2.2-beta.1"), "download-9999999.part")
        for (name in keep + remove) fs.write(dir / name) { writeUtf8("data") }
        val folder = dir / "download-9999998.part"
        fs.createDirectory(folder)

        cleanUpdateDirectory(dir / keep.first())

        for (name in remove) assertFalse(fs.exists(dir / name), name)
        assertTrue(fs.metadata(folder).isDirectory)
        fs.delete(folder)
        for (name in keep) {
            assertEquals("data", fs.read(dir / name) { readUtf8() }, name)
            fs.delete(dir / name)
        }
    }

    @Test fun lockedOldPackageDoesNotBlockCleanup() = withPackage { file ->
        val fs = object : ForwardingFileSystem(FileSystem.SYSTEM) {
            override fun delete(path: Path, mustExist: Boolean): Unit = throw IOException("locked")
        }
        val old = checkNotNull(file.parent) / updateTarget.archiveName("1.2.2")
        fs.write(old) { writeUtf8("data") }
        cleanUpdateDirectory(file, fs)
        assertTrue(fs.exists(old))
        FileSystem.SYSTEM.delete(old)
    }

    @Test fun fallbackTruncatesAndVerifiesBeforeOpening() = withPackage { file ->
        val requests = mutableListOf<String>()
        val progress = mutableListOf<Pair<String, Int>>()
        downloadPackage(release, UpdateIntent.Primary, file, onProgress = { source, percent ->
            progress.add(source to percent)
        }) { url, write ->
            requests.add(url)
            if (url == release.cloudflare) {
                write("partial".encodeToByteArray(), 7)
                error("connection lost")
            }
            assertEquals("GitHub" to 0, progress.last())
            write("ok".encodeToByteArray(), 2)
        }
        assertEquals(listOf(release.cloudflare, githubArchive(release.version)), requests)
        val opened = mutableListOf<String>()
        assertEquals(UpdateStep.OpenFailed, openVerifiedPackage(release, file) { opened.add(it); false })
        assertEquals(listOf(file.toString(), file.parent.toString()), opened)
        assertTrue(UpdateStep.OpenFailed.canOpenPackage)
        assertFalse(UpdateStep.OpenFailed.canDownload)
        assertEquals(UpdateStep.PackageReady, openVerifiedPackage(release, file) { true })
        FileSystem.SYSTEM.write(file) { writeUtf8("xx") }
        assertFailsWith<IllegalStateException> { openVerifiedPackage(release, file) { fail("unverified") } }
    }

    @Test fun corruptedDownloadRetriesViaGitHub() = withPackage { file ->
        val urls = mutableListOf<String>()
        downloadPackage(release, UpdateIntent.Primary, file) { url, write ->
            urls.add(url)
            write((if (url == release.cloudflare) "xx" else "ok").encodeToByteArray(), 2)
        }
        assertEquals(listOf(release.cloudflare, githubArchive(release.version)), urls)
        assertEquals("ok", FileSystem.SYSTEM.read(file) { readUtf8() })
    }

    @Test fun failedFileWriteDoesNotStartAnotherDownload() = diskFailure(65536) { sink ->
        object : Sink by sink {
            override fun write(source: Buffer, byteCount: Long): Unit = throw IOException("disk full")
        }
    }

    @Test fun failedFileCloseDoesNotStartAnotherDownload() = diskFailure(2) { sink ->
        object : Sink by sink {
            override fun close() {
                sink.close()
                throw IOException("disk full")
            }
        }
    }

    private fun diskFailure(size: Int, failingSink: (Sink) -> Sink) = withPackage { file ->
        val fs = object : ForwardingFileSystem(FileSystem.SYSTEM) {
            override fun sink(file: Path, mustCreate: Boolean) = failingSink(super.sink(file, mustCreate))
        }
        val requests = mutableListOf<String>()
        assertFailsWith<IOException> {
            downloadPackage(release.copy(size = size.toLong()), UpdateIntent.Primary, file, fs) { url, write ->
                requests.add(url)
                write(ByteArray(size), size)
            }
        }
        assertEquals(listOf(release.cloudflare), requests)
        assertFalse(fs.exists(file))
    }

    @Test fun cancellationAndBadPackagesNeverReplaceTheInstaller() = withPackage { file ->
        val fs = FileSystem.SYSTEM
        fs.write(file) { writeUtf8("previous") }
        var attempts = 0
        assertFailsWith<CancellationException> {
            downloadPackage(release, UpdateIntent.Primary, file) { _, _ ->
                attempts++
                throw CancellationException()
            }
        }
        assertEquals(1, attempts)
        assertFailsWith<IllegalStateException> {
            downloadPackage(release, UpdateIntent.GitHub, file) { url, write ->
                assertEquals(githubArchive(release.version), url)
                attempts++
                write("xx".encodeToByteArray(), 2)
            }
        }
        assertEquals(2, attempts)
        assertEquals("previous", fs.read(file) { readUtf8() })
    }

    // Opt-in smoke test against the public feed. Never opens the downloaded package.
    @Test fun checksAndVerifiesPublishedPackage() = withPackage { file ->
        val origin = getenv("LMUSIC_TEST_DOWNLOAD_ORIGIN")?.toKString() ?: return@withPackage
        updateClient().use { client ->
            val latest = latestRelease(client, origin, false)
            downloadPackage(latest, UpdateIntent.Primary, file) { url, write ->
                fetchAsset(client, url, latest.size, origin, write)
            }
            assertEquals(latest.size, FileSystem.SYSTEM.metadata(file).size)
            println("Verified ${updateTarget.archiveName(latest.version)} (${latest.size} bytes)")
        }
    }
}
