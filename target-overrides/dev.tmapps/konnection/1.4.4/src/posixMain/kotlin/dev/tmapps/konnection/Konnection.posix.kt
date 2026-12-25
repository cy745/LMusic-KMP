@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package dev.tmapps.konnection

import kotlinx.cinterop.*
import dev.tmapps.konnection.unix.active_network

internal fun snapshot(includeAddresses: Boolean): ConnectionInfo? = memScoped {
    val host = if (includeAddresses) allocArray<ByteVar>(1025) else null
    val version = active_network(host, 1025u)
    if (version == 0) return@memScoped null
    val ip = host?.toKString()
    ConnectionInfo(NetworkConnection.UNKNOWN_CONNECTION_TYPE, ip.takeIf { version == 4 }, ip.takeIf { version == 6 })
}
