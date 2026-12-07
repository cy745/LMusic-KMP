package com.lalilu.lmedia.net

import dev.tmapps.konnection.Konnection
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals

class WindowsNetworkGateTest {
    @Test
    fun observesCurrentWindowsNetwork() = runBlocking {
        val network = Konnection.createInstance(ipResolvers = emptyList())
        val info = network.getInfo()
        val gate = withTimeout(10_000) { observePlatformNetworkType().first() }
        val connected = withTimeout(10_000) { network.observeHasConnection().first() }
        println("Windows network: interface=${info?.connection}, LMusic=$gate, connected=$connected, " +
                "hasIPv4=${info?.ipv4 != null}, hasIPv6=${info?.ipv6 != null}, allowBackground=${gate.allowsBackgroundTransfer}")
        assertEquals(info?.connection.toNetworkType(), gate)
        assertEquals(info != null, connected)
    }
}
