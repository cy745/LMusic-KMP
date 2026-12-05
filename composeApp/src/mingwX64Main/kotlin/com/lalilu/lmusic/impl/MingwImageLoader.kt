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

/**
 * mingwX64 上 Coil 的兜底包装。
 *
 * 背景：Windows 原生端的 coil 来自 `com.bitsycore.coil3:*` 的 KMP 移植版。
 * 上游 `ImageLoader.execute` 的约定是「失败也返回 [ErrorResult]，不抛异常」，
 * 而移植版在请求数据为 null 时会直接抛 `NullRequestDataException`。
 *
 * `AsyncImagePainter` 用 `CoroutineStart.UNDISPATCHED` 启动加载协程：异常在挂起前抛出时
 * 会同步冒到组合阶段，Kotlin/Native 的未捕获异常处理会直接结束进程。而"没有当前歌曲"时
 * 播放页本来就会用 `AsyncImage(model = null)` 画占位，于是空曲库一启动就崩。
 *
 * 这里把 `execute` 的异常按上游契约翻译成 [ErrorResult]：UI 拿到失败结果后走 fallback，
 * 不会再让进程挂掉。只影响 mingwX64。
 */
class MingwImageLoader(
    private val delegate: ImageLoader,
) : ImageLoader by delegate {
    override suspend fun execute(request: ImageRequest): ImageResult {
        // 数据为 null 的请求（例如没有当前歌曲时播放页的封面槽位）根本不交给移植版实现：
        // 它在 UNDISPATCHED 的加载协程里同步失败，异常会冒到组合阶段，直接把进程带走。
        // 这里按上游契约先给出 ErrorResult，UI 走 fallback。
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

/**
 * 用防空包装替换 Coil 单例。
 *
 * 必须在 [com.lalilu.lmusic.platformSetupCoil] 之后调用：先让它把带自定义 fetcher
 * （LAudio / 封面 / Artist / Album）的工厂装上，`get` 触发真正创建，再替换成包装后的实例。
 * 非 Android 端的 `LocalPlatformContext` 默认就是 `PlatformContext.INSTANCE`，
 * 这里提前取出来的 loader 和组合里 `AsyncImage` 拿到的是同一个。
 */
@OptIn(DelicateCoilApi::class)
fun installMingwImageLoader() {
    val base = SingletonImageLoader.get(PlatformContext.INSTANCE)
    SingletonImageLoader.setUnsafe(MingwImageLoader(base))
}
