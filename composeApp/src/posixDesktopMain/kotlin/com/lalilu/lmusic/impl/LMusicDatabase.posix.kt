package com.lalilu.lmusic.impl

import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.lalilu.lmusic.desktopDataDirectory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import okio.FileSystem

@PublishedApi
internal fun desktopDatabasePath(name: String): String {
    val directory = desktopDataDirectory() / "db"
    FileSystem.SYSTEM.createDirectories(directory)
    return (directory / "$name.db").toString()
}

actual inline fun <reified T : RoomDatabase> requireDatabase(
    name: String,
    forceMemory: Boolean,
    builder: RoomDatabase.Builder<T>.() -> RoomDatabase.Builder<T>,
): T {
    val database = if (forceMemory) {
        Room.inMemoryDatabaseBuilder<T>()
    } else {
        Room.databaseBuilder<T>(desktopDatabasePath(name))
    }
    return database.setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .builder()
        .build()
}
