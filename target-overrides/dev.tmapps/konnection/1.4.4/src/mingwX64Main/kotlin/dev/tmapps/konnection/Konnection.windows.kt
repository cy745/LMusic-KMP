@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package dev.tmapps.konnection

import dev.tmapps.konnection.win32.*
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlin.concurrent.atomics.AtomicReference
import kotlinx.cinterop.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

actual class Konnection private constructor(private val ipResolvers: List<IpResolver>) {
    actual companion object {
        private val current = AtomicReference<Konnection?>(null)
        actual val instance: Konnection
            get() {
                current.load()?.let { return it }
                val default = Konnection(listOf(MyExternalIpResolver(false), IPv6TestIpResolver(false)))
                return current.compareAndExchange(null, default) ?: default
            }

        actual fun createInstance(enableDebugLog: Boolean, ipResolvers: List<IpResolver>): Konnection =
            Konnection(ipResolvers).also { current.store(it) }
    }

    // One poller per observed instance, stopped after the last collector leaves.
    private val changes = flow {
        while (true) {
            emit(getCurrentNetworkConnection())
            delay(2_000)
        }
    }.distinctUntilChanged().shareIn(
        CoroutineScope(Dispatchers.Default), SharingStarted.WhileSubscribed(replayExpirationMillis = 0), replay = 1
    )

    actual fun isConnected(): Boolean = getCurrentNetworkConnection() != null
    actual fun observeHasConnection(): Flow<Boolean> = changes.map { it != null }.distinctUntilChanged()
    actual fun getCurrentNetworkConnection(): NetworkConnection? = snapshot(includeAddresses = false)?.connection
    actual fun observeNetworkConnection(): Flow<NetworkConnection?> = changes

    actual suspend fun getInfo(): ConnectionInfo? {
        val local = snapshot(includeAddresses = true) ?: return null
        return local.copy(externalIp = ipResolvers.firstNotNullOfOrNull { it.get() })
    }
}

private fun snapshot(includeAddresses: Boolean): ConnectionInfo? = memScoped {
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

internal actual suspend fun getUrlContent(url: String): String? =
    HttpClient { install(HttpTimeout) { requestTimeoutMillis = 5_000 } }.use { client ->
        val response = client.get(url)
        if (response.status.isSuccess()) response.bodyAsText().trim().ifEmpty { null } else null
    }

internal actual fun logError(tag: String, message: String, error: Throwable) {
    println("[$tag] $message: $error")
}
