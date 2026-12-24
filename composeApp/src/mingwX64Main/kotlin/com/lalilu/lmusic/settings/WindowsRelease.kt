package com.lalilu.lmusic.settings

import io.ktor.client.HttpClient
import io.ktor.client.engine.winhttp.WinHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.*
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.Buffer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

internal data class WindowsRelease(
    val version: String,
    val build: Int,
    val date: String,
    val size: Long,
    val sha256: String,
    val features: List<String>,
    val changes: List<String>,
    val fixes: List<String>,
)

private const val TRUSTED_HOST = "github.com"
private const val TRUSTED_OWNER = "cy745"
private const val TRUSTED_REPO = "LMusic-KMP"
private const val RELEASE_ASSET_HOST = "release-assets.githubusercontent.com"
private const val LATEST_METADATA_URL =
    "https://$TRUSTED_HOST/$TRUSTED_OWNER/$TRUSTED_REPO/releases/latest/download/lmusic-windows-x64.json"

private const val METADATA_MAX_BYTES = 64 * 1024
private const val DOWNLOAD_MAX_BYTES = 512L * 1024L * 1024L
private const val MAX_LIST_ITEMS = 50
private const val MAX_LIST_ITEM_LENGTH = 500
private const val MAX_SHA256_LENGTH = 64
private const val MAX_REDIRECTS = 8
private const val CONNECT_TIMEOUT_MILLIS = 15_000L
private const val SOCKET_TIMEOUT_MILLIS = 60_000L

internal fun parseRelease(text: String, embedded: Boolean = false): WindowsRelease {
    require(text.encodeToByteArray().size <= METADATA_MAX_BYTES) { "Release metadata exceeds limit" }
    val root = try {
        Json.parseToJsonElement(text)
    } catch (_: Exception) {
        throw IllegalArgumentException("Release metadata is not valid JSON")
    }
    val obj = root as? JsonObject ?: throw IllegalArgumentException("Release metadata must be a JSON object")

    val version = obj.requireString("version")
    val number = "(?:0|[1-9][0-9]*)"
    require(version.length <= 48 && Regex("$number[.]$number[.]$number(?:-beta[.][1-9][0-9]*)?").matches(version))
    val versionLong = strictLong(obj.require("build"), "build")
    require(versionLong in 1..Int.MAX_VALUE) { "Release version out of range" }
    val build = versionLong.toInt()
    val versionText = build.toString()
    require(versionText.length == 10) { "Release build must be 10 digits" }

    val date = obj.requireString("date")
    require(date == versionText.take(4) + "-" + versionText.substring(4,6) + "-" + versionText.substring(6,8))
    val year = versionText.substring(0, 4).toInt()
    val month = versionText.substring(4, 6).toInt()
    val day = versionText.substring(6, 8).toInt()
    require(month in 1..12 && day in 1..daysInMonth(year, month)) { "Release date is not a valid calendar date" }

    val size = strictLong(obj.require("size"), "size")
    require(size in 0..DOWNLOAD_MAX_BYTES) { "Release size out of range" }
    val sha256 = obj.requireString("sha256")
    val shaValid = sha256.length == MAX_SHA256_LENGTH && sha256.all { it in "0123456789abcdef" }
    if (embedded) {
        require((shaValid && size > 0L) || (size == 0L && sha256.isEmpty())) { "Release sha256 is invalid" }
    } else {
        require(size > 0L) { "Release size must be positive" }
        require(shaValid) { "Release sha256 is invalid" }
    }

    return WindowsRelease(
        version = version,
        build = build,
        date = date,
        size = size,
        sha256 = sha256,
        features = obj.requireStringList("features"),
        changes = obj.requireStringList("changes"),
        fixes = obj.requireStringList("fixes"),
    )
}

private fun JsonObject.require(name: String): JsonElement =
    this[name] ?: throw IllegalArgumentException("Missing field: $name")

