package com.lalilu.lalbum.screen

import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.IntOffset
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import coil3.*
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import com.lalilu.WindowWrapper
import com.lalilu.extensions.SharedContext
import com.lalilu.extensions.SharedMap
import com.lalilu.lmedia.domain.model.LAlbum
import com.lalilu.lmedia.sortable.SortResult
import com.lalilu.navigation.LocalSharedTransitionScope
import com.lalilu.packed.CoverTitleHeader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalSharedTransitionApi::class, coil3.annotation.DelicateCoilApi::class)
class AlbumCoverTransitionTest {
    @Test
    fun returningToWaterfallKeepsCoverVisibleAcrossOverlayHandoff() =
        runDesktopComposeUiTest(width = 1024, height = 720) {
            val albums = SortResult.flat((1..14).map { LAlbum(id = "a$it", title = "Album $it", subtitle = "Artist $it") })
            // Second row, away from the detail page cover.
            val selected = albums.itemList[6]
            val context = PlatformContext.INSTANCE
            val previous = SingletonImageLoader.get(context)
            val loader = ImageLoader.Builder(context).components {
                add(Fetcher.Factory<LAlbum> { album, _, _ ->
                    Fetcher {
                        val bitmap = org.jetbrains.skia.Bitmap().apply {
                            allocN32Pixels(32, 32)
                            erase(if (album == selected) org.jetbrains.skia.Color.YELLOW else org.jetbrains.skia.Color.BLUE)
                        }
                        ImageFetchResult(bitmap.asImage(), false, DataSource.MEMORY)
                    }
                })
            }.build()
            SingletonImageLoader.setUnsafe(loader)
            var detail: SharedMap? = null
            val stack = mutableStateListOf("list")
            lateinit var shared: SharedTransitionScope
            try {
                setContent {
                    MaterialTheme {
                        SharedTransitionLayout {
                            shared = this
                            CompositionLocalProvider(
                                LocalSharedTransitionScope provides shared,
                                LocalResizableAlbumWaterfall provides true,
                            ) {
                                WindowWrapper(Modifier.background(Color.Black)) {
                                    NavDisplay(
                                        backStack = stack,
                                        sharedTransitionScope = shared,
                                        popTransitionSpec = {
                                            val slide = spring(
                                                stiffness = Spring.StiffnessMediumLow,
                                                visibilityThreshold = IntOffset.VisibilityThreshold,
                                            )
                                            val fade = spring<Float>(stiffness = Spring.StiffnessMedium)
                                            slideInVertically(slide) { -100 } + fadeIn(fade) togetherWith
                                                slideOutVertically(slide) { -100 } + fadeOut(fade)
                                        },
                                    ) { page ->
                                        NavEntry(page) {
                                            if (page == "list") {
                                                AlbumsScreenContent(
                                                    albums = albums,
                                                    // Only the list is tinted. The overlay stays yellow.
                                                    modifier = Modifier.drawWithContent {
                                                        drawContent()
                                                        drawRect(Color.Red.copy(alpha = 0.5f))
                                                    },
                                                ) { album, keys ->
                                                    assertEquals(selected, album)
                                                    detail = keys
                                                    stack.add("detail")
                                                }
                                            } else {
                                                SharedContext(checkNotNull(detail)) {
                                                    Box(Modifier.fillMaxSize()) {
                                                        CoverTitleHeader(
                                                            coverData = selected,
                                                            title = selected.title,
                                                            subtitle = selected.subtitle,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                val card = onNodeWithText(selected.title)
                val target = card.fetchSemanticsNode().boundsInRoot
                val x = target.center.x.toInt()
                val y = (target.top + target.width / 2).toInt()
                fun color() = captureToImage().toPixelMap()[x, y]
                waitUntil(timeoutMillis = 5_000) {
                    val pixel = color()
                    pixel.red == 1f && pixel.green in 0.48f..0.52f && pixel.blue == 0f
                }
                val inList = color()
                card.performClick()
                waitForIdle()
                assertTrue(detail != null)
                mainClock.autoAdvance = false
                runOnIdle { stack.removeLast() }

                var overlaySeen = false
                var handedOff = false
                repeat(48) { frame ->
                    mainClock.advanceTimeByFrame()
                    val pixel = color()
                    if (pixel == Color.Yellow && shared.isTransitionActive) overlaySeen = true
                    if (overlaySeen) {
                        if (pixel == inList && shared.isTransitionActive) handedOff = true
                        val expected = if (handedOff) inList else Color.Yellow
                        assertEquals(expected, pixel, "Cover disappeared or switched layers late at frame $frame")
                    }
                }
                assertTrue(overlaySeen, "Cover should travel above the waterfall")
                assertTrue(handedOff, "Card should resume drawing before the shared overlay is removed")
                assertFalse(shared.isTransitionActive)
                assertEquals(inList, color())
            } finally {
                SingletonImageLoader.setUnsafe(previous)
                loader.shutdown()
            }
        }
}
