package com.lalilu.lartist.screen

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import com.lalilu.RemixIcon
import com.lalilu.common.ext.requestFor
import com.lalilu.extensions.DialogWrapper
import com.lalilu.krouter.annotation.Destination
import com.lalilu.lartist.lartist.generated.resources.Res
import com.lalilu.lartist.lartist.generated.resources.artist_detail_screen_title
import com.lalilu.lartist.viewmodel.ArtistDetailAction
import com.lalilu.lartist.viewmodel.ArtistDetailVM
import com.lalilu.lmedia.domain.repository.ArtistRepository
import com.lalilu.lmedia.dialog.GroupIdJumperDialog
import com.lalilu.lmedia.dialog.SortPanelDialog
import com.lalilu.lmedia.domain.model.LArtist
import kotlinx.coroutines.flow.map
import com.lalilu.lplayer.LPlayer
import com.lalilu.lplayer.action.PlayerAction
import com.lalilu.navigation.*
import com.lalilu.navigation.smartbar.CancellableInputerBarPanel
import com.lalilu.navigation.smartbar.CancellableScreenBarPanel
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import org.koin.core.qualifier.named

@Destination("/pages/artists/detail")
data class ArtistDetailScreen(
    val artistId: String,
    val artist: LArtist? = null,
    val sharedMap: Map<String, String> = emptyMap(),
) : Screen, ScreenInfoFactory, ScreenActionFactory, ScreenBarFactory {
    override val key: String = "${super.key}:$artistId"

    override fun provideScreenCover() = screenCoverFrom<ArtistRepository>(artist) { it.getArtist(artistId) }

    @Composable
    override fun provideScreenInfo(): ScreenInfo = remember {
        ScreenInfo(
            title = { stringResource(Res.string.artist_detail_screen_title) },
            icon = RemixIcon.UserAndFaces.userLine
        )
    }

    @Composable
    override fun provideScreenActions(): List<ScreenAction> {
        val vm = koinViewModel<ArtistDetailVM>(parameters = { parametersOf(artistId) })
        val state by vm.state

        return remember {
            val sortAction = ScreenAction.Static(
                title = { "排序" },
                icon = { RemixIcon.Editor.sortDesc },
                color = { Color(0xFF1793FF) },
                onAction = { vm.intent(ArtistDetailAction.ToggleSortPanel) }
            )
            val selectAction = ScreenAction.Static(
                title = { "选择" },
                icon = { RemixIcon.Design.editBoxLine },
                color = { Color(0xFF009673) },
                onAction = {
                    vm.selector.isSelecting.value = true
                    DialogWrapper.dismiss()
                }
            )
            val searchAction = ScreenAction.Static(
                title = { "搜索" },
                subTitle = {
                    val keyword = state.searchKeyWord
                    if (keyword.isNotBlank()) "搜索中： $keyword" else null
                },
                icon = { RemixIcon.System.menuSearchLine },
                color = { Color(0xFF8BC34A) },
                dotColor = {
                    if (state.searchKeyWord.isNotBlank()) Color.Red else null
                },
                onAction = {
                    vm.intent(ArtistDetailAction.ToggleSearcherPanel)
                    DialogWrapper.dismiss()
                }
            )
            val locateAction = ScreenAction.Static(
                title = { "定位当前播放歌曲" },
                icon = { RemixIcon.Design.focus3Line },
                color = { Color(0xFF8700FF) },
                onAction = { vm.intent(ArtistDetailAction.LocaleToPlayingItem) }
            )
            listOf(
                sortAction,
                selectAction,
                searchAction,
                locateAction,
                sortAction.deepLink("sort"),
                selectAction.deepLink("select"),
                searchAction.deepLink("search"),
                locateAction.deepLink("locate_playing"),
            )
        }
    }

    @Composable
    override fun Content() {
        val vm = koinViewModel<ArtistDetailVM>(parameters = { parametersOf(artistId) })

        val state by vm.state
        val songs by vm.songs
        val sortAction = vm.sorter.selectedAction.collectAsState()
        val sortConfig = vm.sorter.sortConfig.collectAsState()

        val artistRepo = org.koin.compose.koinInject<ArtistRepository>()
        val currentArtist by remember(artistId) {
            artistRepo.getArtist(artistId).map { it }
        }
            .collectAsState(null)

        SortPanelDialog(
            isVisible = { state.showSortPanel },
            onDismiss = { vm.intent(ArtistDetailAction.HideSortPanel) },
            supportSortActions = vm.sorter.supportedActions,
            selectedSortAction = { sortAction.value },
            sortConfig = { sortConfig.value },
            onUpdateSortConfig = { vm.intent(ArtistDetailAction.UpdateSortConfig(it)) },
            onSelectSortAction = { vm.intent(ArtistDetailAction.SelectSortAction(it)) }
        )

        GroupIdJumperDialog(
            isVisible = { state.showJumperDialog },
            onDismiss = { vm.intent(ArtistDetailAction.HideJumperDialog) },
            sortResult = songs,
            onSelectItem = { vm.intent(ArtistDetailAction.LocaleToGroupItem(it)) }
        )

        CancellableInputerBarPanel(
            isVisible = { state.showSearcherPanel },
            onDismiss = { vm.intent(ArtistDetailAction.HideSearcherPanel) },
            keyword = { state.searchKeyWord },
            onUpdateKeyword = { vm.intent(ArtistDetailAction.SearchFor(it)) }
        )

        CancellableScreenBarPanel(
            isVisible = { vm.selector.isSelecting.value },
            onDismiss = { vm.selector.isSelecting.value = false },
            screenActions = remember(vm) {
                listOfNotNull(
                    ScreenAction.Static(
                        title = { "全选" },
                        color = { Color(0xFF00ACF0) },
                        icon = { RemixIcon.System.checkboxMultipleLine },
                        onAction = { vm.selector.selectAll(songs.itemList) }
                    ),
                    ScreenAction.Static(
                        title = { "取消全选" },
                        icon = { RemixIcon.System.checkboxMultipleBlankLine },
                        color = { Color(0xFFFF5100) },
                        onAction = { vm.selector.clear() }
                    ),
                    requestFor<ScreenAction>(
                        qualifier = named("add_to_favourite_action"),
                        parameters = { parametersOf(vm.selector::selected) }
                    ),
                    requestFor<ScreenAction>(
                        qualifier = named("add_to_playlist_action"),
                        parameters = { parametersOf(vm.selector::selected) }
                    )
                )
            }
        )

        val scope = rememberCoroutineScope()
        com.lalilu.component.LibraryQueryContent(vm.songs, searching = state.searchKeyWord.isNotBlank()) {
            ArtistDetailScreenContent(
                songs = songs,
                searchKeyword = state.searchKeyWord,
                onClearSearch = { vm.intent(ArtistDetailAction.SearchFor("")) },
                artist = currentArtist,
                relatedArtists = state.relatedArtists,
                sharedMap = sharedMap,
                keys = { vm.recorder.list().filterNotNull() },
                recorder = { vm.recorder },
                eventFlow = vm.eventFlow(),
                selector = { vm.selector },
                onClickGroup = { vm.intent(ArtistDetailAction.ToggleJumperDialog) },
                onClickAddToPlaylist = {
                    currentArtist?.let {
                        scope.launch {
                            PlayerAction.UpdateList(
                                ids = songs.itemList.map { it.playbackId },
                                start = false
                            ).action()
                        }
                    }
                },
                onClickPlayAll = {
                    scope.launch {
                        PlayerAction.UpdateList(
                            ids = songs.itemList.map { it.playbackId },
                            start = true
                        ).action()
                    }
                }
            )
        }
    }
}
