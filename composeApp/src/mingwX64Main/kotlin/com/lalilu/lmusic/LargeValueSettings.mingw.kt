/*
 * Copyright (c) 2026 lalilu. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.lalilu.lmusic

import com.russhwolf.settings.Settings

/**
 * Kotlin/Native 桌面端（mingwX64）的设置存储。
 *
 * 两个坑都在这里绕过了：
 * 1. `Settings()` 在 Windows 上走注册表（`SOFTWARE\composeApp`），
 *    实测会抛 `IllegalStateException: Unable to close registry key`，所以不用它。
 * 2. `MapSettings` 在当前依赖组合下对 mingw 解析不到，所以自己写一份最简内存实现。
 *
 * 代价：**设置不持久化，进程退出即丢。** 正式版应接 FileKit 的文件 API 落盘。
 */
internal actual fun persistentAppSettings(): Settings = InMemorySettings()

/** 最简的内存 Settings：一个 HashMap 装所有键值。 */
internal class InMemorySettings : Settings {
    private val values = mutableMapOf<String, Any>()

    override val keys: Set<String> get() = values.keys.toSet()
    override val size: Int get() = values.size

    override fun clear() = values.clear()
    override fun remove(key: String) {
        values.remove(key)
    }

    override fun hasKey(key: String): Boolean = values.containsKey(key)

    override fun putInt(key: String, value: Int) { values[key] = value }
    override fun putLong(key: String, value: Long) { values[key] = value }
    override fun putString(key: String, value: String) { values[key] = value }
    override fun putFloat(key: String, value: Float) { values[key] = value }
    override fun putDouble(key: String, value: Double) { values[key] = value }
    override fun putBoolean(key: String, value: Boolean) { values[key] = value }

    override fun getInt(key: String, defaultValue: Int): Int = values[key] as? Int ?: defaultValue
    override fun getLong(key: String, defaultValue: Long): Long = values[key] as? Long ?: defaultValue
    override fun getString(key: String, defaultValue: String): String =
        values[key] as? String ?: defaultValue

    override fun getFloat(key: String, defaultValue: Float): Float =
        values[key] as? Float ?: defaultValue

    override fun getDouble(key: String, defaultValue: Double): Double =
        values[key] as? Double ?: defaultValue

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        values[key] as? Boolean ?: defaultValue

    override fun getIntOrNull(key: String): Int? = values[key] as? Int
    override fun getLongOrNull(key: String): Long? = values[key] as? Long
    override fun getStringOrNull(key: String): String? = values[key] as? String
    override fun getFloatOrNull(key: String): Float? = values[key] as? Float
    override fun getDoubleOrNull(key: String): Double? = values[key] as? Double
    override fun getBooleanOrNull(key: String): Boolean? = values[key] as? Boolean
}