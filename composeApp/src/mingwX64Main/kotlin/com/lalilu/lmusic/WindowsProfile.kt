@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic

import kotlinx.cinterop.*
import okio.Path
import okio.Path.Companion.toPath
import platform.windows.*

// A low-labelled executable starts with a low token even when opened from Explorer.
internal val lowIntegrityProcess: Boolean by lazy {
    memScoped {
        val token = alloc<HANDLEVar>()
        check(OpenProcessToken(GetCurrentProcess(), TOKEN_QUERY.toUInt(), token.ptr) != 0) {
            "Cannot open process token (${GetLastError()})"
        }
        try {
            val size = alloc<DWORDVar>()
            GetTokenInformation(token.value, TokenIntegrityLevel, null, 0u, size.ptr)
            check(GetLastError() == ERROR_INSUFFICIENT_BUFFER.toUInt() && size.value > 0u) {
                "Cannot query integrity label size (${GetLastError()})"
            }
            val label = alloc(size.value.toLong(), alignOf<TOKEN_MANDATORY_LABEL>()).reinterpret<TOKEN_MANDATORY_LABEL>()
            check(GetTokenInformation(token.value, TokenIntegrityLevel, label.ptr, size.value, size.ptr) != 0) {
                "Cannot read process integrity (${GetLastError()})"
            }
            val sid = label.Label.Sid
            val last = GetSidSubAuthorityCount(sid)!!.pointed.value.toUInt() - 1u
            GetSidSubAuthority(sid, last)!!.pointed.value < SECURITY_MANDATORY_MEDIUM_RID.toUInt()
        } finally {
            CloseHandle(token.value)
        }
    }
}

internal fun windowsAppData(local: Boolean = false): String = memScoped {
    val folder = when {
        lowIntegrityProcess -> FOLDERID_LocalAppDataLow
        local -> FOLDERID_LocalAppData
        else -> FOLDERID_RoamingAppData
    }
    val path = alloc<PWSTRVar>()
    val result = SHGetKnownFolderPath(folder.ptr, 0u, null, path.ptr)
    try {
        check(result == S_OK) { "Cannot resolve Windows app data (HRESULT $result)" }
        path.value!!.toKString()
    } finally {
        CoTaskMemFree(path.value)
    }
}

internal fun windowsCacheDirectory(): Path = windowsAppData(local = true).toPath() / "LMusic" / "desktop-cache"
