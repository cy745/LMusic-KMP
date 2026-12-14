package com.lalilu.lmedia.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class SongColumnMotionTest {
    @Test
    fun inlineArtistFadesAndSlidesAsTitleRecentersInBothDirections() =
        runDesktopComposeUiTest(width = 1050, height = 100) {
            var settings by mutableStateOf(SongColumnSettings())
            setContent {
                CompositionLocalProvider(LocalInspectionMode provides true, LocalDensity provides Density(1f)) {
                    MaterialTheme(colorScheme = darkColorScheme(onBackground = Color.White)) {
                        AudioItemCard(
                            modifier = Modifier.fillMaxWidth().background(Color.Black),
                            id = "song", title = "Title", subtitle = "Artist",
                            table = rememberSongRowLayout(settings.resolve(SongListPage.Songs, 1050.dp, 16.dp)),
                        )
                    }
                }
            }
            mainClock.autoAdvance = false
            val artist = onNodeWithText("Artist", useUnmergedTree = true)
            fun titleY() = onNodeWithText("Title", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center.y
            fun artistY() = artist.fetchSemanticsNode().boundsInRoot.center.y
            fun brightness(): Int {
                val bounds = artist.fetchSemanticsNode().boundsInRoot
                val pixels = IntArray(bounds.width.toInt() * bounds.height.toInt())
                onRoot().captureToImage().readPixels(
                    pixels, startX = bounds.left.toInt(), startY = bounds.top.toInt(),
                    width = bounds.width.toInt(), height = bounds.height.toInt(),
                )
                return pixels.maxOf { it and 0xff }
            }
            val initialTitle = titleY()
            val initialArtist = artistY()
            val full = brightness()
            val center = onNodeWithContentDescription("Cover for Title", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot.center.y
            for (separate in listOf(true, false)) {
                runOnIdle { settings = settings.toggle(SongField.Artist, separate) }
                mainClock.advanceTimeBy(64)
                assertTrue(titleY() > initialTitle && titleY() < center)
                assertTrue(artistY() > initialArtist && artistY() <= initialArtist + 4f)
                assertTrue(brightness() in 1 until full)
                mainClock.advanceTimeBy(240)
                if (separate) {
                    artist.assertDoesNotExist()
                    assertEquals(center, titleY())
                } else {
                    assertEquals(initialTitle, titleY())
                    assertEquals(initialArtist, artistY())
                    assertEquals(full, brightness())
                }
            }
        }

    @Test
    fun reversingArtistColumnMidwayPreservesBothOpacities() = runDesktopComposeUiTest {
        var settings by mutableStateOf(SongColumnSettings())
        var motion: SongRowLayout? = null
        setContent {
            val layout = rememberSongRowLayout(settings.resolve(SongListPage.Album, 1050.dp, 16.dp))
            SideEffect { motion = layout }
        }
        mainClock.autoAdvance = false
        fun fraction() = runOnIdle {
            val current = assertNotNull(motion)
            assertEquals(1f, current.subtitleFraction() + current.opacity(SongField.Artist), 0.001f)
            current.subtitleFraction()
        }
        runOnIdle { settings = settings.toggle(SongField.Artist, true) }
        mainClock.advanceTimeBy(64)
        assertTrue(fraction() in 0.01f..0.99f)
        val outgoing = runOnIdle {
            settings = settings.toggle(SongField.Artist, false)
            assertNotNull(motion)
        }
        mainClock.advanceTimeByFrame()
        // Compose advances the outgoing animation once before it recomposes the new target.
        val midway = outgoing.subtitleFraction()
        assertTrue(midway in 0.01f..0.99f)
        runOnIdle { assertNotSame(outgoing, motion) }
        assertEquals(midway, fraction())
        mainClock.advanceTimeBy(64)
        assertTrue(fraction() > midway && fraction() < 1f)
        mainClock.advanceTimeBy(240)
        assertEquals(1f, fraction())
    }

    @Test
    fun reversingAtCompactBreakpointKeepsCurrentProgress() = runDesktopComposeUiTest {
        val settings = SongColumnSettings().toggle(SongField.Artist, true)
        var width by mutableIntStateOf(460)
        var motion: SongRowLayout? = null
        setContent {
            val layout = rememberSongRowLayout(settings.resolve(SongListPage.Songs, width.dp, 16.dp))
            SideEffect { motion = layout }
        }
        mainClock.autoAdvance = false
        runOnIdle {
            assertNull(motion)
            width = 1050
        }
        mainClock.advanceTimeBy(64)
        val midway = runOnIdle {
            val current = assertNotNull(motion)
            val fraction = current.headerFraction()
            assertTrue(fraction in 0.01f..0.99f)
            assertEquals(fraction, current.opacity(SongField.Format))
            assertEquals(1f - fraction, current.subtitleFraction(), 0.001f)
            width = 460
            fraction
        }
        mainClock.advanceTimeBy(80)
        runOnIdle {
            val current = assertNotNull(motion)
            val fraction = current.headerFraction()
            assertTrue(fraction > 0f && fraction < midway)
            assertEquals(1f - fraction, current.subtitleFraction(), 0.001f)
        }
        mainClock.advanceTimeBy(240)
        runOnIdle { assertNull(motion) }
    }

    @Test
    fun columnsAndCoverFoldTogetherWithoutHidingHeader() = runDesktopComposeUiTest {
        var settings by mutableStateOf(SongColumnSettings())
        var motion: SongRowLayout? = null
        setContent {
            val layout = rememberSongRowLayout(settings.resolve(SongListPage.Songs, 1050.dp, 16.dp))
            SideEffect { motion = layout }
        }
        mainClock.autoAdvance = false
        val initialWidth = runOnIdle {
            settings = settings.toggle(SongField.Format, false).copy(cover = false)
            assertNotNull(motion).width(SongField.Format)
        }
        mainClock.advanceTimeBy(64)
        runOnIdle {
            val current = assertNotNull(motion)
            assertTrue(current.opacity(SongField.Format) in 0.01f..0.99f)
            assertTrue(current.width(SongField.Format) in 0.1f..(initialWidth - 0.1f))
            assertEquals(1f, current.headerFraction())
            assertEquals(current.coverFraction(), current.opacity(SongField.Format))
        }
        mainClock.advanceTimeBy(240)
        runOnIdle {
            val current = assertNotNull(motion)
            assertFalse(SongField.Format in current.fields)
            assertFalse(current.cover)
        }
    }
}