private fun JsonObject.requireString(name: String): String {
    val primitive = require(name) as? JsonPrimitive ?: throw IllegalArgumentException("Field $name must be a string")
    if (!primitive.isString) throw IllegalArgumentException("Field $name must be a string")
    return primitive.content
}

private fun strictLong(element: JsonElement, name: String): Long {
    require(element is JsonPrimitive && !element.isString) { "Field $name must be an integer" }
    return element.longOrNull ?: throw IllegalArgumentException("Field $name must be an integer")
}

private fun JsonObject.requireStringList(name: String): List<String> {
    val array = require(name) as? JsonArray ?: throw IllegalArgumentException("Field $name must be an array")
    require(array.size <= MAX_LIST_ITEMS) { "Field $name has too many items" }
    return array.map { item ->
        val primitive = item as? JsonPrimitive
            ?: throw IllegalArgumentException("Field $name must contain strings")
        require(primitive.isString) { "Field $name must contain strings" }
        val value = primitive.content
        require(value.length <= MAX_LIST_ITEM_LENGTH) { "Field $name item is too long" }
        value
    }
}

private fun daysInMonth(year: Int, month: Int): Int = when (month) {
    1, 3, 5, 7, 8, 10, 12 -> 31
    4, 6, 9, 11 -> 30
    2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
    else -> 0
}

internal suspend fun checkWindowsRelease(): WindowsRelease {
    val buffer = Buffer()
    updateClient().use { client ->
        fetchAsset(client, LATEST_METADATA_URL, null) { data, n -> buffer.write(data, 0, n) }
    }
    return parseRelease(buffer.readByteArray().decodeToString(throwOnInvalidSequence = true))
}

internal suspend fun downloadWindowsRelease(release: WindowsRelease, write: (ByteArray, Int) -> Unit) {
    val version = release.version
    val url = "https://$TRUSTED_HOST/$TRUSTED_OWNER/$TRUSTED_REPO/releases/download/windows-$version/LMusic-$version-Windows-x64.zip"
    updateClient().use { fetchAsset(it, url, release.size, write) }
}

private fun updateClient() = HttpClient(WinHttp) {
    followRedirects = false
    install(HttpTimeout) {
        connectTimeoutMillis = CONNECT_TIMEOUT_MILLIS
        requestTimeoutMillis = 900_000L
        socketTimeoutMillis = SOCKET_TIMEOUT_MILLIS
    }
}

internal suspend fun fetchAsset(client: HttpClient, start: String, size: Long?, write: (ByteArray, Int) -> Unit) {
    val limit = size ?: METADATA_MAX_BYTES.toLong()
    require(limit in 1..DOWNLOAD_MAX_BYTES)
    var url = Url(start)
    repeat(MAX_REDIRECTS + 1) {
        require(url.protocol == URLProtocol.HTTPS && url.port == 443 && url.user == null && url.password == null)
        require(url.host == RELEASE_ASSET_HOST || (url.host == TRUSTED_HOST &&
            url.encodedPath.startsWith("/$TRUSTED_OWNER/$TRUSTED_REPO/releases/")))
        val next = client.prepareGet(url).execute { response ->
            if (response.status.value in listOf(301, 302, 303, 307, 308)) {
                val location = checkNotNull(response.headers[HttpHeaders.Location])
                return@execute URLBuilder(url).takeFrom(location).build()
            }
            check(response.status == HttpStatusCode.OK)
            response.headers[HttpHeaders.ContentLength]?.let {
                val length = it.toLong()
                check(length in 1..limit && (size == null || length == size))
            }
            val input = response.bodyAsChannel()
            val bytes = ByteArray(65536)
            var received = 0L
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.readAvailable(bytes, 0, bytes.size)
                if (count < 0) break
                received += count
                check(received <= limit)
                if (count > 0) write(bytes, count)
            }
            check(size == null || received == size)
            null
        } ?: return
        url = next
    }
    error("Too many release redirects")
}
