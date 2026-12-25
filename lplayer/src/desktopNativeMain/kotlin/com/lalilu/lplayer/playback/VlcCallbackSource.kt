@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lplayer.playback

import com.lalilu.lmedia.content.ContentHandle
import com.lalilu.lplayer.core.NativeContentAccess
import kotlinx.cinterop.*
import kotlinx.coroutines.*
import platform.posix.memcpy

/** VLC can open a media more than once. Each open gets its own cursor and cache handle. */
internal class VlcCallbackSource private constructor(
    val size: Long,
    val bytes: ByteArray?,
    val openHandle: (suspend () -> ContentHandle)?,
) {
    constructor(bytes: ByteArray) : this(bytes.size.toLong(), bytes, null)
    constructor(access: NativeContentAccess, uri: String) :
        this(checkNotNull(access.descriptor(uri)).size, null, { access.open(uri) })

    val job = SupervisorJob()
    private val reference = StableRef.create(this)
    val opaque get() = reference.asCPointer()

    /** The engine joins the VLC input threads before dropping the media's opaque pointer. */
    fun dispose() = reference.dispose()

    private class Cursor(val source: VlcCallbackSource, val handle: ContentHandle?) {
        var position = 0L

        fun read(target: CPointer<UByteVar>, requested: ULong): Long {
            val count = minOf(requested, 65536uL, (source.size - position).toULong()).toInt()
            if (count == 0) return 0
            source.job.ensureActive()
            val bytes = source.bytes
            val actual = if (bytes != null) {
                bytes.usePinned { memcpy(target, it.addressOf(position.toInt()), count.toULong()) }
                count
            } else {
                val chunk = runBlocking(Dispatchers.IO + source.job) { checkNotNull(handle).read(position, count) }
                check(chunk.size in 1..count)
                chunk.usePinned { memcpy(target, it.addressOf(0), chunk.size.toULong()) }
                chunk.size
            }
            position += actual
            return actual.toLong()
        }
    }

    companion object {
        val open = staticCFunction { opaque: COpaquePointer?, stream: CPointer<COpaquePointerVar>?, size: CPointer<ULongVar>? ->
            try {
                val source = opaque!!.asStableRef<VlcCallbackSource>().get()
                source.job.ensureActive()
                val handle = source.openHandle?.let { runBlocking(Dispatchers.IO + source.job) { it() } }
                size!!.pointed.value = source.size.toULong()
                stream!!.pointed.value = StableRef.create(Cursor(source, handle)).asCPointer()
                0
            } catch (_: Throwable) { -1 }
        }
        val read = staticCFunction { stream: COpaquePointer?, target: CPointer<UByteVar>?, requested: ULong ->
            try { stream!!.asStableRef<Cursor>().get().read(target!!, requested) }
            catch (_: Throwable) { -1L }
        }
        val seek = staticCFunction { stream: COpaquePointer?, offset: ULong ->
            try {
                val cursor = stream!!.asStableRef<Cursor>().get()
                if (offset > cursor.source.size.toULong() || !cursor.source.job.isActive) -1
                else { cursor.position = offset.toLong(); 0 }
            } catch (_: Throwable) { -1 }
        }
        val close = staticCFunction { stream: COpaquePointer? ->
            val cursor = stream!!.asStableRef<Cursor>()
            try { cursor.get().handle?.let { runBlocking { it.close() } } }
            catch (_: Throwable) { /* VLC's close callback has no error channel. */ }
            finally { cursor.dispose() }
            Unit
        }
    }
}
