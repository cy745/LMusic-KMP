package com.lalilu.lmusic

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.asImage
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import com.lalilu.lmedia.MediaCoverRequest
import com.lalilu.lmedia.domain.model.LAudio
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Color
import kotlin.test.*

class TrayArtworkTest {
    private val first = MediaCoverRequest(LAudio(id = "1", title = "First", subtitle = "", mediaSourceName = "a"), 0)
    private val tray = DesktopTray {}

    private class CoverLoader(private val failures: Int) : ImageLoader by ImageLoader.Builder(PlatformContext.INSTANCE).build() {
        val attempts = mutableListOf<MediaCoverRequest>()
        private val image = Bitmap().apply {
            allocN32Pixels(32, 32)
            erase(Color.BLUE)
        }.asImage()

        override suspend fun execute(request: ImageRequest): ImageResult {
            attempts.add(request.data as MediaCoverRequest)
            // An error placeholder must never become the track's actual cover.
            return if (attempts.size <= failures) ErrorResult(image, request, Exception("Not found picture"))
            else SuccessResult(image, request)
        }
    }

    @Test fun restoredTrackGetsCoverWithoutAnotherQueueEvent() = runTest {
        val loader = CoverLoader(failures = 2)
        try {
            tray.collectArtwork(flowOf(first), loader, encode = true)
            assertEquals(listOf(first, first, first), loader.attempts)
            assertEquals(first.audio.playbackId, tray.artwork?.id)
            assertTrue(assertNotNull(tray.artwork?.png).isNotEmpty())
        } finally {
            loader.shutdown()
        }
    }

    @Test fun switchingSourceCancelsPreviousBackoff() = runTest {
        val next = MediaCoverRequest(first.audio.copy(mediaSourceName = "b"), 0)
        val loader = CoverLoader(failures = 1)
        try {
            tray.collectArtwork(flow {
                emit(first)
                delay(100)
                emit(next)
            }, loader, encode = false)
            assertEquals(listOf(first, next), loader.attempts)
            assertEquals(next.audio.playbackId, tray.artwork?.id)
            assertNull(tray.artwork?.png)
        } finally {
            loader.shutdown()
        }
    }

    @Test fun missingCoverStopsRetryingAndKeepsFallback() = runTest {
        val loader = CoverLoader(failures = Int.MAX_VALUE)
        try {
            tray.collectArtwork(flowOf(first), loader, encode = false)
            assertTrue(loader.attempts.size in 2..12)
            assertNull(tray.artwork)
        } finally {
            loader.shutdown()
        }
    }
}
