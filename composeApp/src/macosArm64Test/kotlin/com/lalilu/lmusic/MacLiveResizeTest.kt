@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class, androidx.compose.ui.InternalComposeUiApi::class)
@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.lalilu.lmusic

import androidx.compose.runtime.withFrameNanos
import com.compose.sdl.Sdl3MainDispatcher
import com.compose.sdl.ensureSkikoImplementation
import com.compose.sdl.node.ComposeRootHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MacLiveResizeTest {
    @Test
    fun failedResourceAcquisitionSkipsOneTickWithoutRetrying() {
        var attempts = 0
        fun nextFrame() = acquireResizeResource {
            when (++attempts) {
                1 -> error("Metal surface unavailable")
                2 -> null
                else -> "ready"
            }
        }
        assertNull(nextFrame())
        assertEquals(1, attempts)
        assertNull(nextFrame())
        assertEquals("ready", nextFrame())
        assertEquals(3, attempts)
    }

    @Test
    fun layoutAnimationResumesBeforeReturningToTheSdlLoop() {
        val dispatcher = Sdl3MainDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            ensureSkikoImplementation()
            val main = Dispatchers.Main
            assertFailsWith<IllegalStateException> {
                withWindowDispatcher { error("Window creation failed") }
            }
            assertTrue(Dispatchers.Main === main)
            val host = withWindowDispatcher { ComposeRootHost() }
            assertTrue(Dispatchers.Main === main)
            host.attach()
            val owner = checkNotNull(host.rootNode.owner)
            try {
                var frames = 0
                val animation = CoroutineScope(owner.coroutineContext).launch(start = CoroutineStart.UNDISPATCHED) {
                    repeat(2) {
                        withFrameNanos { it }
                        frames++
                    }
                }
                repeat(2) {
                    assertTrue(host.hasAnimationAwaiters())
                    host.sendAnimationFrame((it + 1L) * 16_000_000L)
                    assertEquals(it + 1, frames)
                }
                assertTrue(animation.isCompleted)
            } finally {
                owner.snapshotObserver.stopObserving()
                host.rootNode.detach()
            }
        } finally {
            Dispatchers.resetMain()
            dispatcher.close()
        }
    }
}
