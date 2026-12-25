package com.lalilu.lmusic.screen

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.lalilu.lartist.component.ArtistCard
import com.lalilu.lmedia.domain.model.LArtist
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ArtistCardTest {
    @Test
    fun highlightsOnlyTheMatchingNameInTheOriginalCredit() = runDesktopComposeUiTest(width = 600, height = 140) {
        val credit = "Ann Marie / Ann  M、C"
        val artist = LArtist(id = "artist_Ann M", title = "Ann M", subtitle = credit)
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                MaterialTheme { ArtistCard(artist = artist) }
            }
        }

        val text = onNodeWithText(credit, useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.Text].single()
        val highlight = text.spanStyles.single()
        assertEquals("Ann  M", text.text.substring(highlight.start, highlight.end))
    }

    @Test
    fun showsOriginalCreditBelowArtistAndLiveCountOnCover() = runDesktopComposeUiTest(width = 600, height = 140) {
        val artist = mutableStateOf(LArtist(id = "artist_B", title = "B", subtitle = "A / B、C", trackCount = 12))
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                MaterialTheme {
                    LazyColumn { item { ArtistCard(artist = artist.value) } }
                }
            }
        }

        fun count(n: Int) = onNode(hasText("$n 首歌曲") or hasText("$n songs"), useUnmergedTree = true)
        val title = onNodeWithText("B", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val credit = onNodeWithText("A / B、C", useUnmergedTree = true)
        val subtitle = credit.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val cover = onNodeWithContentDescription("Song Card Image", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val label = count(12).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(title.bottom <= subtitle.top && subtitle.right < cover.left)
        assertTrue(cover.contains(label.topLeft) && cover.contains(label.bottomRight))

        runOnIdle { artist.value = artist.value.copy(subtitle = "", trackCount = 13) }
        credit.assertDoesNotExist()
        count(13).assertIsDisplayed()
    }
}
