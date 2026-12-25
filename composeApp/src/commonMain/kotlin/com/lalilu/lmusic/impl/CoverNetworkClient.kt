package com.lalilu.lmusic.impl

import coil3.network.NetworkClient
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/** Coil calls this only after a disk-cache miss or when a cached response needs revalidation. */
internal class CoverNetworkClient(
    private val delegate: NetworkClient,
    private val draggingScrollbar: StateFlow<Boolean>,
) : NetworkClient {
    private val downloads = Semaphore(4)

    override suspend fun <T> executeRequest(
        request: NetworkRequest,
        block: suspend (NetworkResponse) -> T,
    ): T {
        if (draggingScrollbar.value) {
            // Cards that leave composition cancel this wait. Pausing with the thumb held
            // still loads the current covers, and releasing it ends the wait immediately.
            withTimeoutOrNull(120L) { draggingScrollbar.first { !it } }
        }
        return downloads.withPermit { delegate.executeRequest(request, block) }
    }
}
