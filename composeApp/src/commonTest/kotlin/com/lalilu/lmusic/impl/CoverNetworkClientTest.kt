package com.lalilu.lmusic.impl

import coil3.network.NetworkClient
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@OptIn(ExperimentalCoroutinesApi::class)
class CoverNetworkClientTest {
    private class Transport : NetworkClient {
        val started = mutableListOf<String>()
        var active = 0
        var peak = 0

        override suspend fun <T> executeRequest(request: NetworkRequest, block: suspend (NetworkResponse) -> T): T {
            started += request.url
            active++
            peak = maxOf(peak, active)
            try {
                return block(NetworkResponse())
            } finally {
                active--
            }
        }
    }

    @Test
    fun fastScrubSkipsPassedCoversAndStartsTheFinalPageOnRelease() = runTest {
        val transport = Transport()
        val dragging = MutableStateFlow(true)
        val client = CoverNetworkClient(transport, dragging)
        repeat(40) { page ->
            val jobs = List(12) { launch { client.executeRequest(NetworkRequest("passed/$page/$it")) {} } }
            advanceTimeBy(16)
            jobs.forEach { it.cancelAndJoin() }
        }
        assertEquals(emptyList(), transport.started)
        launch { client.executeRequest(NetworkRequest("final")) {} }
        runCurrent()
        dragging.value = false
        runCurrent()
        assertEquals(listOf("final"), transport.started)
    }

    @Test
    fun stationaryThumbLoadsAndAnUndraggedRequestStartsImmediately() = runTest {
        val transport = Transport()
        val dragging = MutableStateFlow(false)
        val client = CoverNetworkClient(transport, dragging)
        client.executeRequest(NetworkRequest("normal")) {}
        dragging.value = true
        launch { client.executeRequest(NetworkRequest("held")) {} }
        advanceTimeBy(119)
        assertEquals(listOf("normal"), transport.started)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf("normal", "held"), transport.started)
    }

    @Test
    fun fourDownloadsIncludeTheBodyReadAndCancelledWaitersNeverStart() = runTest {
        val transport = Transport()
        val client = CoverNetworkClient(transport, MutableStateFlow(false))
        val body = CompletableDeferred<Unit>()
        val jobs = List(12) { id -> launch { client.executeRequest(NetworkRequest("$id")) { body.await() } } }
        runCurrent()
        assertEquals(4, transport.active)
        jobs[4].cancelAndJoin() // Waiting for a permit.
        jobs[0].cancelAndJoin() // In the response body.
        runCurrent()
        assertEquals(listOf("0", "1", "2", "3", "5"), transport.started)
        body.complete(Unit)
        jobs.forEach { it.join() }
        assertFailsWith<IllegalStateException> {
            client.executeRequest(NetworkRequest("failed")) { error("read failed") }
        }
        assertEquals(42, client.executeRequest(NetworkRequest("next")) { 42 })
        assertEquals(4, transport.peak)
        assertEquals(0, transport.active)
    }
}
