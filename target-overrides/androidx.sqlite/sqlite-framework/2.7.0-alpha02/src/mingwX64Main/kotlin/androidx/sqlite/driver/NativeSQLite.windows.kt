@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package androidx.sqlite.driver

import cnames.structs.sqlite3
import kotlinx.cinterop.*
import sqlite3.sqlite3_errmsg16
import sqlite3.sqlite3_load_extension

@Retention(AnnotationRetention.SOURCE)
public annotation class OpenFlag

internal fun CPointer<sqlite3>.getErrorMsg(): String? =
    sqlite3_errmsg16(this)?.reinterpret<UShortVar>()?.toKStringFromUtf16()

internal fun tryLoadExtension(
    db: CPointer<sqlite3>,
    zFile: CPointer<ByteVar>,
    zProc: CPointer<ByteVar>?,
    pzErrMsg: CPointer<CPointerVar<ByteVar>>,
): Int = sqlite3_load_extension(db, zFile, zProc, pzErrMsg)
