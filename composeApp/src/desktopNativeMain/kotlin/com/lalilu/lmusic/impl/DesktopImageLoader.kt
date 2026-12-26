package com.lalilu.lmusic.impl

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.NullRequestData
import coil3.request.NullRequestDataException
import kotlinx.coroutines.CancellationException

// Native Coil can throw synchronously for an empty cover. Let the painter use its fallback.
internal class DesktopImageLoader(
    private val delegate: ImageLoader,
) : ImageLoader by delegate {
    override suspend fun execute(request: ImageRequest): ImageResult {
        if (request.data === NullRequestData) {
            return ErrorResult(
                image = null,
                request = request,
                throwable = NullRequestDataException(),
            )
        }

        return try {
            delegate.execute(request)
        } catch (cancelled: CancellationException) {
            // 取消语义必须原样往上抛，不能被当成加载失败
            throw cancelled
        } catch (failure: Throwable) {
            ErrorResult(image = null, request = request, throwable = failure)
        }
    }
}

// Install after platformSetupCoil so the delegate includes LMusic's cover fetchers.
@OptIn(DelicateCoilApi::class)
internal fun installDesktopImageLoader() {
    val base = SingletonImageLoader.get(PlatformContext.INSTANCE)
    SingletonImageLoader.setUnsafe(DesktopImageLoader(base))
}
