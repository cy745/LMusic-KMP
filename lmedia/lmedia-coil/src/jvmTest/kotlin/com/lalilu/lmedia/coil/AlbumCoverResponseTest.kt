package com.lalilu.lmedia.coil

import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.network.HttpException
import coil3.network.NetworkResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okio.Buffer
import okio.FileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

class AlbumCoverResponseTest {
    @Test
    fun missingTrackCoversAllowFallbackWhileServerErrorsAndCancellationPropagate() = runBlocking {
        fun failing(error: Throwable) = Fetcher { throw error }
        for (code in listOf(404, 410)) {
            assertNull(failing(HttpException(NetworkResponse(code = code))).fetchTrackCoverOrNull())
        }
        val serverError = HttpException(NetworkResponse(code = 503))
        assertSame(serverError, assertFailsWith<HttpException> { failing(serverError).fetchTrackCoverOrNull() })
        val cancellation = CancellationException("cover left viewport")
        assertSame(cancellation, assertFailsWith<CancellationException> { failing(cancellation).fetchTrackCoverOrNull() })
    }

    @Test
    fun emptyTrackIsClosedAndTheNextTrackKeepsAllItsBytes() {
        fun response(payload: String) = SourceFetchResult(
            source = ImageSource(Buffer().writeUtf8(payload), FileSystem.SYSTEM),
            mimeType = null,
            dataSource = DataSource.NETWORK,
        )
        val empty = response("")
        val next = response("cover bytes")
        val cover = listOf(empty, next).firstNotNullOf { it.nonEmptyCoverOrNull() }
        assertSame(next, cover)
        assertFailsWith<IllegalStateException> { empty.source.source() }
        next.source.use { assertEquals("cover bytes", it.source().readUtf8()) }
    }
}
