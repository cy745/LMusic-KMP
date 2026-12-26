package com.lalilu.lmusic.impl

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.NullRequestDataException
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class DesktopImageLoaderTest {
    @Test fun emptyCoverUsesFallback() = runBlocking {
        val context = PlatformContext.INSTANCE
        val loader = DesktopImageLoader(ImageLoader.Builder(context).build())
        try {
            val result = loader.execute(ImageRequest.Builder(context).data(null).build())
            assertIs<NullRequestDataException>(assertIs<ErrorResult>(result).throwable)
        } finally {
            loader.shutdown()
        }
        Unit
    }
}
