package com.lalilu.lhome.screen

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lalilu.RemixIcon
import com.lalilu.adaptiveValue
import com.lalilu.common.ext.requestFor
import com.lalilu.component.AdaptiveLookaheadScope
import com.lalilu.component.adaptiveGridPadding
import com.lalilu.component.scrollbar.ScrollbarBox
import com.lalilu.extensions.PassThroughHelper
import com.lalilu.extensions.SharedContext
import com.lalilu.krouter.annotation.Destination
import com.lalilu.component.PageMaxWidth
import com.lalilu.lhome.component.SongAlbumInfoCard
import com.lalilu.lhome.lhome.generated.resources.Res
import com.lalilu.lhome.lhome.generated.resources.song_detail_screen_title
import com.lalilu.lhome.screen.detail.MetadataInfos
import com.lalilu.lhome.screen.detail.releaseYear
import com.lalilu.lhome.viewmodel.SongDetailVM
import com.lalilu.lmedia.domain.model.LAlbum
import com.lalilu.lmedia.domain.model.LArtist
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmedia.domain.model.LAudioExtraKeys
import com.lalilu.lmedia.domain.model.albumArtist
import com.lalilu.lmedia.domain.model.albumName
import com.lalilu.lmedia.domain.model.artistName
import com.lalilu.lmedia.domain.model.artistNames
import com.lalilu.lmedia.domain.model.libraryAlbumId
import com.lalilu.lmedia.domain.model.libraryArtistIds
import com.lalilu.lmedia.domain.model.normalizeLibraryName
import com.lalilu.lmedia.domain.repository.AudioRepository
import com.lalilu.lmedia.domain.repository.getAudioByPlaybackId
import com.lalilu.lmedia.rememberMediaCoverRequest
import com.lalilu.lplayer.LPlayer
import com.lalilu.lplayer.action.PlayerAction
import com.lalilu.lplayer.playback.Playback
import com.lalilu.lplayer.playback.PlaybackMode
import com.lalilu.navigation.AppRouter
import com.lalilu.navigation.Screen
import com.lalilu.navigation.ScreenAction
import com.lalilu.navigation.ScreenActionFactory
import com.lalilu.navigation.ScreenInfo
import com.lalilu.navigation.ScreenInfoFactory
import com.lalilu.navigation.screenCoverFrom
import com.lalilu.navigation.smartbar.ActionIconButton
import com.lalilu.navigation.smartbar.SmartBarColors
import com.lalilu.packed.CoverTitleHeader
import com.lalilu.packed.CoverTitleHeaderVisibility
import com.lalilu.preview.preview
import com.lalilu.slotContent
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import org.koin.core.qualifier.named

@Serializable
@Destination("/song/detail")
data class SongDetailScreen(
    val mediaId: String,
    val song: LAudio? = null,
    val sharedMap: Map<String, String> = emptyMap(),
) : Screen, ScreenInfoFactory, ScreenActionFactory {
    override val key: String = "${super.key}:$mediaId"

    override fun provideScreenCover() = screenCoverFrom<AudioRepository>(song) { it.getAudioByPlaybackId(mediaId) }

    @Composable
    override fun provideScreenInfo(): ScreenInfo = remember {
        ScreenInfo(
            title = { stringResource(Res.string.song_detail_screen_title) },
            icon = RemixIcon.Media.musicLine
        )
    }

    @Composable
    override fun provideScreenActions(): List<ScreenAction> {
        val playback = LPlayer.instance
        val likeAction = remember(mediaId) {
            requestFor<ScreenAction>(named("like_action")) { parametersOf(mediaId) }
        }
        val addToPlaylistAction = remember(mediaId) {
            requestFor<ScreenAction>(named("add_song_to_playlist_action")) { parametersOf(mediaId) }
        }
        return rememberSongDetailActions(mediaId, playback, likeAction, addToPlaylistAction)
    }

    @Composable
    override fun Content() {
        val vm = koinViewModel<SongDetailVM>(parameters = { parametersOf(mediaId) })
        val albumSummary by vm.albumSummary.collectAsState()
        val artistsList by vm.artists.collectAsState()
        val song = vm.songState.value ?: song
        val summary = albumSummary?.takeIf { it.album.id == song?.libraryAlbumId() }

        SongDetailScreenContent(
            song = song,
            albums = listOfNotNull(summary?.album),
            albumTrackCount = summary?.trackCount,
            artists = artistsList,
            sharedMap = sharedMap
        )
    }
}

