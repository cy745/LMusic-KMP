package com.lalilu.lmusic

import com.russhwolf.settings.Settings
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path

internal class DesktopFileSettings(private val file: Path) : Settings {
    private val fs = FileSystem.SYSTEM
    private val lock = SynchronizedObject()
    private val values = if (fs.exists(file)) {
        Json.decodeFromString<MutableMap<String, String>>(fs.read(file) { readUtf8() })
    } else mutableMapOf()

    private fun update(change: MutableMap<String, String>.() -> Unit) = synchronized(lock) {
        values.change()
        val directory = checkNotNull(file.parent)
        fs.createDirectories(directory)
        val temp = directory / (file.name + ".tmp")
        fs.write(temp) { writeUtf8(Json.encodeToString(values)) }
        fs.atomicMove(temp, file)
    }

    override val keys get() = synchronized(lock) { values.keys.toSet() }
    override val size get() = synchronized(lock) { values.size }
    override fun clear() = update { clear() }
    override fun remove(key: String) = update { remove(key) }
    override fun hasKey(key: String) = getStringOrNull(key) != null
    override fun putString(key: String, value: String) = update { this[key] = value }
    override fun getStringOrNull(key: String) = synchronized(lock) { values[key] }
    override fun getString(key: String, defaultValue: String) = getStringOrNull(key) ?: defaultValue

    override fun putInt(key: String, value: Int) = putString(key, value.toString())
    override fun getIntOrNull(key: String) = getStringOrNull(key)?.toIntOrNull()
    override fun getInt(key: String, defaultValue: Int) = getIntOrNull(key) ?: defaultValue

    override fun putLong(key: String, value: Long) = putString(key, value.toString())
    override fun getLongOrNull(key: String) = getStringOrNull(key)?.toLongOrNull()
    override fun getLong(key: String, defaultValue: Long) = getLongOrNull(key) ?: defaultValue

    override fun putFloat(key: String, value: Float) = putString(key, value.toString())
    override fun getFloatOrNull(key: String) = getStringOrNull(key)?.toFloatOrNull()
    override fun getFloat(key: String, defaultValue: Float) = getFloatOrNull(key) ?: defaultValue

    override fun putDouble(key: String, value: Double) = putString(key, value.toString())
    override fun getDoubleOrNull(key: String) = getStringOrNull(key)?.toDoubleOrNull()
    override fun getDouble(key: String, defaultValue: Double) = getDoubleOrNull(key) ?: defaultValue

    override fun putBoolean(key: String, value: Boolean) = putString(key, value.toString())
    override fun getBooleanOrNull(key: String) = getStringOrNull(key)?.toBooleanStrictOrNull()
    override fun getBoolean(key: String, defaultValue: Boolean) = getBooleanOrNull(key) ?: defaultValue
}
