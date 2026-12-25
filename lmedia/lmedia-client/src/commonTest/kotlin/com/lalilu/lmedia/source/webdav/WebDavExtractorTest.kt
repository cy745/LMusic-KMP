package com.lalilu.lmedia.source.webdav

import com.lalilu.lmedia.cache.MediaCacheStore
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmedia.domain.model.LAudioExtraKeys
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 提取编排的覆盖测试：阈值触发、只提取一次、按批合并、失败计数与重试空间。
 *
 * 标签读取被替换成确定性实现，因此这里验证的是编排语义；真实标签解析由
 * [WebDavLiveServerTest] 对着真实服务器与本机音乐文件验证。
 */
class WebDavExtractorTest {

    private val cacheRoot = "build/test-webdav-extractor"
    private val cache = MediaCacheStore(cacheRoot, Json { ignoreUnknownKeys = true }, namespace = "test")
    private val store = WebDavMetadataStore(cacheRoot, Json { ignoreUnknownKeys = true })

    private val records = mutableListOf<Pair<String, WebDavMetadataRecord>>()
    private val flushes = mutableListOf<Map<String, WebDavMetadataRecord>>()
    private val coverReads = mutableListOf<Boolean>()
    private val durationReads = mutableListOf<Boolean>()

    @Test
    fun `coalesces pending notifications but allows a later extraction`() = runTest {
        val extractor = buildExtractor { _, _, _ -> null }
        repeat(500) { extractor.request("first") }
        assertEquals(1, extractor.progress.value.pending)
        extractor.request("second")
        assertEquals(2, extractor.progress.value.pending)

        extractor.start(this)
        extractor.drain()
        assertEquals(0, extractor.progress.value.pending)
        extractor.request("first")
        assertEquals(1, extractor.progress.value.pending)
        extractor.stop()
        assertEquals(0, extractor.progress.value.pending)
    }

    @Test
    fun `extracts the embedded cover at thirty percent then upgrades to a full record`() = runTest {
        val key = "song-partial"
        store.delete(key)
        cache.delete(key)
        cache.appendBytes(key, ByteArray(300)) // 1000 字节的 30%

        val extractor = buildExtractor { _, includeCover, includeDuration ->
            coverReads += includeCover
            durationReads += includeDuration
            WebDavExtractedMetadata(
                title = "Friend",
                artist = "HoneyComeBear",
                duration = if (includeDuration) 245_000 else 0L,
                cover = if (includeCover) byteArrayOf(1, 2, 3) else null,
            )
        }
        extractor.start(this)

        extractor.request(key)
        extractor.drain()

        // 内嵌封面在文件头的元数据块里，30% 的前缀就够读出来——封面不用等整首下完
        assertEquals(listOf(true), coverReads, "30% 就应该读出内嵌封面")
        assertEquals(listOf(false), durationReads, "30% 的时长还不可信，不读")
        assertEquals(1, records.size)
        val partial = assertNotNull(store.read(key))
        assertFalse(partial.complete)
        assertNotNull(store.readCover(key), "部分提取也要把封面落盘")

        // 补满文件后再触发一次：必须升级为完整提取（时长只有完整文件才可靠）
        cache.appendBytes(key, ByteArray(700))
        assertEquals(1000L, cache.filledSize(key), "追加写入必须立刻反映到缓存长度")
        extractor.request(key)
        extractor.drain()

        assertEquals(listOf(true, true), coverReads)
        assertEquals(listOf(false, true), durationReads)
        val record = assertNotNull(store.read(key))
        assertTrue(record.complete)
        assertEquals(245_000L, record.duration)
        assertNotNull(store.readCover(key))
        assertEquals(2, records.size)
        extractor.stop()
    }

