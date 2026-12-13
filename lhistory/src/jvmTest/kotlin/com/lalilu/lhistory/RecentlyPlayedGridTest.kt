package com.lalilu.lhistory

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.lalilu.WindowWrapper
import com.lalilu.lmedia.domain.model.LAudio
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class RecentlyPlayedGridTest {
    @Test
    fun differentSongAndArtistLengthsDoNotChangeColumnWidths() =
        runDesktopComposeUiTest(width = 1800, height = 1200) {
            val widthPx = mutableIntStateOf(1303)
            val songs = listOf(
                "君に最後の口づけを" to "majiko",
                "Friend" to "HoneyComeBear",
                "Flicker" to "Porter Robinson",
                "Astronomy" to "Empty old City",
                "風のたより" to "tayori",
            ).mapIndexed { index, (title, artist) ->
                LAudio(id = "$index", title = title, subtitle = artist, mediaSourceName = "local")
            }
            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(2f),
                    LocalInspectionMode provides true,
                ) {
                    MaterialTheme {
                        WindowWrapper(Modifier.width((widthPx.intValue / 2f).dp)) {
                            RecentlyPlayedGrid(songs, onPlay = {}, onNavigateToDetail = { _, _ -> })
                        }
                    }
                }
            }

            fun check(width: Int, columns: Int, inset: Int) {
                runOnIdle { widthPx.intValue = width }
                val cells = songs.map { onNodeWithText(it.title).fetchSemanticsNode().boundsInRoot }
                val widths = cells.map { it.width }
                assertTrue(widths.max() - widths.min() <= 1f, "width=$width, cells=$widths")
                assertEquals(inset.toFloat(), cells.first().left)
                assertEquals((width - inset).toFloat(), cells[columns - 1].right)
                assertEquals(cells.first().left, cells[columns].left)
                assertTrue(cells[columns].top > cells.first().top)
            }

            check(width = 1303, columns = 2, inset = 3)
            check(width = 1680, columns = 3, inset = 13)
            check(width = 780, columns = 1, inset = 0)
        }
}
