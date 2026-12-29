package com.lalilu.lhome.screen.songs

import com.lalilu.lmedia.sortable.SortManager
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.lalilu.RemixIcon
import com.lalilu.common.ext.requestFor
import com.lalilu.extensions.*
import com.lalilu.krouter.annotation.Destination
import com.lalilu.lhome.viewmodel.SongsAction
import com.lalilu.lhome.viewmodel.SongsEvent
import com.lalilu.lhome.viewmodel.SongsState
import com.lalilu.lhome.viewmodel.SongsVM
import com.lalilu.lmedia.component.SongGrid
import com.lalilu.lmedia.dialog.GroupIdJumperDialog
import com.lalilu.lmedia.dialog.SortPanelDialog
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmedia.sortable.GroupId
import com.lalilu.lmedia.sortable.SortResult
import com.lalilu.lplayer.action.PlayerAction
import com.lalilu.lplayer.component.currentPlaybackId
import com.lalilu.navigation.smartbar.SmartBarColors
import com.lalilu.navigation.*
import com.lalilu.navigation.smartbar.CancellableInputerBarPanel
import com.lalilu.navigation.smartbar.CancellableScreenBarPanel
import com.lalilu.navigation.smartbar.NavigatorHeader
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import org.koin.core.qualifier.named

@Destination("/pages/songs")
data class SongsScreen(
    private val title: String? = null,
    private val mediaIds: List<String> = emptyList(),
    private val keyword: String = ""
) : Screen,
    ScreenInfoFactory,
    ScreenActionFactory,
    ScreenBarFactory,
    ScreenViewModelFactory<SongsVM> {

    @Composable
    override fun vm(): SongsVM = koinViewModel(
        parameters = { parametersOf(keyword) }
    )

    @Composable
    override fun provideScreenInfo(): ScreenInfo = remember {
        ScreenInfo(
            title = { title ?: "歌曲" },
            icon = RemixIcon.Media.music2Line
        )
    }

    @Composable
    override fun provideScreenActions(): List<ScreenAction> {
        val vm = vm()
        val state by vm.state

        return remember {
            val sortAction = ScreenAction.Static(
                title = { "排序" },
                icon = { RemixIcon.Editor.sortDesc },
                color = { SmartBarColors.Sort },
                onAction = { vm.intent(SongsAction.ToggleSortPanel) }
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
                    vm.intent(SongsAction.ToggleSearcherPanel)
                    DialogWrapper.dismiss()
                }
            )
            val locateAction = ScreenAction.Static(
                title = { "定位当前播放歌曲" },
                icon = { RemixIcon.Design.focus3Line },
                color = { SmartBarColors.Locate },
                onAction = { vm.intent(SongsAction.LocaleToPlayingItem) }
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
        val vm = vm()
        val songs by vm.songs
        val state by vm.state
        val sortSelection = vm.sorter.selection.collectAsState()

        SortPanelDialog(
            isVisible = { state.showSortPanel },
            onDismiss = { vm.intent(SongsAction.HideSortPanel) },
            supportSortActions = vm.sorter.supportedActions,
            selectedSortAction = { sortSelection.value.action },
            sortConfig = { sortSelection.value.config },
            onSelectSortAction = { vm.intent(SongsAction.SelectSortAction(it)) },
            onUpdateSortConfig = { vm.intent(SongsAction.UpdateSortConfig(it)) }
        )

        CancellableInputerBarPanel(
            isVisible = { state.showSearcherPanel },
            onDismiss = { vm.intent(SongsAction.HideSearcherPanel) },
            keyword = { state.searchKeyWord },
            onUpdateKeyword = { vm.intent(SongsAction.SearchFor(it)) }
        )

        GroupIdJumperDialog(
            isVisible = { state.showJumperDialog },
            onDismiss = { vm.intent(SongsAction.HideJumperDialog) },
            sortResult = songs,
            onSelectItem = { vm.intent(SongsAction.LocaleToGroupItem(it)) }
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
            SongsScreenContent(
                selector = vm.selector,
                state = state,
                songs = songs,
                sorter = vm.sorter,
                eventFlow = vm.eventFlow(),
                onClickGroup = { vm.intent(SongsAction.ToggleJumperDialog) },
                onClearSearch = { vm.intent(SongsAction.SearchFor("")) }
            )
        }
    }
}

@Composable
private fun SongsScreenContent(
    state: SongsState,
    songs: SortResult<LAudio>,
    sorter: SortManager? = null,
    selector: ItemSelector<LAudio>,
    eventFlow: Flow<SongsEvent>,
    onClickGroup: (GroupId) -> Unit,
    onClearSearch: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val statusBar = WindowInsets.statusBars.asPaddingValues()
    SongGrid(
        playingId = currentPlaybackId(),
        songs = songs,
        sorter = sorter,
        selector = selector,
        scrollRequests = remember(eventFlow) {
            eventFlow.filterIsInstance<SongsEvent.ScrollToItem>().map { it.key }
        },
        onClickGroup = onClickGroup,
        onPlay = { item ->
            scope.launch {
                PlayerAction.UpdateList(
                    ids = songs.itemList.map { it.playbackId },
                    id = item.playbackId,
                    start = true
                ).action()
            }
        },
        header = {
            NavigatorHeader(
                modifier = Modifier.fillMaxWidth(),
                paddingValues = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = statusBar.calculateTopPadding() + 16.dp,
                    bottom = 12.dp,
                ),
                title = "歌曲",
                subTitle = if (state.searchKeyWord.isBlank()) {
                    "共 ${songs.itemList.size} 首歌曲"
                } else {
                    "搜索: ${state.searchKeyWord} (${songs.itemList.size} 首)"
                }
            )
        },
        emptyContent = {
            SongsEmptyState(
                searching = state.searchKeyWord.isNotBlank(),
                onClearSearch = onClearSearch,
                onAddSource = { AppRouter.route("/media_source").jump() },
            )
        },
    )
}

@Composable
internal fun SongsEmptyState(
    searching: Boolean,
    onClearSearch: () -> Unit,
    onAddSource: () -> Unit,
) {
    com.lalilu.component.LibraryEmptyState(
        title = if (searching) "没有找到相关歌曲" else "还没有歌曲",
        description = if (searching) "试试其他歌名、歌手或专辑关键词" else "添加媒体源后，你的歌曲会出现在这里",
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 56.dp, bottom = 32.dp),
        actionLabel = if (searching) "清除搜索" else "添加媒体源",
        onAction = if (searching) onClearSearch else onAddSource,
    )
}
