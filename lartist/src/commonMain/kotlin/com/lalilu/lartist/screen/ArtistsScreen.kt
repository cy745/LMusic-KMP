package com.lalilu.lartist.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.lalilu.RemixIcon
import com.lalilu.krouter.annotation.Destination
import com.lalilu.lartist.lartist.generated.resources.Res
import com.lalilu.lartist.lartist.generated.resources.artist_screen_title
import com.lalilu.lartist.viewmodel.ArtistsAction
import com.lalilu.lartist.viewmodel.ArtistsVM
import com.lalilu.lmedia.dialog.SortPanelDialog
import com.lalilu.navigation.smartbar.SmartBarColors
import com.lalilu.navigation.*
import com.lalilu.navigation.smartbar.CancellableInputerBarPanel
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Destination("/pages/artists")
data class ArtistsScreen(
    private val keyword: String = ""
) : Screen,
    ScreenInfoFactory,
    ScreenActionFactory,
    ScreenBarFactory,
    ScreenViewModelFactory<ArtistsVM> {

    @Composable
    override fun vm(): ArtistsVM = koinViewModel(
        parameters = { parametersOf(keyword) }
    )

    @Composable
    override fun provideScreenInfo(): ScreenInfo = remember {
        ScreenInfo(
            title = { stringResource(Res.string.artist_screen_title) },
            icon = RemixIcon.UserAndFaces.groupLine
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
                onAction = { vm.intent(ArtistsAction.ToggleSortPanel) }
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
                onAction = { vm.intent(ArtistsAction.ToggleSearcherPanel) }
            )
            listOf(
                sortAction,
                searchAction,
                sortAction.deepLink("sort"),
                searchAction.deepLink("search"),
            )
        }
    }

    @Composable
    override fun Content() {
        val vm = vm()

        val state by vm.state
        val artists by vm.artists
        val sortSelection = vm.sorter.selection.collectAsState()

        SortPanelDialog(
            isVisible = { state.showSortPanel },
            onDismiss = { vm.intent(ArtistsAction.HideSortPanel) },
            supportSortActions = vm.sorter.supportedActions,
            selectedSortAction = { sortSelection.value.action },
            sortConfig = { sortSelection.value.config },
            onUpdateSortConfig = { vm.intent(ArtistsAction.UpdateSortConfig(it)) },
            onSelectSortAction = { vm.intent(ArtistsAction.SelectSortAction(it)) }
        )

        CancellableInputerBarPanel(
            isVisible = { state.showSearcherPanel },
            onDismiss = { vm.intent(ArtistsAction.HideSearcherPanel) },
            keyword = { state.searchKeyWord },
            onUpdateKeyword = { vm.intent(ArtistsAction.SearchFor(it)) }
        )

        com.lalilu.component.LibraryQueryContent(vm.artists, searching = state.searchKeyWord.isNotBlank()) {
            ArtistsScreenContent(
                searchKeyword = state.searchKeyWord,
                onClearSearch = { vm.intent(ArtistsAction.SearchFor("")) },
                artists = artists,
                onClickArtist = { artist, sharedMap ->

                    AppRouter.route("/pages/artists/detail")
                        .with("artistId", artist.id)
                        .with("artist", artist)
                        .with("sharedMap", sharedMap)
                        .push()
                }
            )
        }
    }
}