/** The action instances stay stable; playback observations live inside Dynamic content. */
@Composable
internal fun rememberSongDetailActions(
    mediaId: String,
    playback: Playback,
    likeAction: ScreenAction?,
    addToPlaylistAction: ScreenAction?,
): List<ScreenAction> = remember(mediaId, playback, likeAction, addToPlaylistAction) {
    val next: (com.lalilu.navigation.ActionContext) -> Unit = { PlayerAction.AddToNext(mediaId).action() }
    val play: (com.lalilu.navigation.ActionContext) -> Unit = { PlayerAction.PlayOrToggleById(mediaId).action() }
    listOfNotNull(
        ScreenAction.Dynamic { context ->
            val mode by playback.playbackMode.collectAsState()
            ActionIconButton(
                context = context,
                title = "下一首播放",
                color = SmartBarColors.PlayNext,
                icon = if (mode == PlaybackMode.SHUFFLE) RemixIcon.Editor.insertRowTop
                else RemixIcon.Editor.insertRowBottom,
                onClick = { next(context) },
            )
        },
        addToPlaylistAction,
        ScreenAction.Dynamic { context ->
            val queue by playback.queue.expandedItems.collectAsState()
            val wantsToPlay by playback.wantsToPlay.collectAsState()
            val pause = queue.currentItem()?.playbackId == mediaId && wantsToPlay
            ActionIconButton(
                context = context,
                title = if (pause) "暂停" else "播放",
                icon = if (pause) RemixIcon.Media.pauseFill else RemixIcon.Media.playFill,
                onClick = { play(context) },
            )
        },
        likeAction,
        ScreenAction.DeepLink("next", next),
        ScreenAction.DeepLink("play", play),
    )
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SongDetailScreenContent(
    song: LAudio? = null,
    albums: List<LAlbum> = emptyList(),
    artists: List<LArtist> = emptyList(),
    sharedMap: Map<String, String> = emptyMap(),
    albumTrackCount: Int? = null,
) = SharedContext(sharedMap = sharedMap) {
    // Navigation already carries the song metadata. Keep the same rows present while
    // repository subscriptions start, instead of inserting them during the transition.
    val displayedAlbums = remember(song, albums) {
        albums.ifEmpty {
            song?.let { listOf(LAlbum(
                id = it.libraryAlbumId(),
                title = normalizeLibraryName(it.albumName ?: "Unknown"),
                subtitle = it.albumArtist?.let(::normalizeLibraryName).orEmpty(),
            )) }.orEmpty()
        }
    }
    val displayedArtists = remember(song, artists) {
        artists.ifEmpty {
            song?.let { audio ->
                audio.libraryArtistIds().zip(audio.artistNames()).map { (id, name) ->
                    LArtist(id = id, title = name)
                }
            }.orEmpty()
        }
    }
    val coverData = rememberMediaCoverRequest(song)
    val columns by adaptiveValue(compact = { 1 }, medium = { 2 }, expanded = { 3 })
    val horizontalPadding = adaptiveGridPadding()
    val layoutTransition = updateTransition(columns > 1, label = "Song detail layout")

    val navigationBar = WindowInsets.navigationBars.asPaddingValues()
    val smartBarHeight = PassThroughHelper.getValue(
        key = "SmartBarHeight",
        default = { navigationBar.calculateBottomPadding() }
    )

    // Keep the scrollbar at the viewport edge even when the page width is capped.
    val scrollState = rememberScrollState()
    val padding = PaddingValues(bottom = smartBarHeight() + 16.dp)
    val headerVisibility = remember { CoverTitleHeaderVisibility() }
    ScrollbarBox(
        scrollState, Modifier.fillMaxSize().then(headerVisibility.viewportModifier),
        contentPadding = padding, visible = !headerVisibility.compactCoverVisible,
    ) { viewport ->
        Column(
            viewport.verticalScroll(scrollState)
                .padding(padding)
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = PageMaxWidth)
                .fillMaxWidth()
        ) {
            CoverTitleHeader(
                visibility = headerVisibility,
                layoutTransition = layoutTransition,
                wideHorizontalPadding = horizontalPadding,
                coverData = coverData,
                title = song?.title ?: "Unknown",
                subtitle = song?.subtitle,
                subtitleContent = { modifier ->
                    if (displayedArtists.isNotEmpty()) {
                        FlowRow(
                            modifier = modifier,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            displayedArtists.forEachIndexed { index, artist ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (index > 0) {
                                        Text("·", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 4.dp),
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
                                    }
                                    val interaction = remember(artist.id) { MutableInteractionSource() }
                                    val hovered by interaction.collectIsHoveredAsState()
                                    val pressed by interaction.collectIsPressedAsState()
                                    Text(
                                        text = artist.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface.copy(
                                            alpha = if (hovered || pressed) 1f else 0.65f),
                                        modifier = Modifier.clickable(
                                            interactionSource = interaction,
                                            indication = null,
                                            role = Role.Button,
                                        ) {
                                            AppRouter.route("/pages/artists/detail")
                                                .with("artistId", artist.id)
                                                .with("artist", artist)
                                                .push()
                                        }.heightIn(min = 36.dp).wrapContentHeight(),
                                    )
                                }
                            }
                        }
                    } else {
                        Text(song?.artistName.orEmpty(), modifier = modifier,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                extraContent = {
                    val tagContents = listOf("music_tags", "lyrico_tags", "lddc_tags")
                        .mapNotNull { key -> slotContent(key)?.let { key to it } }
                        .toMap()

                    if (tagContents.isNotEmpty()) {
                        FlowRow(
                            modifier = Modifier.padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            tagContents.forEach { (_, content) ->
                                content.ApplyContent(modifier = Modifier) {
                                    "song" composableT { song }
                                }
                            }
                        }
                    }
                }
            )

            if (displayedAlbums.isNotEmpty()) {
                AdaptiveLookaheadScope cards@{
                    FlowRow(
                        modifier = Modifier.fillMaxWidth()
                            .padding(horizontal = horizontalPadding)
                            .padding(top = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        displayedAlbums.forEach { album ->
                            key(album.id) {
                                SongAlbumInfoCard(
                                    modifier = Modifier.animateBounds(
                                        lookaheadScope = this@cards,
                                        modifier = Modifier
                                            .widthIn(max = if (columns == 1) Dp.Unspecified else 340.dp)
                                            .fillMaxWidth()
                                    ),
                                    album = album,
                                    year = song?.releaseYear(),
                                    trackCount = albumTrackCount,
                                    onClick = { albumSharedMap ->
                                        AppRouter.route("/pages/albums/detail")
                                            .with("albumId", album.id)
                                            .with("album", album)
                                            .with("sharedMap", albumSharedMap)
                                            .push()
                                    }
                                )
                            }
                        }
                    }
                }
            }
            if (song != null) {
                MetadataInfos(
                    modifier = Modifier.fillMaxWidth(),
                    song = song,
                    columns = columns,
                    horizontalPadding = if (columns == 1) 20.dp else horizontalPadding,
                )
            }
        }
    }
}


@Preview
@Composable
private fun SongDetailScreenContentPreview() = preview {
    enableNetworkImage()
    setFallbackUrl("https://www.dmoe.cc/random.php")

    val artists = listOf(
        LArtist(
            id = "id",
            title = "ヤバス",
            subtitle = "Yabus",
            extra = mapOf(),
        ),
        LArtist(
            id = "id",
            title = "リィフ",
            subtitle = "Ryu",
            extra = mapOf(),
        )
    )

    val album = LAlbum(
        id = "id",
        title = "ヤバス",
        subtitle = "Yabus",
        extra = mapOf(),
    )

    val song = LAudio(
        id = "id",
        title = "ライアーメイデン (feat. りぃふ)",
        subtitle = "ヤバス/りぃふ",
        extra = mapOf(
            LAudioExtraKeys.AlbumName to "ヤバス/りぃふ",
            LAudioExtraKeys.ArtistName to "artist",
            LAudioExtraKeys.AlbumArtist to "albumArtist",
            LAudioExtraKeys.Composer to "composer",
        ),
        mediaSourceName = ""
    )

    // song.link(artists[0]) - removed with entity Linkable
    // song.link(artists[1]) - removed
    // song.link(album) - removed

    SongDetailScreenContent(song = song)
}

@Preview(device = Devices.TABLET)
@Composable
private fun SongDetailScreenContentPreviewForPad() {
    SongDetailScreenContentPreview()
}
