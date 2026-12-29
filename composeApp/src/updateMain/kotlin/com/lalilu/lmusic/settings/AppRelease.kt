package com.lalilu.lmusic.settings

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.*
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CancellationException
import okio.Buffer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

internal data class AppRelease(
    val version: String,
    val build: Int,
    val date: String,
    val size: Long,
    val sha256: String,
    val features: List<String>,
    val changes: List<String>,
    val fixes: List<String>,
    val lastAffectedBuild: Int = build,
    val cloudflare: String? = null,
    val summary: String? = null,
)

private const val RELEASE_ASSET_HOST = "release-assets.githubusercontent.com"
private const val GITHUB_LATEST = "$REPOSITORY/releases/latest/download/latest.json"

private fun isReleaseVersion(version: String): Boolean {
    val number = "(?:0|[1-9][0-9]*)"
    return version.length <= 48 && Regex("$number[.]$number[.]$number(?:-beta[.][1-9][0-9]*)?").matches(version)
}

internal enum class UpdateTarget(val platform: String, val asset: String, private val suffix: String) {
    Windows("windows", "windows-x64-update", "Windows-x64.zip"),
    MacOS("macos", "macos-arm64", "macOS-arm64.dmg"),
    Linux("linux", "linux-x64", "Linux-x64.deb"),
    Android("android", "android", "Android.apk");

    fun archiveName(version: String) = "LMusic-$version-$suffix"

    fun isArchive(name: String): Boolean {
        val version = name.removePrefix("LMusic-").removeSuffix("-$suffix")
        return name == archiveName(version) && isReleaseVersion(version)
    }
}

internal fun githubArchive(version: String, target: UpdateTarget = updateTarget) =
    "$REPOSITORY/releases/download/v$version/${target.archiveName(version)}"

private const val METADATA_MAX_BYTES = 64 * 1024
private const val DOWNLOAD_MAX_BYTES = 512L * 1024L * 1024L
private const val MAX_LIST_ITEMS = 50
private const val MAX_LIST_ITEM_LENGTH = 500
private const val MAX_SHA256_LENGTH = 64
private const val MAX_REDIRECTS = 8
private const val CONNECT_TIMEOUT_MILLIS = 15_000L
private const val SOCKET_TIMEOUT_MILLIS = 60_000L

private fun releaseObject(text: String): JsonObject {
    require(text.encodeToByteArray().size <= METADATA_MAX_BYTES) { "Release metadata exceeds limit" }
    val root = try {
        Json.parseToJsonElement(text)
    } catch (_: Exception) {
        throw IllegalArgumentException("Release metadata is not valid JSON")
    }
    return root as? JsonObject ?: throw IllegalArgumentException("Release metadata must be a JSON object")
}

// Flat metadata is packaged locally. Online checks only accept the unified release manifest.
internal fun parseRelease(text: String, embedded: Boolean = false): AppRelease {
    val obj = releaseObject(text)
    return readRelease(obj, obj, embedded) { obj.requireStringList(it) }
}

