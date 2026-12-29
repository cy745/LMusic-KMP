package com.lalilu

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import com.lalilu.navigation.smartbar.ActionItemContent
import com.lalilu.navigation.smartbar.LongClickActionItemContent
import com.lalilu.navigation.smartbar.SmartBarColors
import com.lalilu.navigation.smartbar.SmartBarOpacity
import com.lalilu.navigation.smartbar.animateActionColor
import com.lalilu.navigation.smartbar.readableActionColor
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CoverColorSchemeTest {
    private val covers = listOf(
        Color.Red, Color.Green, Color.Blue, Color.Yellow, Color.Cyan, Color.Magenta,
        Color.White, Color.Black, Color.Gray, Color(0xFF80818A), Color(0xFFACDAFE), Color(0xFFFFADCD),
        Color(0xFF7E7097)
    )

    @Test
    fun controlsAndTimeLabelsRemainReadableInBothModes() {
        for (dark in listOf(false, true)) for (seed in covers) {
            val scheme = coverColorScheme(seed, dark)
            fun checkContrast(text: Color, fill: Color) {
                val a = text.luminance()
                val b = fill.luminance()
                val contrast = (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
                assertTrue(contrast >= 4.5f, "seed=$seed dark=$dark $text over $fill contrast=$contrast")
            }
            with(scheme) {
                assertEquals(coverThemeColors(seed, dark).accent, primary)
                checkContrast(onPrimary, primary)
                checkContrast(onPrimaryContainer, primaryContainer)
                checkContrast(onSecondary, secondary)
                checkContrast(onSecondaryContainer, secondaryContainer)
                checkContrast(primary, surface)
                checkContrast(onSurface, surfaceContainerHighest)
                val (progress, time) = playbackColors(seed, dark)
                assertEquals(dark, time.luminance() > progress.luminance())
                checkContrast(time, progress)
                val track = Color(0x33646464).compositeOver(background)
                if (dark) assertTrue(progress.luminance() > track.luminance() + .015f)
                else assertTrue(progress.luminance() < track.luminance() - .05f)
                checkContrast(time, track)
                checkContrast(time, progress.copy(alpha = .35f).compositeOver(track))
                val actions = with(SmartBarColors) {
                    listOf(Sort, Select, Search, Locate, SelectAll, DeselectAll, ToggleTitle,
                        AddToPlaylist, Favorite, PlayNext, Confirm, Save, error)
                }
                val inks = actions.map { readableActionColor(it, background) }
                assertEquals(actions.size, inks.distinct().size)
                for (backdrop in listOf(Color.Black, Color.White)) {
                    val bar = background.copy(alpha = SmartBarOpacity).compositeOver(backdrop)
                    for (ink in inks) for (alpha in listOf(.15f, .2f)) {
                        checkContrast(ink, ink.copy(alpha = alpha).compositeOver(bar))
                    }
                }
                checkContrast(onSurfaceVariant, primaryContainer)
                checkContrast(onSurfaceVariant, onSurface.copy(alpha = .05f).compositeOver(surface))
                checkContrast(onSurface, surface)
                checkContrast(onBackground, background)
                checkContrast(onPrimaryContainer, onPrimaryContainer.copy(alpha = .2f).compositeOver(surface))
            }
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun actionLabelsAndLongPressTipKeepRenderedContrast() {
        for (dark in listOf(false, true)) runDesktopComposeUiTest(width = 600, height = 480) {
            val background = coverColorScheme(Color.Blue, dark).background
            val backdrop = if (dark) Color.White else Color.Black
            val bar = background.copy(alpha = SmartBarOpacity).compositeOver(backdrop)
            val ink = readableActionColor(SmartBarColors.Search, background)
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(3f)) {
                    Column(Modifier.background(bar)) {
                        ActionItemContent(color = ink, title = "Search", subTitle = "Results")
                        LongClickActionItemContent(color = ink, title = "Delete",
                            subTitle = "Selection", fullyExpended = true)
                    }
                }
            }
            checkLabel("Search", dark)
            checkLabel("Results", dark)
            checkLabel("Selection", dark)
            onNodeWithText("Delete").performClick()
            mainClock.advanceTimeBy(500)
            checkLabel("长按以执行", dark)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun actionLabelsStayReadableThroughoutCoverChanges() {
        for (dark in listOf(true, false)) runDesktopComposeUiTest(width = 600, height = 240) {
            val seed = mutableStateOf(Color.Cyan)
            val backdrop = if (dark) Color.White else Color.Black
            val label = if (dark) "搜索中： Amber" else "隐藏专辑名"
            val action = if (dark) SmartBarColors.Search else SmartBarColors.ToggleTitle
            mainClock.autoAdvance = false
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(3f)) {
                    MaterialTheme(colorScheme = coverColorScheme(seed.value, dark)) {
                        val bar = MaterialTheme.colorScheme.background.copy(alpha = SmartBarOpacity)
                        Column(Modifier.background(backdrop).themeBackground(bar)) {
                            if (dark) {
                                ActionItemContent(color = animateActionColor(action), title = "搜索", subTitle = label)
                            } else {
                                ActionItemContent(color = animateActionColor(action), title = label)
                            }
                        }
                    }
                }
            }
            mainClock.advanceTimeBy(600)
            runOnUiThread { seed.value = Color.Magenta }
            repeat(36) {
                mainClock.advanceTimeByFrame()
                checkLabel(label, dark)
            }
        }
    }

    // 取实际字形和底色的明暗极值，覆盖父层透明度和文字自身的透明度。
    @OptIn(ExperimentalTestApi::class)
    private fun ComposeUiTest.checkLabel(label: String, dark: Boolean) {
        val pixels = onNodeWithText(label, useUnmergedTree = true).captureToImage().toPixelMap()
        var low = 1f
        var high = 0f
        for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
            val value = pixels[x, y].luminance()
            low = minOf(low, value)
            high = maxOf(high, value)
        }
        val contrast = (high + .05f) / (low + .05f)
        assertTrue(contrast >= 4.5f, "$label dark=$dark t=${mainClock.currentTime} contrast=$contrast")
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun coverChangesAnimateAndModeSwitchesResetTheTransition() = runComposeUiTest {
        val dark = mutableStateOf(false)
        val seed = mutableStateOf(Color.Red)
        lateinit var accent: State<Color>
        lateinit var progress: State<Color>
        lateinit var time: State<Color>
        mainClock.autoAdvance = false
        setContent {
            MaterialTheme(colorScheme = coverColorScheme(seed.value, dark.value)) {
                accent = animateThemeColor(MaterialTheme.colorScheme.primary)
                val colors = rememberPlaybackColors(seed.value)
                progress = animateThemeColor(colors.progress)
                time = animateThemeColor(colors.time)
            }
        }
        for (mode in listOf(false, true)) {
            val start = runOnIdle { progress.value }
            val accentStart = runOnIdle { accent.value }
            val timeStart = runOnIdle { time.value }
            val target = if (mode) Color.Green else Color.Blue
            val (progressTarget, timeTarget) = playbackColors(target, mode)
            runOnUiThread { seed.value = target }
            mainClock.advanceTimeBy(200)
            val mid = runOnIdle { progress.value }
            val timeMid = runOnIdle { time.value }
            assertNotEquals(timeStart, timeMid)
            assertNotEquals(timeTarget, timeMid)
            assertNotEquals(accentStart, runOnIdle { accent.value })
            assertNotEquals(coverColorScheme(target, mode).primary, runOnIdle { accent.value })
            assertNotEquals(start, mid)
            assertNotEquals(progressTarget, mid)
            val lighter = maxOf(mid.luminance(), timeMid.luminance())
            val darker = minOf(mid.luminance(), timeMid.luminance())
            assertTrue((lighter + .05f) / (darker + .05f) >= 4.5f)
            mainClock.advanceTimeBy(400)
            assertEquals(timeTarget, runOnIdle { time.value })
            assertEquals(coverColorScheme(target, mode).primary, runOnIdle { accent.value })
            assertEquals(progressTarget, runOnIdle { progress.value })
            runOnUiThread { dark.value = !mode }
            mainClock.advanceTimeBy(50)
            val switched = playbackColors(target, !mode)
            assertEquals(switched.time, runOnIdle { time.value })
            assertEquals(coverColorScheme(target, !mode).primary, runOnIdle { accent.value })
            assertEquals(switched.progress, runOnIdle { progress.value })
        }
    }

    @Test
    fun playbackMatchesSoftCoverPaletteInBothModes() {
        val seed = Color(0xFF7E7097)
        assertEquals(PlaybackColors(Color(0xFFcbb9ea), Color(0xFF52426d)), playbackColors(seed, false))
        assertEquals(PlaybackColors(Color(0xFF53466b), Color(0xFFe1d2fb)), playbackColors(seed, true))
    }

    @Test
    fun mutedCoversDoNotIntroduceAColorCast() {
        for (dark in listOf(false, true)) for (seed in listOf(Color.Gray, Color(0xFF80818A))) {
            with(coverColorScheme(seed, dark)) {
                val (progress, time) = playbackColors(seed, dark)
                for (color in listOf(primary, secondary, primaryContainer, secondaryContainer, background, surface, progress, time)) {
                    assertEquals(color.red, color.green)
                    assertEquals(color.green, color.blue)
                }
            }
        }
    }
}
