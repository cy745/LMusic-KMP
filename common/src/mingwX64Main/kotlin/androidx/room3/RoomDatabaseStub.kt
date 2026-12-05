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

package androidx.room3

import androidx.sqlite.SQLiteConnection

/**
 * mingwX64 上 `RoomDatabase` 的空基类。
 *
 * 真实的数据库实现在 `composeApp` 的 `InMemoryLMusicDatabase`（纯内存、不持久化）。
 * 这里只为让 `LMusicDatabase` 的声明能编过。
 */
abstract class RoomDatabase {
    open fun close() = Unit
    open fun clearAllTables() = Unit
    open fun openHelper() = Unit

    abstract class Callback {
        open suspend fun onOpen(connection: SQLiteConnection) = Unit
        open fun onCreate(connection: SQLiteConnection) = Unit
        open fun onDestructiveMigration(connection: SQLiteConnection) = Unit
    }

    class Builder<T : RoomDatabase> internal constructor(private val factory: () -> T) {
        fun addMigrations(vararg migrations: Any): Builder<T> = this
        fun addCallback(callback: Callback): Builder<T> = this
        fun setJournalMode(mode: Any): Builder<T> = this
        fun build(): T = factory()
    }
}

object Room {
    fun <T : RoomDatabase> databaseBuilder(
        klass: kotlin.reflect.KClass<T>,
        name: String,
        factory: () -> T,
    ): RoomDatabase.Builder<T> = RoomDatabase.Builder(factory)
}

interface RoomDatabaseConstructor<T : RoomDatabase> {
    fun initialize(): T
}
