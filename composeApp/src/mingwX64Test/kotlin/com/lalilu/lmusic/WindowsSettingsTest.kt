package com.lalilu.lmusic

import com.lalilu.lmedia.source.FileSystemSourceConfig
import kotlinx.serialization.json.Json
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class WindowsSettingsTest {
    @Test
    fun reopensScanDirectoryAndLargeSettings() {
        val key = "test-folder-${Random.nextLong()}"
        val settings = persistentAppSettings()
        val folder = FileSystemSourceConfig(directoryBookmark = """C:\音乐\现场 🎵""")
        try {
            settings.putString(key, Json.encodeToString(folder))
            val reopened = persistentAppSettings()
            assertEquals(folder, Json.decodeFromString<FileSystemSourceConfig>(reopened.getString(key, "")))
            val large = "歌词🎵".repeat(10_000)
            reopened.putString(key, large)
            assertEquals(large, settings.getStringOrNull(key))
        } finally {
            settings.remove(key)
        }
        assertFalse(persistentAppSettings().hasKey(key))
    }
}
