package com.lalilu.lmedia.net

import dev.tmapps.konnection.Konnection
import dev.tmapps.konnection.NetworkConnection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** All non-Web platforms use the same Konnection-to-LMusic mapping. */
actual fun observePlatformNetworkType(): Flow<NetworkType> {
    val konnection = runCatching { Konnection.instance }.getOrNull()
        ?: return flowOf(NetworkType.UNKNOWN)
    return konnection.observeNetworkConnection()
        .map { it.toNetworkType() }
        .catch { emit(NetworkType.UNKNOWN) }
}

/** konnection 的连接类型 → 本项目只关心"能否后台传输"的类型。 */
internal fun NetworkConnection?.toNetworkType(): NetworkType = when (this) {
    NetworkConnection.WIFI -> NetworkType.WIFI
    NetworkConnection.ETHERNET -> NetworkType.ETHERNET
    NetworkConnection.MOBILE -> NetworkType.MOBILE
    NetworkConnection.BLUETOOTH_TETHERING -> NetworkType.OTHER
    NetworkConnection.UNKNOWN_CONNECTION_TYPE, null -> NetworkType.UNKNOWN
}
