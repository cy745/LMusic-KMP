package com.lalilu.lmusic.settings

import com.lalilu.lmusic.StartupCheck
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.*

private const val CDN = "https://downloads.example.com"
private const val LATEST = "$REPOSITORY/releases/latest/download/latest.json"
private const val ZIP = "LMusic-1.0.2-Windows-x64.zip"

private fun manifest() = """
    {"schema":1,"version":"1.0.2","build":2026122403,"date":"2026-12-24","channel":"stable",
     "affectedPlatforms":["android","web"],"lastAffectedBuild":{"windows":2026122402,"android":2026122403,"web":2026122403},
     "changelog":{"features":[],"changes":[{"platforms":["android","web"],"text":"保留播放位置。"}],"fixes":[]},
     "assets":{"windows-x64-update":{"name":"$ZIP","size":3,"sha256":"${"a".repeat(64)}",
        "cloudflare":"$CDN/releases/1.0.2/$ZIP","github":"$REPOSITORY/releases/download/v1.0.2/$ZIP"}}}
""".trimIndent()

class WindowsUpdateTest {
    @Test
    fun releaseSummaryIsOptionalAndDoesNotChangePlatformNotes() {
        val original = parseManifest(manifest(), "stable", CDN)
        assertNull(original.summary)
        val text = "桌面端可在播放队列里搜歌。"
        val json = manifest().replaceFirst("{", """{"summary":"$text",""")
        assertEquals(original.copy(summary = text), parseManifest(json, "stable", CDN))
        assertEquals(original, parseManifest(json.replace(text, "字".repeat(161)), "stable", CDN))
    }

    @Test
    fun androidRequiresItsOwnApkAndOnlyOffersRelevantChanges() {
        val apk = "LMusic-1.0.2-Android.apk"
        val json = manifest().replace("windows-x64-update", "android").replace(ZIP, apk)
        fun parse(text: String) = parseManifest(text, "stable", CDN, UpdateTarget.Android)
        val release = parse(json)
        assertEquals("$CDN/releases/1.0.2/$apk", release.cloudflare)
        assertEquals(UpdateStep.Offered, releaseStep(2026122402, release) { false })
        val web = parse(json.replace("\"android\",\"web\"", "\"web\"")
            .replace("\"android\":2026122403", "\"android\":2026122402"))
        assertEquals(UpdateStep.OtherPlatforms, releaseStep(2026122402, web) { false })
        assertEquals(UpdateStep.Offered, releaseStep(2026122401, web) { false })
        assertFailsWith<IllegalArgumentException> { parse(json.replace(apk, ZIP)) }
        assertFailsWith<IllegalArgumentException> { parse(manifest()) }
    }

    @Test
    fun oneStartupCheckAcrossRebindingsAndNoPolling() = runTest {
        val startup = StartupCheck()
        var checks = 0
        repeat(5) { startup.once { checks++ } }
        testScheduler.advanceUntilIdle()
        assertEquals(1, checks)
    }

    @Test
    fun platformOnlyNoticeVersusMissedWindowsFix() {
        val release = parseManifest(manifest(), "stable", CDN)
        assertEquals(listOf("【Android、Web】保留播放位置。"), release.changes)
        assertEquals("$CDN/releases/1.0.2/$ZIP", release.cloudflare)
        assertEquals(UpdateStep.Current, releaseStep(2026122403, release) { error("not newer") })
        val notice = releaseStep(2026122402, release) { error("not applicable") }
        assertEquals(UpdateStep.OtherPlatforms, notice)
        assertFalse(notice.canDownload)
        assertEquals(release, displayedRelease(notice, null, release))
        assertEquals(UpdateStep.Offered, releaseStep(2026122401, release) { false })
        assertEquals(UpdateStep.Blocked, releaseStep(2026122401, release) { it == 2026122403 })
        val windows = manifest().replace("\"android\",\"web\"", "\"windows\"")
            .replace("2026122402", "2026122403")
        val update = parseManifest(windows, "stable", CDN)
        assertEquals(listOf("保留播放位置。"), update.changes)
        assertEquals(UpdateStep.Offered, releaseStep(2026122402, update) { false })
    }

