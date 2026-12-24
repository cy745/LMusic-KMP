package com.lalilu.lmusic.settings

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private const val VALID_SHA = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

class WindowsReleaseTest {
    @Test
    fun displayVersionIsIndependentOfBuild() {
        assertEquals("1.2.0-beta.1", parseRelease(json().replace("1.0.0","1.2.0-beta.1")).version)
        for (name in listOf("01.0.0", "1.0", "1.0.0-beta.0", "foo/bar", "1.2.3?")) {
            assertFailsWith<IllegalArgumentException> { parseRelease(json().replace("1.0.0",name)) }
        }
        if (com.lalilu.lmusic.WINDOWS_PACKAGE_BUILD > 0) {
            val embedded = kotlin.io.encoding.Base64.decode(com.lalilu.lmusic.WINDOWS_NOTES).decodeToString()
            assertEquals(com.lalilu.lmusic.WINDOWS_PACKAGE_BUILD,parseRelease(embedded,true).build)
        }
    }

    @Test
    fun redirectedDownloadChecksOriginAndLength() = runTest {
        val start = "https://github.com/cy745/LMusic-KMP/releases/latest/download/lmusic-windows-x64.json"
        var location = "https://release-assets.githubusercontent.com/test"
        val engine = MockEngine { request ->
            if (request.url.host == "github.com") respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location,location))
            else respond("abc")
        }
        HttpClient(engine) { followRedirects = false }.use { client ->
            val buffer = okio.Buffer()
            fetchAsset(client,start,3L) { bytes,n -> buffer.write(bytes,0,n) }
            assertEquals("abc",buffer.readUtf8())
            for (size in listOf(2L,4L)) {
                assertFailsWith<IllegalStateException> { fetchAsset(client,start,size) { _,_ -> } }
            }
            location = "https://example.com/fake"
            assertFailsWith<IllegalArgumentException> { fetchAsset(client,start,null) { _,_ -> } }
        }
    }

    private fun json(
        version: String = "2026010112",
        date: String = "2026-01-01",
        size: String = "1048576",
        sha256: String = "\"$VALID_SHA\"",
        features: String = """["a","b"]""",
        changes: String = """["c"]""",
        fixes: String = """["d","e"]""",
    ): String = """{"version":"1.0.0","build":$version,"date":"$date","size":$size,"sha256":$sha256,"features":$features,"changes":$changes,"fixes":$fixes}"""

    @Test
    fun parsesValidRelease() {
        val release = parseRelease(json())
        assertEquals("1.0.0", release.version)
        assertEquals(2026010112, release.build)
        assertEquals("2026-01-01", release.date)
        assertEquals(1048576L, release.size)
        assertEquals(VALID_SHA, release.sha256)
        assertEquals(listOf("a", "b"), release.features)
        assertEquals(listOf("c"), release.changes)
        assertEquals(listOf("d", "e"), release.fixes)
    }

    @Test
    fun parsesEmptyListsAndLeapDay() {
        val release = parseRelease(
            json(
                version = "2024022910",
                date = "2024-02-29",
                features = "[]",
                changes = "[]",
                fixes = "[]",
            )
        )
        assertEquals(2024022910, release.build)
        assertEquals(emptyList(), release.features)
        assertEquals(emptyList(), release.changes)
        assertEquals(emptyList(), release.fixes)
    }

    @Test
    fun rejectsInvalidJsonOrRoot() {
        assertFailsWith<IllegalArgumentException> { parseRelease("not json") }
        assertFailsWith<IllegalArgumentException> { parseRelease("[]") }
        assertFailsWith<IllegalArgumentException> { parseRelease("{}") }
        assertFailsWith<IllegalArgumentException> { parseRelease(json() + " trailing") }
    }

    @Test
    fun rejectsVersionProblems() {
        assertFailsWith<IllegalArgumentException> { parseRelease(json(version = "0", date = "0")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(version = "-1", date = "-1")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(version = "202601011", date = "2026-01-01")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(version = "20260101123", date = "2026-01-01")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(version = "\"2026010112\"")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(version = "2026010112.0")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(features = "[\"a\",1]")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(changes = "[null]")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(fixes = "\"d\"")) }
    }

    @Test
    fun requiresDateMatchesVersion() {
        assertFailsWith<IllegalArgumentException> { parseRelease(json(date = "2026-01-02")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(date = "20260101 ")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(version = "2026130112", date = "2026-13-01")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(version = "2026023012", date = "2026-02-30")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(version = "2025022912", date = "2025-02-29")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(version = "2026043112", date = "2026-04-31")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(version = "2026000112", date = "2026-00-01")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(version = "2026010012", date = "2026-01-00")) }
    }

    @Test
    fun validatesSizeBounds() {
        assertFailsWith<IllegalArgumentException> { parseRelease(json(size = "0")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(size = "-1")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(size = "${512L * 1024 * 1024 + 1}")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(size = "\"1024\"")) }
        val max = parseRelease(json(size = "${512L * 1024 * 1024}"))
        assertEquals(512L * 1024 * 1024, max.size)
        val min = parseRelease(json(size = "1"))
        assertEquals(1L, min.size)
    }

    @Test
    fun validatesSha256() {
        assertFailsWith<IllegalArgumentException> { parseRelease(json(sha256 = "\"${VALID_SHA.uppercase()}\"")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(sha256 = "\"${VALID_SHA.dropLast(1)}\"")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(sha256 = "\"${VALID_SHA}0\"")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(sha256 = "\"\"")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(sha256 = "\"${VALID_SHA.dropLast(1)}g\"")) }
    }

    @Test
    fun embeddedAllowsZeroSizeAndEmptyShaOnly() {
        val zero = parseRelease(json(size = "0", sha256 = "\"\""), embedded = true)
        assertEquals(0L, zero.size)
        assertEquals("", zero.sha256)

        val normal = parseRelease(json(), embedded = true)
        assertEquals(VALID_SHA, normal.sha256)

        assertFailsWith<IllegalArgumentException> { parseRelease(json(size = "0", sha256 = "\"\""), embedded = false) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(size = "0", sha256 = "\"$VALID_SHA\""), embedded = true) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(size = "1", sha256 = "\"\""), embedded = true) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(size = "0", sha256 = "\"${VALID_SHA.uppercase()}\""), embedded = true) }
    }

    @Test
    fun validatesListLimits() {
        val many = (1..51).joinToString(",", "[", "]") { "\"item$it\"" }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(features = many)) }
        val fifty = (1..50).joinToString(",", "[", "]") { "\"item$it\"" }
        assertEquals(50, parseRelease(json(features = fifty)).features.size)

        val longItem = "\"" + "x".repeat(501) + "\""
        assertFailsWith<IllegalArgumentException> { parseRelease(json(changes = "[$longItem]")) }
        val maxItem = "\"" + "x".repeat(500) + "\""
        assertEquals(500, parseRelease(json(changes = "[$maxItem]")).changes.single().length)
    }

    @Test
    fun rejectsOversizedMetadata() {
        val huge = " ".repeat(64 * 1024 + 1)
        assertFailsWith<IllegalArgumentException> { parseRelease(json() + huge) }
    }

    @Test
    fun rejectsMissingFieldsAndWrongTypes() {
        assertFailsWith<IllegalArgumentException> {
            parseRelease("""{"date":"2026-01-01","size":1,"sha256":"$VALID_SHA","features":[],"changes":[],"fixes":[]}""")
        }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(date = "2026")) }
        assertFailsWith<IllegalArgumentException> { parseRelease(json(features = "[\"a\",[]]")) }
        assertFailsWith<IllegalArgumentException> {
            parseRelease("""{"version":2026010112,"date":20260101,"size":1,"sha256":"$VALID_SHA","features":[],"changes":[],"fixes":[]}""")
        }
    }
}
