package com.lalilu.lalbum.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.lalilu.RemixIcon
import com.lalilu.krouter.annotation.Destination
import com.lalilu.lalbum.lalbum.generated.resources.Res
import com.lalilu.lalbum.lalbum.generated.resources.album_screen_title
import com.lalilu.lalbum.viewmodel.AlbumsAction
import com.lalilu.lalbum.viewmodel.AlbumsVM
import com.lalilu.lmedia.dialog.SortPanelDialog
import com.lalilu.navigation.smartbar.SmartBarColors
import com.lalilu.navigation.*
import com.lalilu.navigation.smartbar.CancellableInputerBarPanel
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Destination("/pages/albums")
data class AlbumsScreen(
    private val keyword: String = ""
) : Screen,
    ScreenInfoFactory,
    ScreenActionFactory,
    ScreenBarFactory,
    ScreenViewModelFactory<AlbumsVM> {

    @Composable
    override fun vm(): AlbumsVM = koinViewModel(
        parameters = { parametersOf(keyword) }
    )

    @Composable
    override fun provideScreenInfo(): ScreenInfo = remember {
        ScreenInfo(
            title = { stringResource(Res.string.album_screen_title) },
            icon = RemixIcon.Others.bookShelfLine
        )
    }

    @Composable
    override fun provideScreenActions(): List<ScreenAction> {
        val vm = vm()
        val state by vm.state

        return remember {
            val toggleTitleAction = ScreenAction.Static(
                title = { if (state.showText) "隐藏专辑名" else "显示专辑名" },
                color = { SmartBarColors.ToggleTitle },
                icon = { if (state.showText) RemixIcon.Editor.text else RemixIcon.Editor.formatClear },
                onAction = { vm.intent(AlbumsAction.ToggleShowText) }
            )
            val sortAction = ScreenAction.Static(
                title = { "排序" },
                icon = { RemixIcon.Editor.sortDesc },
                color = { SmartBarColors.Sort },
                onAction = { vm.intent(AlbumsAction.ToggleSortPanel) }
            )
            val searchAction = ScreenAction.Static(
                title = { "搜索" },
                subTitle = {
                    val keyword = state.searchKeyWord
                    if (keyword.isNotBlank()) "搜索中： $keyword" else null
                },
                icon = { RemixIcon.System.search2Line },
                color = { SmartBarColors.Search },
                dotColor = {
                    if (state.searchKeyWord.isNotBlank()) Color.Red else null
                },
                onAction = { vm.intent(AlbumsAction.ToggleSearcherPanel) }
            )
            listOf(
                toggleTitleAction,
                sortAction,
                searchAction,
                toggleTitleAction.deepLink("toggle_title"),
                sortAction.deepLink("sort"),
                searchAction.deepLink("search"),
            )
        }
    }

    @Composable
    override fun Content() {
        val vm = vm()

        val state by vm.state
        val albums by vm.albums
        val sortSelection = vm.sorter.selection.collectAsState()

        SortPanelDialog(
            isVisible = { state.showSortPanel },
            onDismiss = { vm.intent(AlbumsAction.HideSortPanel) },
            supportSortActions = vm.sorter.supportedActions,
            selectedSortAction = { sortSelection.value.action },
            sortConfig = { sortSelection.value.config },
            onUpdateSortConfig = { vm.intent(AlbumsAction.UpdateSortConfig(it)) },
            onSelectSortAction = { vm.intent(AlbumsAction.SelectSortAction(it)) }
        )

        CancellableInputerBarPanel(
            isVisible = { state.showSearcherPanel },
            onDismiss = { vm.intent(AlbumsAction.HideSearcherPanel) },
            keyword = { state.searchKeyWord },
            onUpdateKeyword = { vm.intent(AlbumsAction.SearchFor(it)) }
        )

        com.lalilu.component.LibraryQueryContent(vm.albums, searching = state.searchKeyWord.isNotBlank()) {
            AlbumsScreenContent(
                searchKeyword = state.searchKeyWord,
                onClearSearch = { vm.intent(AlbumsAction.SearchFor("")) },
                albums = albums,
                showText = { state.showText },
                onClickAlbum = { album, sharedMap ->

                    AppRouter.route("/pages/albums/detail")
                        .with("albumId", album.id)
                        .with("album", album)
                        .with("sharedMap", sharedMap)
                        .push()
                }
            )
        }
    }
}
