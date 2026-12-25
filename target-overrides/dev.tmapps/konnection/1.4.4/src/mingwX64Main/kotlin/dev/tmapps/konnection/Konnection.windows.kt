@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package dev.tmapps.konnection

import dev.tmapps.konnection.win32.*
import kotlinx.cinterop.*

internal fun snapshot(includeAddresses: Boolean): ConnectionInfo? = memScoped {
    val network = alloc<KonnectionNetwork>()
    konnection_read_network(network.ptr, if (includeAddresses) 1 else 0)
    val type = when (network.kind) {
        KON_DISCONNECTED -> return@memScoped null
        KON_WIFI -> NetworkConnection.WIFI
        KON_MOBILE -> NetworkConnection.MOBILE
        KON_ETHERNET -> NetworkConnection.ETHERNET
        KON_BLUETOOTH -> NetworkConnection.BLUETOOTH_TETHERING
        else -> NetworkConnection.UNKNOWN_CONNECTION_TYPE
    }
    ConnectionInfo(type, network.ipv4.toKString().ifEmpty { null }, network.ipv6.toKString().ifEmpty { null })
}
