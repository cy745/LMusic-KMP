package com.lalilu.lhome.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.material3.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.lalilu.component.scrollbar.ProvideDesktopScrollbars
import com.lalilu.lhome.screen.songs.SongsEmptyState
import com.lalilu.lmedia.domain.model.artistNames
import com.lalilu.lmedia.domain.model.libraryArtistIds
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmedia.domain.model.LAudioExtraKeys
import com.lalilu.lmedia.domain.model.LArtist
import com.lalilu.navigation.smartbar.NavigatorHeader
import com.lalilu.preview.preview
import org.jetbrains.skia.Image
import java.io.File
import kotlin.math.abs
import kotlin.test.assertTrue
import kotlin.test.Test
import kotlin.test.BeforeTest
import kotlin.test.AfterTest
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin

@OptIn(ExperimentalTestApi::class)
class LibraryPresentationTest {
    @BeforeTest fun setup() { startKoin {} }
    @AfterTest fun teardown() { stopKoin() }

    @Test fun songDetailThumbKeepsItsLengthWhenDraggingBetweenCoverAndMetadata() =
        runDesktopComposeUiTest(width = 400, height = 620) {
            val song = mutableStateOf(
                LAudio(
                    id = "song", title = "Test song", mediaSourceName = "local",
                    extra = (1..24).associate { "field-$it" to "value-$it" } +
                        (LAudioExtraKeys.AlbumName to "Test album"),
                )
            )
            setContent {
                preview {
                    CompositionLocalProvider(LocalDensity provides Density(1f)) {
                        MaterialTheme(colorScheme = lightColorScheme(onSurface = Color.Green)) {
                            Box(Modifier.fillMaxSize().background(Color.White)) {
                                ProvideDesktopScrollbars { SongDetailScreenContent(song = song.value) }
                            }
                        }
                    }
                }
            }
            // Sample the painted thumb, including while the mouse is still held.
            fun thumb(): IntRange {
                val image = onRoot().captureToImage().toPixelMap()
                val rows = (0 until image.height).filter { y ->
                    val pixel = image[image.width - 8, y]
                    val beside = image[image.width - 5, y]
                    maxOf(pixel.green - beside.green, beside.red - pixel.red, beside.blue - pixel.blue) > 0.25f
                }
                return if (rows.isEmpty()) IntRange.EMPTY else rows.first()..rows.last()
            }
            val page = onNode(hasScrollAction() and hasAnyDescendant(hasText("Test song")))
            fun scrollBy(pixels: Float) = page.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, pixels) }
            assertTrue(thumb().isEmpty(), "Cover visible at the top")
            scrollBy(399f)
            assertTrue(thumb().isEmpty(), "One pixel of the cover is still visible")
            scrollBy(1f)
            val top = thumb()
            assertTrue(!top.isEmpty(), "The cover left the viewport but the title is still visible")
            onNodeWithText("Test song").assertIsDisplayed()
            val grab = Offset(392f, (top.first + top.last) / 2f)
            onRoot().performMouseInput { moveTo(grab); press() }
            for (y in listOf(270f, 470f, 617f, 320f, 0f)) {
                onRoot().performMouseInput { moveTo(grab.copy(y = y)) }
                val current = thumb()
                assertTrue(
                    abs(current.count() - top.count()) <= 2,
                    "Thumb changed from ${top.count()} to ${current.count()} px while dragging",
                )
                if (y == 617f) {
                    assertTrue(current.first > top.first)
                    onNodeWithText("value-24").assertIsDisplayed()
                }
            }
            onRoot().performMouseInput { release() }
            assertTrue(thumb().isEmpty(), "Releasing over the visible cover hides the thumb")
            onNodeWithText("Test song").assertIsDisplayed()

            runOnIdle {
                val moreFields = (25..48).associate { "field-$it" to "value-$it" }
                song.value = song.value.copy(extra = song.value.extra.orEmpty() + moreFields)
            }
            scrollBy(400f)
            assertTrue(thumb().count() in 1 until top.count(), "Additional metadata must shrink the thumb")
        }

    @Test fun artistLinksAppearWhenMetadataArrivesAfterHeaderComposition() = runDesktopComposeUiTest(width = 1000, height = 700) {
        val artists = mutableStateOf(emptyList<LArtist>())
        setContent {
            preview {
                SongDetailScreenContent(
                    song = LAudio(id = "fixture", title = "合作歌曲", mediaSourceName = "local"),
                    artists = artists.value,
                )
            }
        }
        runOnIdle {
            artists.value = listOf(
                LArtist(id = "artist_one", title = "第一位歌手", subtitle = "", extra = emptyMap()),
                LArtist(id = "artist_two", title = "第二位歌手", subtitle = "", extra = emptyMap()),
            )
        }
        onNodeWithText("第一位歌手").assertIsDisplayed().assertHasClickAction()
        onNodeWithText("第二位歌手").assertIsDisplayed().assertHasClickAction()
    }

    @Test fun albumAndArtistLayoutIsStableWhileRepositoryStarts() = runDesktopComposeUiTest(width = 1000, height = 1200) {
        val song = LAudio(id = "snapshot", title = "歌曲", mediaSourceName = "local",
            extra = mapOf(
                com.lalilu.lmedia.domain.model.LAudioExtraKeys.AlbumName to "首帧专辑",
                com.lalilu.lmedia.domain.model.LAudioExtraKeys.ArtistName to "第一歌手 / 第二歌手",
            ))
        val albums = mutableStateOf(emptyList<com.lalilu.lmedia.domain.model.LAlbum>())
        val artists = mutableStateOf(emptyList<LArtist>())
        setContent { preview { SongDetailScreenContent(song, albums.value, artists.value) } }
        onNode(hasText("首帧专辑") and hasContentDescription("Recommend Card Cover Image")).assertIsDisplayed()
        onNodeWithText("第一歌手").assertHasClickAction()
        val albumBounds = onNode(hasText("首帧专辑") and hasContentDescription("Recommend Card Cover Image")).fetchSemanticsNode().boundsInRoot
        val artistBounds = onNodeWithText("第一歌手").fetchSemanticsNode().boundsInRoot
        runOnIdle {
            albums.value = listOf(com.lalilu.lmedia.domain.model.LAlbum(
                id = "album_首帧专辑", title = "首帧专辑", extra = emptyMap()))
            artists.value = song.libraryArtistIds().zip(song.artistNames()).map { (id, name) ->
                LArtist(id = id, title = name, extra = emptyMap())
            }
        }
        kotlin.test.assertEquals(albumBounds, onNode(hasText("首帧专辑") and hasContentDescription("Recommend Card Cover Image")).fetchSemanticsNode().boundsInRoot)
        kotlin.test.assertEquals(artistBounds, onNodeWithText("第一歌手").fetchSemanticsNode().boundsInRoot)
        runOnIdle { albums.value = albums.value.map { it.copy(title = "更新专辑") } }
        onNodeWithText("更新专辑").assertIsDisplayed()
    }

    @Test fun emptyStateRetainsReadableHeaderOnPhone() = runDesktopComposeUiTest(width = 390, height = 700) {
        setContent {
            preview {
                Surface(Modifier.fillMaxSize()) {
                    Column {
                        NavigatorHeader(title = "歌曲", subTitle = "共 0 首歌曲")
                        SongsEmptyState(searching = false, onClearSearch = {}, onAddSource = {})
                    }
                }
            }
        }
        onNodeWithText("还没有歌曲").assertIsDisplayed()
        onNodeWithText("添加媒体源后，你的歌曲会出现在这里").assertIsDisplayed()
        save("library-empty-phone.png", captureToImage())
    }

    @Test fun emptyLibraryAndSearchOfferDifferentWorkingActions() = runDesktopComposeUiTest(width = 390, height = 700) {
        val searching = mutableStateOf(false)
        var addRequests = 0
        var clearRequests = 0
        setContent {
            preview {
                Surface(Modifier.fillMaxSize()) {
                    Column {
                        NavigatorHeader(title = "歌曲", subTitle = if (searching.value) "搜索：未找到 · 0 首" else "共 0 首歌曲")
                        SongsEmptyState(
                            searching = searching.value,
                            onAddSource = { addRequests++ },
                            onClearSearch = { clearRequests++; searching.value = false },
                        )
                    }
                }
            }
        }
        onNodeWithText("添加媒体源").performClick()
        runOnIdle { kotlin.test.assertEquals(1, addRequests); kotlin.test.assertEquals(0, clearRequests); searching.value = true }
        onNodeWithText("没有找到相关歌曲").assertIsDisplayed()
        onNodeWithText("添加媒体源").assertDoesNotExist()
        save("library-search-empty-phone.png", captureToImage())
        onNodeWithText("清除搜索").performClick()
        onNodeWithText("还没有歌曲").assertIsDisplayed()
        runOnIdle { kotlin.test.assertEquals(1, clearRequests); kotlin.test.assertEquals(1, addRequests) }
    }

    @Test fun artistCreditsFollowMetadataOrderInsteadOfRepositoryOrder() {
        val song = LAudio(id = "credits", title = "合作歌曲", mediaSourceName = "local",
            extra = mapOf(com.lalilu.lmedia.domain.model.LAudioExtraKeys.ArtistName to "HoYoFair / Empty old City; HoYoFair"))
        val names = song.artistNames()
        val ids = song.libraryArtistIds()
        val entities = ids.zip(names).map { (id, name) ->
            LArtist(id = id, title = name, subtitle = "", extra = emptyMap())
        }.reversed()
        val ordered = com.lalilu.lhome.viewmodel.orderSongArtists(song, entities)
        kotlin.test.assertEquals(listOf("HoYoFair", "Empty old City"), ordered.map { it.title })
        kotlin.test.assertEquals(ids, ordered.map { it.id })
    }

    private fun save(name: String, bitmap: ImageBitmap) {
        val directory = System.getenv("LMUSIC_UI_SCREENSHOT_DIR") ?: return
        val target = File(directory).apply { mkdirs() }
        Image.makeFromBitmap(bitmap.asSkiaBitmap()).use { image ->
            image.encodeToData()?.use { File(target, name).writeBytes(it.bytes) }
        }
    }
}
