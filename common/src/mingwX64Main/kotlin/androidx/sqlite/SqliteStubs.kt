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

@file:Suppress("unused", "UNUSED_PARAMETER")

package androidx.sqlite

/**
 * mingwX64 上 `androidx.sqlite` 的最小桩。
 *
 * 只提供类型与扩展函数签名，实际情况是：native 桌面端没有本地数据库驱动，
 * 数据层走纯内存实现（见 `composeApp` 的 `InMemoryLMusicDatabase`）。
 */
interface SQLiteConnection {
    fun close()
}

fun SQLiteConnection.executeSQL(sql: String) = Unit

fun SQLiteConnection.prepare(sql: String): SQLiteStatement = object : SQLiteStatement {
    override fun step(): Boolean = false
    override fun close() = Unit
    override fun getText(index: Int): String = ""
    override fun getLong(index: Int): Long = 0L
    override fun bindText(index: Int, value: String) = Unit
    override fun bindLong(index: Int, value: Long) = Unit
}

interface SQLiteStatement {
    fun step(): Boolean
    fun close()
    fun getText(index: Int): String
    fun getLong(index: Int): Long
    fun bindText(index: Int, value: String)
    fun bindLong(index: Int, value: Long)
}
