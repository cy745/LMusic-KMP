@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic.settings

import kotlinx.cinterop.toKString
import kotlinx.coroutines.runBlocking
import okio.HashingSink
import okio.blackholeSink
import okio.buffer
import okio.use
import platform.posix.getenv
import kotlin.test.Test
import kotlin.test.assertEquals

class NativeUpdateTest {
    // Opt-in smoke test against the public feed. Never opens the downloaded package.
    @Test
    fun checksAndVerifiesPublishedPackage() = runBlocking {
        val origin = getenv("LMUSIC_TEST_DOWNLOAD_ORIGIN")?.toKString() ?: return@runBlocking
        updateClient().use { client ->
            val release = latestRelease(client, origin, false)
            val hash = HashingSink.sha256(blackholeSink())
            var received = 0L
            hash.buffer().use { sink ->
                val url = if (origin.isEmpty()) githubArchive(release.version) else checkNotNull(release.cloudflare)
                fetchAsset(client, url, release.size, origin) { data, size ->
                    sink.write(data, 0, size)
                    received += size
                }
            }
            assertEquals(release.size, received)
            assertEquals(release.sha256, hash.hash.hex())
            println("Verified ${updateTarget.archiveName(release.version)} ($received bytes)")
        }
    }
}
