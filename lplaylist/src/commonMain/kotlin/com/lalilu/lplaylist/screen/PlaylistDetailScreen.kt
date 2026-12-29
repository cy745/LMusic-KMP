package com.lalilu.lplaylist.screen

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.lalilu.RemixIcon
import com.lalilu.common.ext.requestFor
import com.lalilu.extensions.DialogWrapper
import com.lalilu.krouter.annotation.Destination
import com.lalilu.lmedia.dialog.GroupIdJumperDialog
import com.lalilu.lmedia.dialog.SortPanelDialog
import com.lalilu.lmedia.sortable.SortRuleNormal
import com.lalilu.lplaylist.lplaylist.generated.resources.Res
import com.lalilu.lplaylist.lplaylist.generated.resources.playlist_screen_detail
import com.lalilu.lplaylist.repository.PlaylistRepository
import com.lalilu.lplaylist.viewmodel.PlaylistDetailAction
import com.lalilu.lplaylist.viewmodel.PlaylistDetailVM
import com.lalilu.navigation.smartbar.SmartBarColors
import com.lalilu.navigation.*
import com.lalilu.navigation.smartbar.CancellableInputerBarPanel
import com.lalilu.navigation.smartbar.CancellableScreenBarPanel
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import org.koin.core.qualifier.named

@Destination("/pages/playlist/detail")
data class PlaylistDetailScreen(
    val playlistId: String
) : Screen, ScreenInfoFactory, ScreenActionFactory, ScreenBarFactory {
    override val key: String = "${super.key}:$playlistId"

    override fun provideScreenCover() = screenCoverFrom<PlaylistRepository> { repository ->
        repository.getPlaylistsFlow().map { lists ->
            lists.find { it.id == playlistId }?.coverUri?.takeIf { it.isNotBlank() }
        }
    }

    @Composable
    override fun provideScreenInfo(): ScreenInfo = remember {
        ScreenInfo(
            title = { stringResource(Res.string.playlist_screen_detail) },
            icon = RemixIcon.Media.playListLine
        )
    }

    @Composable
    override fun provideScreenActions(): List<ScreenAction> {
        val vm = koinViewModel<PlaylistDetailVM>()
        val state by vm.state

        return remember {
            val sortAction = ScreenAction.Static(
                title = { "排序" },
                icon = { RemixIcon.Editor.sortDesc },
                color = { SmartBarColors.Sort },
                onAction = { vm.intent(PlaylistDetailAction.ToggleSortPanel) }
            )
            val selectAction = ScreenAction.Static(
                title = { "选择" },
                icon = { RemixIcon.Design.editBoxLine },
                color = { SmartBarColors.Select },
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
                color = { SmartBarColors.Search },
                dotColor = {
                    val keyword = state.searchKeyWord
                    if (keyword.isNotBlank()) Color.Red else null
                },
                onAction = {
                    vm.intent(PlaylistDetailAction.ToggleSearcherPanel)
                    DialogWrapper.dismiss()
                }
            )
            val locateAction = ScreenAction.Static(
                title = { "定位当前播放歌曲" },
                icon = { RemixIcon.Design.focus3Line },
                color = { SmartBarColors.Locate },
                onAction = { vm.intent(PlaylistDetailAction.LocaleToPlayingItem) }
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
        val vm = koinViewModel<PlaylistDetailVM>(parameters = { parametersOf(playlistId) })

        val state by vm.state
        val songs by vm.songs
        val playlist by vm.playlist
        val sortSelection = vm.sorter.selection.collectAsState()

        SortPanelDialog(
            isVisible = { state.showSortPanel },
            onDismiss = { vm.intent(PlaylistDetailAction.HideSortPanel) },
            supportSortActions = vm.sorter.supportedActions,
            selectedSortAction = { sortSelection.value.action },
            sortConfig = { sortSelection.value.config },
            onUpdateSortConfig = { vm.intent(PlaylistDetailAction.UpdateSortConfig(it)) },
            onSelectSortAction = { vm.intent(PlaylistDetailAction.SelectSortAction(it)) }
        )

        GroupIdJumperDialog(
            isVisible = { state.showJumperDialog },
            onDismiss = { vm.intent(PlaylistDetailAction.HideJumperDialog) },
            sortResult = songs,
            onSelectItem = { vm.intent(PlaylistDetailAction.LocaleToGroupItem(it)) }
        )

        CancellableInputerBarPanel(
            isVisible = { state.showSearcherPanel },
            onDismiss = { vm.intent(PlaylistDetailAction.HideSearcherPanel) },
            keyword = { state.searchKeyWord },
            onUpdateKeyword = { vm.intent(PlaylistDetailAction.SearchFor(it)) }
        )

        CancellableScreenBarPanel(
            isVisible = { vm.selector.isSelecting.value },
            onDismiss = { vm.selector.isSelecting.value = false },
            screenActions = listOfNotNull(
                ScreenAction.Static(
                    title = { "全选" },
                    color = { SmartBarColors.SelectAll },
                    icon = { RemixIcon.System.checkboxMultipleLine },
                    onAction = { vm.selector.selectAll(songs.itemList) }
                ),
                ScreenAction.Static(
                    title = { "取消全选" },
                    icon = { RemixIcon.System.checkboxMultipleBlankLine },
                    color = { SmartBarColors.DeselectAll },
                    onAction = { vm.selector.clear() }
                ),
                ScreenAction.Static(
                    title = { "删除" },
                    icon = { RemixIcon.System.deleteBinLine },
                    longClick = { true },
                    color = { MaterialTheme.colorScheme.error },
                    onAction = {
                        val ids = vm.selector.selected().map { it.playbackId }
                        vm.intent(PlaylistDetailAction.RemoveItems(ids))
                    }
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
        )

        com.lalilu.component.LibraryQueryContent(vm.songs, searching = state.searchKeyWord.isNotBlank()) {
            PlaylistDetailScreenContent(
                searchKeyword = state.searchKeyWord,
                onClearSearch = { vm.intent(PlaylistDetailAction.SearchFor("")) },
                songs = songs,
                playlist = playlist,
                enableDraggable = sortSelection.value.action is SortRuleNormal,
                keys = { vm.recorder.list().filterNotNull() },
                recorder = { vm.recorder },
                eventFlow = vm.eventFlow(),
                selector = { vm.selector },
                onClickGroup = { vm.intent(PlaylistDetailAction.ToggleJumperDialog) },
                onUpdatePlaylist = { vm.intent(PlaylistDetailAction.UpdatePlaylist(it)) }
            )
        }
    }
}