    @Test
    fun rejectsInconsistentManifestAndNeverUsesAnUnconfiguredMirror() {
        val json = manifest()
        for (bad in listOf(json.replace("\"schema\":1", "\"schema\":2"),
            json.replace("2026122402", "2026122404"), json.replace("2026122402", "2026122403"),
            json.replace("v1.0.2/", "v1.0.1/"), json.replace("windows-x64-update", "android"),
            json.replace("github.com", "example.com"), json.replace("stable", "beta"),
            json.replace("\"size\":3", "\"size\":0"), json.replace("a".repeat(64), "a".repeat(63)))) {
            assertFailsWith<IllegalArgumentException> { parseManifest(bad, "stable", CDN) }
        }
        assertNull(parseManifest(json, "stable", "").cloudflare)
        assertNull(parseManifest(json.replace(CDN, "$CDN.evil.test"), "stable", CDN).cloudflare)
    }

    @Test
    fun manualCheckIsFreshAndInvalidCdnResponseFallsBackOnce() = runTest {
        val requests = mutableListOf<String>()
        val engine = MockEngine { request ->
            requests.add(request.url.toString())
            respond(if (requests.size == 1) "<html>offline</html>" else manifest())
        }
        HttpClient(engine).use { client ->
            assertEquals("1.0.2", latestRelease(client, CDN, false).version)
            latestRelease(client, CDN, false)
            latestRelease(client, "", false)
        }
        val primary = "$CDN/stable/latest.json"
        assertEquals(listOf(primary, LATEST, primary, LATEST), requests)
    }

    @Test
    fun githubFallbackFollowsVersionAndSignedAssetRedirects() = runTest {
        val versioned = "$REPOSITORY/releases/download/v1.0.2/latest.json"
        val signed = "https://release-assets.githubusercontent.com/asset?sig=a%2Bb%2Fc%3D&sp=r"
        val engine = MockEngine { request ->
            when (val url = request.url.toString()) {
                "$CDN/stable/latest.json" -> respond("", HttpStatusCode.BadGateway)
                LATEST -> respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, versioned))
                versioned -> respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, signed))
                signed -> respond(manifest())
                else -> error("Unexpected URL: $url")
            }
        }
        HttpClient(engine) { followRedirects = false }.use { client ->
            assertEquals("1.0.2", latestRelease(client, CDN, false).version)
            assertEquals(4, engine.requestHistory.size)
        }
    }

    @Test
    fun betaComparesWithStableAndStableNeverRequestsBeta() = runTest {
        val preview = manifest().replace("1.0.2", "1.0.3-beta.1")
            .replace("stable", "beta").replace("2026122403", "2026122404")
        val engine = MockEngine { request ->
            respond(if (request.url.encodedPath.startsWith("/beta/")) preview else manifest())
        }
        HttpClient(engine).use { client ->
            assertEquals("1.0.2", latestRelease(client, CDN, false).version)
            assertEquals(1, engine.requestHistory.size)
            assertEquals("1.0.3-beta.1", latestRelease(client, CDN, true).version)
        }
    }

    @Test
    fun noBackgroundRetryOnFailureOrCancellation() = runTest {
        val offline = MockEngine { respond("", HttpStatusCode.ServiceUnavailable) }
        HttpClient(offline).use {
            assertFailsWith<IllegalStateException> { latestRelease(it, CDN, false) }
            assertEquals(2, offline.requestHistory.size)
        }
        var count = 0
        val cancelled = MockEngine { count++; throw CancellationException("stop") }
        HttpClient(cancelled).use {
            assertFailsWith<CancellationException> { latestRelease(it, CDN, false) }
            assertEquals(1, count)
        }
    }

    @Test
    fun bothArchivesUseIdenticalLengthAndIndependentRequests() = runTest {
        val release = parseManifest(manifest(), "stable", CDN)
        val engine = MockEngine { request ->
            respond(if (request.url.host == "github.com") "abc" else "ab")
        }
        HttpClient(engine).use { client ->
            assertFailsWith<IllegalStateException> {
                fetchAsset(client, checkNotNull(release.cloudflare), release.size, CDN) { _, _ -> }
            }
            val buffer = okio.Buffer()
            fetchAsset(client, githubArchive(release.version), release.size, CDN) { data, n -> buffer.write(data, 0, n) }
            assertEquals("abc", buffer.readUtf8())
        }
    }
}
