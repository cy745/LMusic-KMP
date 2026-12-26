@file:Suppress("DEPRECATION") // Test the same clipboard local used by the metadata actions.

package com.lalilu.lhome.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.lalilu.WindowWrapper
import com.lalilu.component.LocalWindowResizeInProgress
import com.lalilu.lhome.component.SongAlbumInfoCard
import com.lalilu.lhome.screen.detail.MetadataInfos
import com.lalilu.lmedia.domain.model.LAlbum
import com.lalilu.lmedia.domain.model.LAudio
import org.koin.compose.KoinApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SongDetailLayoutTest {
    @Test
    fun compactTransitionFinishesInBothDirectionsBeforeMouseUp() =
        runDesktopComposeUiTest(width = 800, height = 1200) {
            val width = mutableIntStateOf(599)
            val resizing = mutableStateOf(false)
            val song = LAudio(id = "test", title = "Track title", extra = mapOf("albumName" to "Tag album"))
            val album = LAlbum(id = "album", title = "Album card")
            setContent {
                CompositionLocalProvider(
                    LocalWindowResizeInProgress provides resizing,
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                ) {
                    KoinApplication(application = {}) {
                        MaterialTheme {
                            WindowWrapper(Modifier.width(width.intValue.dp)) {
                                SongDetailScreenContent(song, listOf(album), albumTrackCount = 2)
                            }
                        }
                    }
                }
            }
            fun bounds(text: String) = onNodeWithText(text).fetchSemanticsNode().boundsInRoot
            waitForIdle()
            val compactCard = bounds("Album card")
            mainClock.autoAdvance = false
            runOnIdle {
                resizing.value = true
                width.intValue = 600
            }
            mainClock.advanceTimeBy(80)
            val moving = bounds("Track title")
            val movingCard = bounds("Album card")
            mainClock.advanceTimeBy(1000)
            val wide = bounds("Track title")
            val wideCard = bounds("Album card")
            assertEquals(298f, wide.left)
            assertTrue(moving.left > wide.left)
            assertTrue(movingCard.top > wideCard.top && movingCard.top < compactCard.top)
            assertEquals(340f, wideCard.width)
            assertTrue(bounds("Tag album").top >= wideCard.bottom)
            runOnIdle { width.intValue = 599 }
            mainClock.advanceTimeBy(80)
            val returning = bounds("Track title")
            val returningCard = bounds("Album card")
            mainClock.advanceTimeBy(1000)
            val narrow = bounds("Track title")
            assertTrue(returning.top > wide.top && returning.top < narrow.top)
            assertTrue(returningCard.top > wideCard.top && returningCard.top < compactCard.top)
            assertEquals(compactCard, bounds("Album card"))
            assertTrue(compactCard.top >= narrow.bottom)
            val tag = bounds("Tag album")
            assertTrue(tag.top >= compactCard.bottom)
            runOnIdle { resizing.value = false }
            mainClock.advanceTimeBy(500)
            assertEquals(narrow, bounds("Track title"))
            assertEquals(compactCard, bounds("Album card"))
            assertEquals(tag, bounds("Tag album"))
        }

    @Test
    fun resizingUsesTheContentWidthAndKeepsTheAlbumInItsOwnRow() =
        runDesktopComposeUiTest(width = 2000, height = 1600) {
            val width = mutableIntStateOf(400)
            val path = "/Music/" + "a long directory/".repeat(8) + "Sunny Rain.flac"
            val song = LAudio(
                id = "song", title = "Track title", mediaSourceName = "Local music",
                extra = mapOf(
                    "artistName" to "Artist", "albumName" to "Tag album",
                    "albumArtist" to "Tag artist", "composer" to "Composer name", "path" to path
                )
            )
            val album = LAlbum(id = "album", title = "Album card", subtitle = "Album artist")
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f), LocalInspectionMode provides true) {
                    KoinApplication(application = {}) {
                        MaterialTheme {
                            Row(Modifier.width((width.intValue + 240).dp)) {
                                Spacer(Modifier.width(240.dp))
                                WindowWrapper(Modifier.weight(1f)) {
                                    SongDetailScreenContent(song, listOf(album), albumTrackCount = 6)
                                }
                            }
                        }
                    }
                }
            }

            fun bounds(text: String) = onNodeWithText(text).fetchSemanticsNode().boundsInRoot
            fun check(available: Int, columns: Int, padding: Int) {
                runOnIdle { width.intValue = available }
                waitForIdle()
                val compact = columns == 1
                val content = minOf(available, 1200)
                val left = 240f + (available - content) / 2
                val card = bounds("Album card")
                val title = bounds("Track title")
                assertEquals(left + padding, card.left)
                assertEquals(if (compact) content - 32f else 340f, card.width)
                assertEquals(left + padding + (if (compact) 0f else 282f), title.left)
                assertTrue(if (compact) title.top >= available else title.top < 250)
                assertTrue(card.top >= title.bottom && card.top >= 250f)
                val margin = if (compact) 20 else padding
                val innerWidth = content - 2f * margin
                val tag = bounds("Tag album")
                val cellWidth = (innerWidth - (columns - 1) * 24) / columns
                val tagText = onNodeWithText("Tag album", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                assertEquals(cellWidth + 20f, tag.width, 1f)
                assertEquals(left + margin + (if (compact) 0f else cellWidth + 24f), tagText.left, 1f)
                assertEquals(10f, tagText.left - tag.left)
                assertEquals(if (compact) 4f else 8f, tag.bottom - tagText.bottom)
                assertTrue(tag.top >= card.bottom)
                val file = bounds(path)
                val pathText = onNodeWithText(path, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                assertEquals(left + margin, pathText.left)
                assertEquals(10f, pathText.left - file.left)
                assertEquals(innerWidth + 20f, file.width)
                assertTrue(file.top >= bounds("Local music").bottom)
            }

            check(400, 1, 16)
            check(460, 1, 16)
            check(599, 1, 16)
            check(600, 2, 16)
            check(839, 2, 22)
            check(840, 3, 22)
            check(1200, 3, 32)
            check(1680, 3, 32)
            check(390, 1, 16)
        }

    @Test
    fun metadataColumnsShareWidthAndWrapLongValuesWithoutClippingTheNextRow() =
        runDesktopComposeUiTest(width = 2000, height = 2100) {
            val columns = mutableIntStateOf(2)
            val longAlbum = "VeryLongAlbumName".repeat(10)
            val longArtist = "歌手名と演奏者".repeat(12)
            val path = "D:/Music/" + "folder/".repeat(40) + "track.flac"
            val tags = linkedMapOf(
                "artistName" to "Singer", "albumName" to longAlbum, "albumArtist" to longArtist,
                "composer" to "Composer", "genre" to "Jazz", "comment" to "Notes"
            )
            val song = LAudio(mediaSourceName = "Local", extra = tags + ("path" to path))
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(2f), LocalInspectionMode provides true) {
                    MaterialTheme {
                        val width = if (columns.intValue == 2) 601.5.dp else 841.5.dp
                        MetadataInfos(Modifier.width(width), song, columns.intValue, horizontalPadding = 16.dp)
                    }
                }
            }

            fun assertFullText(value: String) {
                val results = mutableListOf<TextLayoutResult>()
                onNodeWithText(value, useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
                val result = results.single()
                assertTrue(result.lineCount > 2)
                assertTrue(!result.hasVisualOverflow)
                assertEquals(value.length, result.getLineEnd(result.lineCount - 1))
            }

            for (count in listOf(2, 3)) {
                runOnIdle { columns.intValue = count }
                waitForIdle()
                val cells = tags.values.map { onNodeWithText(it).fetchSemanticsNode().boundsInRoot }
                val widths = cells.map { it.width }
                assertTrue(widths.max() - widths.min() <= 1f, "columns=$count, widths=$widths")
                val file = onNodeWithText(path).fetchSemanticsNode().boundsInRoot
                assertEquals(12f, file.left)
                assertEquals((if (count == 2) 1203f else 1683f) - 24f, file.width)
                for (row in cells.chunked(count)) {
                    assertEquals(file.left, row.first().left)
                    assertEquals(file.right, row.last().right)
                    row.zipWithNext { a, b -> assertEquals(8f, b.left - a.right, 1f) }
                }
                cells.chunked(count).zipWithNext { above, below ->
                    assertTrue(above.maxOf { it.bottom } < below.minOf { it.top })
                }
                assertFullText(longAlbum)
                assertFullText(longArtist)
                assertFullText(path)
            }
        }

    @Test
    fun metadataHitAreaContainsTheLabelAndValueWithRoomForPointerAndTouch() =
        runDesktopComposeUiTest(width = 900, height = 600) {
            val clipboard = object : ClipboardManager {
                var copied: AnnotatedString? = null
                override fun setText(annotatedString: AnnotatedString) { copied = annotatedString }
                override fun getText() = copied
            }
            val cover = "mf-jxPrc6BG7yEryZK70KcWpb_67741a78"
            val song = LAudio(
                mediaSourceName = "Local",
                extra = linkedMapOf("coverArt" to cover, "file_size" to "40183547", "path" to "pinKing.flac")
            )
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f), LocalClipboardManager provides clipboard) {
                    MaterialTheme {
                        MetadataInfos(
                            Modifier.fillMaxWidth().background(Color.White),
                            song, columns = 3, horizontalPadding = 24.dp
                        )
                    }
                }
            }
            val item = onNodeWithText(cover).assertHasClickAction()
            val box = item.fetchSemanticsNode().boundsInRoot
            val label = onNodeWithText("coverArt", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val value = onNodeWithText(cover, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val next = onNodeWithText("40183547").fetchSemanticsNode().boundsInRoot
            assertEquals(10f, label.left - box.left)
            assertEquals(label.left, value.left)
            assertEquals(8f, label.top - box.top)
            assertEquals(8f, box.bottom - value.bottom)
            assertTrue(next.left > box.right)

            val inset = Offset(label.left - 5f, label.center.y)
            onRoot().performMouseInput { moveTo(inset) }
            val hover = onRoot().captureToImage().toPixelMap()
            val y = inset.y.toInt()
            assertTrue(hover[inset.x.toInt(), y] != Color.White)
            assertEquals(Color.White, hover[box.right.toInt() + 1, y])
            assertEquals(Color.White, hover[next.left.toInt() + 5, y])

            onRoot().performTouchInput { longClick(inset) }
            runOnIdle { assertEquals(cover, clipboard.copied?.text) }
            onRoot().performTouchInput { longClick(Offset(next.left + 5f, next.center.y)) }
            runOnIdle { assertEquals("40183547", clipboard.copied?.text) }
        }

    @Test
    fun longAlbumNamesWrapWithoutAnArtistOrAnEmptyDetailLine() =
        runDesktopComposeUiTest(width = 340, height = 700) {
            val name = "Sunny Rain (Original Soundtrack and Instrumental Collection) ".repeat(3)
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f), LocalInspectionMode provides true) {
                    MaterialTheme {
                        Column {
                            SongAlbumInfoCard(album = LAlbum(id = "a", title = name, subtitle = " "), year = "2024")
                            SongAlbumInfoCard(album = LAlbum(id = "b", title = "Short"), trackCount = 0)
                        }
                    }
                }
            }
            onNodeWithText(" ", useUnmergedTree = true).assertDoesNotExist()
            val lines = onNodeWithText(name, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val year = onNodeWithText("2024", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue(lines.height > 60f)
            assertTrue(year.top >= lines.bottom)
            assertEquals(84f, onNodeWithText("Short").fetchSemanticsNode().boundsInRoot.height)
        }

    @Test
    fun unavailableAlbumImageKeepsAnOpaqueSleeveInFrontOfTheRecord() =
        runDesktopComposeUiTest(width = 360, height = 110) {
            var sleeve = Color.Unspecified
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f), LocalInspectionMode provides true) {
                    KoinApplication(application = {}) {
                        MaterialTheme {
                            sleeve = MaterialTheme.colorScheme.surfaceContainerHighest
                            SongAlbumInfoCard(
                                imageData = "file:///does-not-exist-lmusic.png", title = "Missing",
                                modifier = Modifier.width(340.dp)
                            )
                        }
                    }
                }
            }
            val pixels = onRoot().captureToImage().toPixelMap()
            assertEquals(sleeve, pixels[20, 42])
            assertEquals(sleeve, pixels[66, 42])
            assertTrue(pixels[79, 42] != sleeve)
        }
}
