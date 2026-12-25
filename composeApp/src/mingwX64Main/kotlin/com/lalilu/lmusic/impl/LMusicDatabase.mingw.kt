@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic.impl

import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.NativeSQLiteDriver
import com.lalilu.lmusic.windowsAppData
import com.lalilu.lmusic.WindowsSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import platform.windows.*

@PublishedApi
internal fun windowsDatabasePath(name: String): String {
    val directory = windowsAppData().trimEnd('\\', '/') + "\\LMusic\\db\\native"
    val result = SHCreateDirectoryExW(null, directory, null)
    check(result == ERROR_SUCCESS || result == ERROR_ALREADY_EXISTS) {
        "Cannot create Room database directory '$directory' ($result)"
    }
    val path = "$directory\\$name.db"
    return if (name == LMusicDatabase::class.qualifiedName) WindowsSession.databasePath(path) else path
}

actual inline fun <reified T : RoomDatabase> requireDatabase(
    name: String,
    forceMemory: Boolean,
    builder: RoomDatabase.Builder<T>.() -> RoomDatabase.Builder<T>,
): T {
    val database = if (forceMemory) {
        Room.inMemoryDatabaseBuilder<T>()
    } else {
        Room.databaseBuilder<T>(windowsDatabasePath(name))
    }
    return database.setDriver(NativeSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .builder()
        .build()
}