    @Test
    fun `republishes an existing record when the library row is missing its fields`() = runTest {
        val key = "song-republish"
        store.delete(key)
        cache.delete(key)
        cache.appendBytes(key, ByteArray(1000))
        // 记录早就有（上一次提取写的），但库里那一首没有时长/专辑——重新扫描后很常见
        store.write(
            key,
            WebDavMetadataRecord(
                fingerprint = fingerprintOf(key),
                complete = true,
                extractedAt = 1,
                title = "Friend",
                album = "ARO",
                duration = 245_000,
                hasCover = true,
            ),
            byteArrayOf(1, 2, 3),
        )

        val extractor = buildExtractor { _, _, _ -> error("不应重新读标签") }
        extractor.start(this)
        extractor.request(key)
        extractor.drain()

        assertEquals(1, records.size, "已有记录但库里缺字段时必须补发补丁")
        assertEquals(245_000L, records.single().second.duration)
        extractor.stop()
    }

    @Test
    fun `does not republish when the library row already matches the record`() = runTest {
        val key = "song-nopatch"
        store.delete(key)
        cache.delete(key)
        cache.appendBytes(key, ByteArray(1000))
        store.write(
            key,
            WebDavMetadataRecord(
                fingerprint = fingerprintOf(key),
                complete = true,
                extractedAt = 1,
                title = "Friend",
                album = "ARO",
                duration = 245_000,
            ),
            null,
        )

        // 目标歌曲已经带着同样的字段
        val extractor = buildExtractor(
            audioOf = { id ->
                LAudio(
                    id = id,
                    title = "Friend",
                    subtitle = "artist",
                    mediaSourceName = "test",
                    extra = mapOf(
                        LAudioExtraKeys.Duration to "245000",
                        LAudioExtraKeys.AlbumName to "ARO",
                    ),
                )
            },
            tagAnswer = { _, _, _ -> error("不应重新读标签") },
        )
        extractor.start(this)
        extractor.request(key)
        extractor.drain()

        assertTrue(records.isEmpty(), "库里已经一致时不应反复补发")
        extractor.stop()
    }

    @Test
    fun `drain waits for a just enqueued key instead of returning immediately`() = runTest {
        val key = "song-drain"
        store.delete(key)
        cache.delete(key)
        cache.appendBytes(key, ByteArray(1000))

        val extractor = buildExtractor { _, _, _ -> WebDavExtractedMetadata(title = "drained") }
        extractor.start(this)

        // 入队后立刻 drain：中间不允许任何挂起点，否则 worker 会"恰好"先跑完，
        // 掩盖 drain 提前返回的问题（曾用 Channel.isEmpty 判断，会整批漏掉收尾合并）
        extractor.request(key)
        extractor.drain()

        assertEquals(1, records.size, "drain 返回时任务必须已经处理完")
        assertEquals(1, flushes.size, "drain 必须完成收尾合并")
        assertEquals("drained", assertNotNull(store.read(key)).title)
        extractor.stop()
    }

    @Test
    fun `flushes a merge batch then flushes the remainder on drain`() = runTest {
        val keys = (1..4).map { "song-batch-$it" }
        keys.forEach { key ->
            store.delete(key)
            cache.delete(key)
            cache.appendBytes(key, ByteArray(1000))
        }

        val extractor = buildExtractor { _, _, _ ->
            WebDavExtractedMetadata(title = "title")
        }
        extractor.start(this)
        keys.forEach { extractor.request(it) }
        extractor.drain()

        assertEquals(2, flushes.size, "3 条成批 + 结束时收尾")
        assertEquals(3, flushes[0].size)
        assertEquals(1, flushes[1].size)
        assertEquals(4, records.size)
        extractor.stop()
    }

