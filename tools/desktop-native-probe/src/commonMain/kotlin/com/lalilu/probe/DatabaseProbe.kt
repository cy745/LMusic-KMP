package com.lalilu.probe

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import co.touchlab.sqliter.DatabaseConfiguration
import com.lalilu.probe.db.ProbeDatabase
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import platform.posix.getenv

/**
 * SQLDelight 在 mingwX64 上的冒烟测试：建表、插入、查询、关闭。
 *
 * 用来验证 `app.cash.sqldelight:native-driver` 的 mingwX64 制品真的能链接并运行，
 * 而不只是「Maven 目录里有个文件」。
 */
@OptIn(ExperimentalForeignApi::class)
fun runDatabaseSmokeTest(): String = runCatching {
        // 用绝对路径：相对路径在这个运行时下会 CANTOPEN
    // 内存库：避开 Windows 上的路径处理差异，验证引擎本身
    val temp = getenv("TEMP")?.toKString() ?: "."
    val driver = NativeSqliteDriver(
        ProbeDatabase.Schema,
        "probe-smoke.db",
        onConfiguration = { cfg: DatabaseConfiguration -> cfg.copy(basePath = temp) }
    )
    try {
        val db = ProbeDatabase(driver)
        db.playlistQueries.deleteAll()
        db.playlistQueries.insertOne(id = "id-1", title = "probe", mediaIds = "[]", createTime = 1L)
        db.playlistQueries.insertOne(id = "id-2", title = "probe2", mediaIds = "[]", createTime = 2L)
        val rows = db.playlistQueries.selectAll().executeAsList()
        "OK rows=${rows.size} titles=${rows.map { it.title }}"
    } finally {
        driver.close()
    }
}.getOrElse { "FAILED ${it::class.simpleName}: ${it.message}" }