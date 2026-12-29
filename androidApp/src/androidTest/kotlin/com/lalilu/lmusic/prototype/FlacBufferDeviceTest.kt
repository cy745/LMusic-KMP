package com.lalilu.lmusic.prototype

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.test.platform.app.InstrumentationRegistry
import com.lalilu.lplayer.core.CachedBufferTimeline
import com.lalilu.lplayer.core.Media3CoreRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File

class FlacBufferDeviceTest {
    @Test fun pausedPlayerDoesNotBufferTheWholeHighlyCompressedTrack() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("silent", ".flac", context.cacheDir)
        try {
            writeSilentFlac(file)
            withContext(Dispatchers.Main) {
                val runtime = Media3CoreRuntime(context, DefaultDataSource.Factory(context),
                    gain = 0f, cachedBufferTimeline = CachedBufferTimeline { null })
                try {
                    val player = runtime.player
                    player.setMediaItem(MediaItem.fromUri(file.toURI().toString()))
                    player.prepare()
                    withTimeout(10_000) {
                        while (player.playbackState != Player.STATE_READY || player.isLoading) {
                            player.playerError?.let { throw it }
                            delay(50)
                        }
                    }
                    delay(1_000) // Let Media3 publish the final buffered position while paused.
                    android.util.Log.i("FLACBufferTest", "buffered=${player.bufferedPosition}, duration=${player.duration}")
                    assertTrue("duration=${player.duration}", player.duration > 180_000)
                    assertTrue("buffered=${player.bufferedPosition}", player.bufferedPosition in 1L..150_000L)
                } finally {
                    runtime.release()
                }
            }
        } finally {
            file.delete()
        }
    }

    // 190 s of 44.1 kHz stereo silence. 32 MiB PCM in < 32 KiB of FLAC, small enough that
    // the old loader fails the assertion rather than exhausting the instrumentation process.
    private fun writeSilentFlac(file: File) = DataOutputStream(file.outputStream().buffered()).use { out ->
        out.writeBytes("fLaC")
        out.writeInt(0x80000022.toInt()) // final metadata block, STREAMINFO
        out.writeShort(4096)
        out.writeShort(4096)
        out.write(ByteArray(6))
        out.writeLong((44100L shl 44) or (1L shl 41) or (15L shl 36) or (2048L * 4096))
        out.write(ByteArray(16))
        repeat(2048) { number ->
            val frame = ByteArrayOutputStream()
            frame.write(byteArrayOf(0xff.toByte(), 0xf8.toByte(), 0xc9.toByte(), 0x18))
            frame.write(number.toChar().toString().toByteArray(Charsets.UTF_8))
            frame.write(crc(frame.toByteArray(), 8, 0x07))
            frame.write(ByteArray(6)) // two constant zero subframes
            frame.writeTo(out)
            out.writeShort(crc(frame.toByteArray(), 16, 0x8005))
        }
    }

    private fun crc(bytes: ByteArray, bits: Int, polynomial: Int): Int {
        var value = 0
        for (byte in bytes) {
            value = value xor ((byte.toInt() and 0xff) shl (bits - 8))
            repeat(8) {
                value = (value shl 1) xor if (value and (1 shl (bits - 1)) != 0) polynomial else 0
            }
        }
        return value
    }
}