private fun readRelease(
    obj: JsonObject, asset: JsonObject, embedded: Boolean, notes: (String) -> List<String>
): AppRelease {
    val version = obj.requireString("version")
    require(isReleaseVersion(version))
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

    val size = strictLong(asset.require("size"), "size")
    require(size in 0..DOWNLOAD_MAX_BYTES) { "Release size out of range" }
    val sha256 = asset.requireString("sha256")
    val shaValid = sha256.length == MAX_SHA256_LENGTH && sha256.all { it in "0123456789abcdef" }
    if (embedded) {
        require((shaValid && size > 0L) || (size == 0L && sha256.isEmpty())) { "Release sha256 is invalid" }
    } else {
        require(size > 0L) { "Release size must be positive" }
        require(shaValid) { "Release sha256 is invalid" }
    }

    return AppRelease(
        version = version,
        build = build,
        date = date,
        size = size,
        sha256 = sha256,
        features = notes("features"),
        changes = notes("changes"),
        fixes = notes("fixes"),
        summary = (obj["summary"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?.trim()?.takeIf { it.length in 1..160 && '\n' !in it && '\r' !in it },
    )
}

private val platforms = mapOf("windows" to "Windows", "macos" to "macOS", "linux" to "Linux",
    "android" to "Android", "ios" to "iOS", "web" to "Web")

private fun JsonObject.platforms(key: String) = requireStringList(key).also {
    require(it.isNotEmpty() && it.distinct().size == it.size && platforms.keys.containsAll(it))
}

internal fun parseManifest(text: String, channel: String, origin: String, target: UpdateTarget = updateTarget): AppRelease {
    val root = releaseObject(text)
    require(strictLong(root.require("schema"), "schema") == 1L && root.requireString("channel") == channel)
    val last = strictLong(root.obj("lastAffectedBuild").require(target.platform), target.platform)
    val asset = root.obj("assets").obj(target.asset)
    val notes = root.obj("changelog")
    val affected = mutableSetOf<String>()
    val release = readRelease(root, asset, false) { key ->
        val entries = notes.require(key)
        require(entries is JsonArray && entries.size <= MAX_LIST_ITEMS)
        entries.map { entry ->
            require(entry is JsonObject)
            val targets = entry.platforms("platforms")
            affected.addAll(targets)
            val note = entry.requireString("text")
            require(note.isNotBlank() && note.length <= MAX_LIST_ITEM_LENGTH)
            if (targets == listOf(target.platform)) note
            else targets.joinToString("、", "【", "】") { platforms.getValue(it) } + note
        }
    }
    require(channel == if ("-beta." in release.version) "beta" else "stable")
    require(affected == root.platforms("affectedPlatforms").toSet())
    require(last in 0L..release.build.toLong() && (last == release.build.toLong()) == (target.platform in affected))
    val name = target.archiveName(release.version)
    require(asset.requireString("name") == name && asset.requireString("github") == githubArchive(release.version, target))
    // An older client may know a different CDN. It may still use the pinned GitHub repository.
    val cdn = asset.requireString("cloudflare").takeIf {
        origin.isNotEmpty() && it == "$origin/releases/${release.version}/$name"
    }
    return release.copy(lastAffectedBuild = last.toInt(), cloudflare = cdn)
}

private fun JsonObject.obj(key: String) = require(key) as? JsonObject
    ?: throw IllegalArgumentException("Missing object: $key")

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

internal suspend fun latestRelease(client: HttpClient, origin: String, beta: Boolean): AppRelease {
    suspend fun read(url: String, channel: String): AppRelease? = try {
        val buffer = Buffer()
        fetchAsset(client, url, null, origin) { data, n -> buffer.write(data, 0, n) }
        parseManifest(buffer.readByteArray().decodeToString(throwOnInvalidSequence = true), channel, origin)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        currentCoroutineContext().ensureActive()
        null
    }
    val stable = (if (origin.isNotEmpty()) read("$origin/stable/latest.json", "stable") else null)
        ?: read(GITHUB_LATEST, "stable")
    val preview = if (beta && origin.isNotEmpty()) read("$origin/beta/latest.json", "beta") else null
    return checkNotNull(listOfNotNull(stable, preview).maxByOrNull { it.build })
}

internal fun updateClient() = HttpClient(updateEngine) {
    followRedirects = false
    install(HttpTimeout) {
        connectTimeoutMillis = CONNECT_TIMEOUT_MILLIS
        requestTimeoutMillis = 900_000L
        socketTimeoutMillis = SOCKET_TIMEOUT_MILLIS
    }
}

internal suspend fun fetchAsset(client: HttpClient, start: String, size: Long?, origin: String = "",
                                write: (ByteArray, Int) -> Unit) {
    val limit = size ?: METADATA_MAX_BYTES.toLong()
    require(limit in 1..DOWNLOAD_MAX_BYTES)
    var url = Url(start)
    repeat(MAX_REDIRECTS + 1) {
        require(url.protocol == URLProtocol.HTTPS && url.port == 443 && url.user == null && url.password == null)
        require(url.host == RELEASE_ASSET_HOST || url.toString().startsWith("$REPOSITORY/releases/") ||
            (origin.isNotEmpty() && url.toString().startsWith("$origin/") && url.toString() == start))
        val next = client.prepareGet(url) {
            if (size == null) timeout { requestTimeoutMillis = 10_000L }
        }.execute { response ->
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
