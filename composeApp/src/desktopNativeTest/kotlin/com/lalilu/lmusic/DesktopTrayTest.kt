package com.lalilu.lmusic

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class DesktopTrayTest {
    @Test fun definitiveHostStatusIsCheckedOnce() = runTest {
        for (status in listOf(0, 1)) {
            var calls = 0
            assertEquals(status == 1, probeTrayHost { calls++; status })
            assertEquals(1, calls)
        }
    }

    @Test fun transientTimeoutDoesNotLoseTrayAndPermanentFailureIsBounded() = runTest {
        val responses = listOf(-1, 1).iterator()
        assertTrue(probeTrayHost { responses.next() })
        var calls = 0
        assertFalse(probeTrayHost { calls++; -1 })
        assertEquals(3, calls)
    }

    @Test fun staysInsideWorkAreaAcrossDisplaysAndScaleFactors() {
        for ((width, height) in listOf(1920 to 1040, 1280 to 960, 300 to 225)) {
            for (scale in listOf(1f, 1.25f, 2f, 3f)) {
                for (x in listOf(-width, -1)) for (y in listOf(-100, height + 60)) {
                    val p = panelBounds(x, y, -width, 20, width, height, scale)
                    assertTrue(p.x >= -width && p.x + p.width <= 0)
                    assertTrue(p.y >= 20 && p.y + p.height <= height + 20)
                    if (width >= 310 * scale && height >= 366 * scale) assertEquals(scale, p.scale)
                }
            }
        }
    }

    @Test fun anchorsBelowMenuBarOrAboveTaskbar() {
        assertEquals(PanelBounds(345, 35, 310, 366, 1f), panelBounds(500, 12, 0, 25, 1200, 800, 1f))
        assertEquals(PanelBounds(345, 449, 310, 366, 1f), panelBounds(500, 850, 0, 25, 1200, 800, 1f))
    }

    @Test fun bothSurfacesFollowCoverWithoutSacrificingContrast() {
        val red = trayPalette(Color.Red)
        val blue = trayPalette(Color.Blue)
        assertNotEquals(red.accent, blue.accent)
        assertNotEquals(red.background, blue.background)
        for (seed in listOf(Color.Black, Color.White, Color.Red, Color.Blue, Color.Green)) {
            val palette = trayPalette(seed)
            assertTrue(1.05f / (palette.background.luminance() + .05f) > 7f)
            assertTrue((palette.accent.luminance() + .05f) / (Color(0xff111b24).luminance() + .05f) > 4.5f)
        }
    }
}