    @Test
    fun `records an empty result for files without tags and never retries them`() = runTest {
        val key = "song-no-tags"
        store.delete(key)
        cache.delete(key)
        cache.appendBytes(key, ByteArray(1000))

        val extractor = buildExtractor { _, includeCover, _ ->
            coverReads += includeCover
            null
        }
        extractor.start(this)
        extractor.request(key)
        extractor.drain()

        assertTrue(records.isEmpty(), "没有标签不应产生补丁")
        assertTrue(flushes.isEmpty())
        val record = assertNotNull(store.read(key), "仍要落一条记录，避免每次都重试")
        assertTrue(record.complete)
        assertEquals(0, extractor.progress.value.failed, "没有标签是合法状态，不算失败")

        // 再请求一次：指纹与 complete 都匹配 → 不应再读一次标签
        coverReads.clear()
        extractor.request(key)
        extractor.drain()
        assertTrue(coverReads.isEmpty(), "已完整提取且指纹未变的歌曲不应重复提取")
        extractor.stop()
    }

    @Test
    fun `counts a failure on a complete file and leaves room for a retry`() = runTest {
        val key = "song-failing"
        store.delete(key)
        cache.delete(key)
        cache.appendBytes(key, ByteArray(1000))

        var attempts = 0
        val extractor = buildExtractor { _, _, _ ->
            attempts += 1
            if (attempts == 1) error("taglib exploded")
            WebDavExtractedMetadata(title = "Friend", duration = 245_000)
        }
        extractor.start(this)
        extractor.request(key)
        extractor.drain()

        assertEquals(1, extractor.progress.value.failed)
        assertNull(store.read(key), "失败的完整提取不应写入记录，否则再也没有重试机会")

        // 同一个节点上再请求一次必须真的重试：失败不该被记成"这个节点已经试过了"，
        // 否则偶发失败会让这首歌在本实例里永远没有元数据。
        extractor.request(key)
        extractor.drain()

        assertEquals("Friend", assertNotNull(store.read(key)).title)
        assertEquals(1, records.size)
        extractor.stop()
    }

    @Test
    fun `does not treat a partial read failure as an error`() = runTest {
        val key = "song-partial-failing"
        store.delete(key)
        cache.delete(key)
        cache.appendBytes(key, ByteArray(400))

        val extractor = buildExtractor { _, _, _ -> error("incomplete file") }
        extractor.start(this)
        extractor.request(key)
        extractor.drain()

        assertEquals(0, extractor.progress.value.failed, "半截文件读不出标签是常态")
        assertNull(store.read(key))
        extractor.stop()
    }

    @Test
    fun `skips a track whose complete record already matches`() = runTest {
        val key = "song-ready"
        cache.delete(key)
        cache.appendBytes(key, ByteArray(1000))
        store.write(
            key,
            WebDavMetadataRecord(
                fingerprint = fingerprintOf(key),
                complete = true,
                extractedAt = 1,
                title = "already",
            ),
            null,
        )

        val extractor = buildExtractor { _, _, _ ->
            coverReads += true
            WebDavExtractedMetadata(title = "should not happen")
        }
        extractor.start(this)
        extractor.request(key)
        extractor.drain()

        assertTrue(coverReads.isEmpty())
        assertEquals(1, extractor.progress.value.extracted, "已有记录的歌曲计入已提取")
        extractor.stop()
    }

    private fun fingerprintOf(key: String): String =
        WebDavMetadataRecord.fingerprintOf(1000L, "\"etag-$key\"", null)

    private fun buildExtractor(
        audioOf: (String) -> LAudio = { id -> LAudio(id = id, mediaSourceName = "test") },
        tagAnswer: suspend (String, Boolean, Boolean) -> WebDavExtractedMetadata?,
    ): WebDavExtractor = WebDavExtractor(
        cache = cache,
        store = store,
        targets = object : WebDavExtractionTargets {
            override suspend fun targetOf(key: String) = WebDavExtractionTarget(
                audio = audioOf(key),
                remotePath = "/music/$key.flac",
                totalSize = 1000L,
                fingerprint = fingerprintOf(key),
            )
        },
        progressState = MutableStateFlow(WebDavExtractionState()),
        onRecord = { target, record -> records += target.audio.id to record },
        onFlush = { batch -> flushes += batch },
        concurrency = 1,
        batchSize = 3,
        tagReaderOverride = tagAnswer,
    )
}
