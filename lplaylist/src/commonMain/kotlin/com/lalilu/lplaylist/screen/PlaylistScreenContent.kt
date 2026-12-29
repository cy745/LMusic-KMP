package com.lalilu.lplaylist.screen

import com.lalilu.animateThemeColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.lalilu.component.scrollbar.ScrollbarLazyColumn
import com.lalilu.RemixIcon
import com.lalilu.lplaylist.component.PlaylistCard
import com.lalilu.lplaylist.entity.LPlaylist
import com.lalilu.lplaylist.lplaylist.generated.resources.Res
import com.lalilu.lplaylist.lplaylist.generated.resources.playlist_screen_title
import com.lalilu.navigation.AppRouter
import com.lalilu.navigation.smartbar.NavigatorHeader
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import com.lalilu.lplaylist.reorder.ReorderableRow
import com.lalilu.lplaylist.reorder.rememberReorderableListState

@Composable
internal fun PlaylistScreenContent(
    modifier: Modifier = Modifier,
    isSearching: () -> Boolean = { true },
    onStartSearch: () -> Unit = {},
    searchKeyword: String = "",
    onClearSearch: () -> Unit = {},
    isSelecting: () -> Boolean = { true },
    isSelected: (LPlaylist) -> Boolean = { false },
    playlists: () -> List<LPlaylist> = { emptyList() },
    onUpdatePlaylist: (List<LPlaylist>) -> Unit = {},
    onClickPlaylist: (LPlaylist) -> Unit = {},
    onLongClickPlaylist: (LPlaylist) -> Unit = {}
) {
    val listState: LazyListState = rememberLazyListState()
    val playlistState = remember(playlists()) {
        playlists().toMutableStateList()
    }

    val reorderableState = rememberReorderableListState(
        lazyListState = listState
    ) { fromKey, toKey ->
        playlistState.toMutableList().apply {
            val toIndex = indexOfFirst { it.id == toKey }
            val fromIndex = indexOfFirst { it.id == fromKey }
            if (toIndex < 0 || fromIndex < 0) return@rememberReorderableListState

            add(toIndex, removeAt(fromIndex))
            playlistState.clear()
            playlistState.addAll(this)
        }
    }

    ScrollbarLazyColumn(
        modifier = modifier.fillMaxSize(),
        state = listState,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "HEADER") {
            NavigatorHeader(
                modifier = Modifier.statusBarsPadding(),
                title = stringResource(Res.string.playlist_screen_title),
                subTitle = if (searchKeyword.isNotBlank()) "搜索：$searchKeyword" else if (playlistState.isEmpty()) "共 0 个歌单" else "长按后拖拽调整歌单显示顺序",
                rowExtraSpace = 8.dp,
                extraContent = rowExtra@{
                    TextButton(
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = animateThemeColor(MaterialTheme.colorScheme.primaryContainer).value,
                            contentColor = animateThemeColor(MaterialTheme.colorScheme.onPrimaryContainer).value,
                        ),
                        onClick = {
                            AppRouter.route("/pages/playlist/edit")
                                .push()
                        }
                    ) {
                        Icon(
                            modifier = Modifier.size(16.dp),
                            imageVector = vectorResource(RemixIcon.System.addLargeFill),
                            contentDescription = "新建歌单",
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(text = "新建歌单")
                    }

                    Box {
                        IconButton(onClick = onStartSearch) {
                            Icon(
                                imageVector = vectorResource(RemixIcon.System.search2Line),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }

                        this@rowExtra.AnimatedVisibility(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .offset(8.dp, 8.dp),
                            enter = fadeIn(),
                            exit = fadeOut(),
                            visible = isSearching()
                        ) {
                            Spacer(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(color = Color.Red)
                                    .size(8.dp)
                            )
                        }
                    }
                }
            )
        }

        if (playlistState.isEmpty()) {
            item(key = "EMPTY") {
                com.lalilu.component.LibraryEmptyState(
                    title = if (searchKeyword.isBlank()) "还没有歌单" else "没有找到相关歌单",
                    description = if (searchKeyword.isBlank()) "新建歌单，把喜欢的歌曲整理在一起" else "试试其他歌单名称或清除搜索",
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 48.dp, bottom = 32.dp),
                    actionLabel = if (searchKeyword.isBlank()) "新建歌单" else "清除搜索",
                    onAction = { if (searchKeyword.isBlank()) AppRouter.route("/pages/playlist/edit").push() else onClearSearch() },
                )
            }
        }

        items(
            items = playlistState,
            key = { it.id },
            contentType = { LPlaylist::class }
        ) { playlist ->
            ReorderableRow(
                state = reorderableState,
                key = playlist.id
            ) { isDragging ->
                PlaylistCard(
                    playlist = playlist,
                    draggingModifier = Modifier.dragHandle(
                        onDragStopped = { onUpdatePlaylist(playlistState) }
                    ),
                    isDragging = { isDragging },
                    isSelected = { isSelected(playlist) },
                    isSelecting = isSelecting,
                    onClick = onClickPlaylist,
                    onLongClick = onLongClickPlaylist
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PlaylistScreenContentPreview() {
    MaterialTheme {
        PlaylistScreenContent(
            playlists = {
                buildList<LPlaylist> {
                    repeat(10) {
                        add(
                            LPlaylist(
                                id = "$it",
                                title = "Playlist $it",
                                subTitle = "Subtitle $it",
                                coverUri = "",
                                mediaIds = listOf("", "")
                            )
                        )
                    }
                }
            }
        )
    }
}