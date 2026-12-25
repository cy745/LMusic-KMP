@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmedia

import com.lalilu.common.ext.io
import com.lalilu.lmedia.domain.model.Metadata
import com.lalilu.taglib.*
import io.ktor.http.decodeURLPart
import kotlinx.cinterop.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
actual object Taglib {
    private val runtimeVersion by lazy {
        taglib_runtime_version()?.toKString().orEmpty().also { taglib_tag_free_strings() }
    }

    actual fun version(): String = runtimeVersion

    actual suspend fun readMetadata(path: String) = read({ openPath(path) }, ::metadata)
    actual suspend fun readMetadata(fd: Int) = read({ lmusic_taglib_open_fd(fd) }, ::metadata)
    actual suspend fun getLyric(path: String) = read({ openPath(path) }, ::lyrics)
    actual suspend fun getLyric(fd: Int) = read({ lmusic_taglib_open_fd(fd) }, ::lyrics)
    actual suspend fun getPicture(path: String) = read({ openPath(path) }, ::picture)
    actual suspend fun getPicture(fd: Int) = read({ lmusic_taglib_open_fd(fd) }, ::picture)

    private fun openPath(path: String): CPointer<TagLib_File>? = memScoped {
        val localPath = when {
            path.startsWith("file:///", ignoreCase = true) -> path.substring(8).decodeURLPart()
            path.startsWith("file://", ignoreCase = true) -> "//" + path.substring(7).decodeURLPart()
            else -> path
        }
        taglib_file_new_wchar(localPath.wcstr.ptr)
    }

    private suspend fun <T> read(open: () -> CPointer<TagLib_File>?, extract: (CPointer<TagLib_File>) -> T?): T? =
        withContext(Dispatchers.io) {
            val file = open() ?: return@withContext null
            try {
                if (taglib_file_is_valid(file) != 0) extract(file) else null
            } finally {
                taglib_file_free(file)
            }
        }

    // Each property array belongs to this read, including when multiple files are scanned in parallel.
    private fun CPointer<TagLib_File>.property(key: String, separator: String? = null): String? {
        val values = taglib_property_get(this, key) ?: return null
        try {
            val parts = mutableListOf<String>()
            var index = 0
            while (true) {
                val value = values[index++]?.toKString() ?: break
                if (value.isBlank()) continue
                if (separator == null) return value
                parts.add(value)
            }
            return if (parts.isEmpty()) null else parts.joinToString(separator.orEmpty())
        } finally {
            taglib_property_free(values)
        }
    }

    private fun metadata(file: CPointer<TagLib_File>): Metadata = Metadata(
        title = file.property("TITLE"),
        artist = file.property("ARTIST", "/"),
        album = file.property("ALBUM"),
        albumArtist = file.property("ALBUMARTIST", "/").orEmpty(),
        composer = file.property("COMPOSER", "/").orEmpty(),
        lyricist = file.property("LYRICIST", "/").orEmpty(),
        comment = file.property("COMMENT").orEmpty(),
        genre = file.property("GENRE", "/").orEmpty(),
        track = file.property("TRACKNUMBER").orEmpty(),
        disc = file.property("DISCNUMBER").orEmpty(),
        date = file.property("DATE").orEmpty(),
        duration = taglib_file_audioproperties(file)?.let { taglib_audioproperties_length(it) * 1000L } ?: 0L,
    )

    private fun lyrics(file: CPointer<TagLib_File>) = file.property("LYRICS") ?: file.property("UNSYNCEDLYRICS")

    private fun picture(file: CPointer<TagLib_File>): ByteArray? = memScoped {
        val properties = taglib_complex_property_get(file, "PICTURE") ?: return@memScoped null
        try {
            if (properties[0] == null) return@memScoped null
            val data = alloc<TagLib_Complex_Property_Picture_Data>()
            taglib_picture_from_complex_property(properties, data.ptr)
            val size = data.size.toLong()
            if (size in 1L..Int.MAX_VALUE.toLong()) data.data?.readBytes(size.toInt()) else null
        } finally {
            taglib_complex_property_free(properties)
        }
    }
}
