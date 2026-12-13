/*
 * Copyright (c) 2026 lalilu. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.lalilu.lmusic.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavBackStack
import com.lalilu.component.AppContextMenu
import com.lalilu.component.ContextMenuAction
import com.lalilu.component.ContextMenuRequest
import com.lalilu.RemixIcon
import com.lalilu.WindowWrapper
import com.lalilu.atLeastMedium
import com.lalilu.common.kv.KVContext
import com.lalilu.component.scrollbar.ScrollbarBox
import com.lalilu.extensions.PassThroughHelper
import com.lalilu.lhome.screen.HomeScreen
import com.lalilu.navigation.*
import org.jetbrains.compose.resources.vectorResource

@Composable
internal fun NavSideApplier(
    backStack: NavBackStack<Screen>,
    modifier: Modifier = Modifier,
    sidebarModifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Row(modifier.fillMaxSize()) {
        AnimatedVisibility(currentWindowAdaptiveInfo().windowSizeClass.atLeastMedium()) {
            val store = remember { KVContext.obtainStatic("SidebarLayout", SidebarLayout.defaults()) }
            val navigationBar = WindowInsets.navigationBars.asPaddingValues()
            val bottomBar = PassThroughHelper.getValue("SmartBarHeight", default = { navigationBar.calculateBottomPadding() })
            NavSidebar(
                layout = store.value,
                onEdit = { store.value = it },
                visits = backStack.toList(),
                activate = backStack::returnToVisit,
                close = backStack::closeVisit,
                open = backStack::openPin,
                modifier = sidebarModifier.width(240.dp).fillMaxHeight()
                    .background(MaterialTheme.colorScheme.background)
                    .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.1f))
                    .statusBarsPadding().padding(top = 8.dp, bottom = bottomBar() + 8.dp),
            )
        }
        WindowWrapper(modifier = Modifier.weight(1f).fillMaxWidth()) { content() }
    }
}

@Composable
internal fun NavSidebar(
    layout: SidebarLayout,
    onEdit: (SidebarLayout) -> Unit,
    visits: List<Screen>,
    activate: (Int, Screen) -> Unit,
    close: (Int, Screen) -> Unit,
    open: (SidebarPin) -> Unit,
    modifier: Modifier = Modifier,
    resolve: (SidebarRoute) -> Screen? = { it.open() },
) {
    val list = rememberLazyListState()
    val density = LocalDensity.current
    val state = remember(list, density) { SidebarDragState(list, density) }
    val gridTarget by remember(state) { derivedStateOf { state.drag?.gridTarget } }
    val rows = sidebarItems(layout, visits, resolve, gridTarget?.group?.id)
    val currentRows by rememberUpdatedState(rows)
    val original by rememberUpdatedState(layout)
    val edit by rememberUpdatedState(onEdit)
    var renameGroup by remember { mutableStateOf<SidebarGroup?>(null) }
    var menu by remember { mutableStateOf<SidebarMenu?>(null) }
    val currentRoute = remember(visits.lastOrNull()) { visits.lastOrNull()?.sidebarRoute() }
    val currentPageIsPinned = currentRoute != null && rows.any { row ->
        row is SidebarItem.Pin && row.pin.route == currentRoute ||
            row is SidebarItem.Grid && row.tiles.any { it.pin.route == currentRoute }
    }
    fun selection(row: SidebarItem?) = when {
        row is SidebarItem.Pin && row.pin.route == currentRoute -> SidebarSelection.Primary
        row is SidebarItem.Visit && row.index == visits.lastIndex ->
            if (currentPageIsPinned) SidebarSelection.Subdued else SidebarSelection.Primary
        else -> SidebarSelection.None
    }
    val sourceKey by remember(state) { derivedStateOf { state.drag?.item?.key } }
    val targetGroup by remember(state) { derivedStateOf {
        (state.drag?.marker?.drop as? SidebarDrop.Inside)?.group?.id
    } }
    val destination = state.landing?.let { landing -> rows.cell(landing.targetKey) }
    val edge = with(LocalDensity.current) { 28.dp.toPx() }
    val speed by remember(state, edge) { derivedStateOf {
        val p = state.drag?.position ?: return@derivedStateOf 0f
        when {
            p.x !in 0f..state.width.toFloat() || p.y !in 0f..state.height.toFloat() -> 0f
            p.y < edge && list.canScrollBackward -> -(1 - p.y / edge)
            p.y > state.height - edge && list.canScrollForward -> (p.y - state.height + edge) / edge
            else -> 0f
        }
    } }
    // Keep one frame loop while the pointer moves within the edge zone.
    LaunchedEffect(state, edge, speed != 0f) {
        if (speed == 0f) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (true) {
            val now = withFrameMillis { it }
            if (list.scrollBy(speed * edge * (now - last).coerceAtMost(32) / 70f) == 0f) break
            state.move(state.drag?.position ?: break, currentRows, original)
            last = now
        }
    }

    fun showMenu(row: SidebarItem, touch: Boolean) {
        val bounds = state.bounds(row) ?: return
        menu = SidebarMenu(row.key, bounds.center, touch)
    }

    val gestures = Modifier.sidebarGestures(
        state, rows = { currentRows },
        move = { state.move(it, currentRows, original) },
        menu = { row, point, type -> menu = SidebarMenu(row.key, point.round(), touchTargets = type != PointerType.Mouse) },
        finish = { drag ->
            if (currentRows.cell(drag.item.key) != null) {
                val updated = drag.applyTo(original)
                val moved = updated != original
                val target = if (moved) drag.pin?.key ?: drag.item.key else drag.item.key
                val origin = state.bounds(drag.item)
                if (moved || drag.item !is SidebarItem.Visit && origin != null) {
                    state.landing = SidebarLanding(drag, target, origin)
                }
                if (moved) {
                    // A moved first visible key must not pull the viewport along with it.
                    list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
                    edit(updated)
                }
            }
        },
    )
    Box(modifier.clipToBounds().onSizeChanged { state.width = it.width; state.height = it.height }) {
        ScrollbarBox(list, Modifier.fillMaxSize()) { viewport ->
            LazyColumn(state = list, modifier = viewport.then(gestures).testTag("sidebar-list")) {
                itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
                    val isSource = row.key == sourceKey
                    // The floating cell owns this row until its decoration has faded.
                    val item = if (row.key == destination?.key) Modifier.alpha(0f) else Modifier.animateItem(
                        placementSpec = tween(SidebarMoveMillis, easing = SidebarTravel)
                    )
                    val accessibleMenu = Modifier.semantics {
                        onLongClick("更多操作") {
                            showMenu(row, true)
                            true
                        }
                    }
                    when (row) {
                        SidebarItem.Divider -> Box(
                            item.fillMaxWidth().height(34.dp).testTag("sidebar-divider"),
                            contentAlignment = Alignment.Center,
                        ) {
                            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        is SidebarItem.Gap -> Spacer(item.fillMaxWidth().height(4.dp).testTag("sidebar-${row.key}"))
                        is SidebarItem.Space -> {
                            val used = rows.take(index).fold(0.dp) { total, entry ->
                                total + when (entry) {
                                    is SidebarItem.Gap -> 0.dp // The gap replaces the previous row's bottom padding.
                                    is SidebarItem.Grid -> with(density) {
                                        state.grid.height(entry.previewCount(gridTarget, sourceKey)).toDp()
                                    }
                                    else -> entry.cellHeight
                                }
                            }
                            val remaining = (176.dp - used).coerceAtLeast(if (row.empty) 44.dp else 0.dp)
                            Box(item.fillMaxWidth().height(remaining).testTag("sidebar-${row.key}"), Alignment.Center) {
                                if (row.empty) SidebarAddHome {
                                    edit(original.insertOutside(SidebarPin("/home", SidebarRoute("/home")), null))
                                }
                            }
                        }
                        is SidebarItem.Grid -> SidebarGrid(
                            row = row, geometry = state.grid,
                            slot = gridTarget?.takeIf { it.group.id == row.group.id }?.gridIndex,
                            sourceKey = sourceKey, landingKey = destination?.key,
                            showTooltips = menu == null && sourceKey == null && destination == null,
                            selection = ::selection, open = open, menu = { showMenu(it, true) }, modifier = item,
                        )
                        else -> {
                            val tag = if (row is SidebarItem.Visit) "visit:${row.index}" else row.key
                            SidebarCell(
                                row, selection(row), source = isSource,
                                bottomGap = if (rows.getOrNull(index + 1) is SidebarItem.Gap) 0.dp else 4.dp,
                                onMenu = { showMenu(row, false) },
                                highlighted = row is SidebarItem.Group && row.group.id == targetGroup,
                                modifier = item.then(accessibleMenu).testTag("sidebar-$tag"),
                                onClick = {
                                    when (row) {
                                        is SidebarItem.Group -> edit(original.toggleGroup(row.group.id))
                                        is SidebarItem.Pin -> open(row.pin)
                                        is SidebarItem.Visit -> activate(row.index, row.screen)
                                        else -> Unit
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
        SidebarDragOverlay(state, destination, selection(destination))
        val requested = menu
        val request = remember(requested, layout, visits) {
            if (requested == null) return@remember null
            val row = rows.cell(requested.key)
            val actions = buildList {
                when (row) {
                    is SidebarItem.Pin -> {
                        if (row.groupId != null) add(ContextMenuAction("移到分组外", RemixIcon.Document.folderTransferLine) { edit(original.insertOutside(row.pin, original.nextKey("group:${row.groupId}"))) })
                        add(ContextMenuAction("取消固定", RemixIcon.Map.unpinLine, destructive = true) { edit(original.withoutPin(row.pin.id)) })
                    }
                    is SidebarItem.Visit -> {
                        if (row.screen.sidebarRoute() != null) add(ContextMenuAction("固定到侧边栏", RemixIcon.Map.pushpinLine) {
                            row.asPin()?.let { edit(original.insertOutside(it, null)) }
                        })
                        if (row.index > 0) add(ContextMenuAction("关闭页面", RemixIcon.System.closeLine, destructive = true) { close(row.index, row.screen) })
                    }
                    is SidebarItem.Group -> {
                        add(ContextMenuAction(
                            if (row.group.grid) "切换为列表布局" else "切换为网格布局",
                            if (row.group.grid) RemixIcon.Editor.listUnordered else RemixIcon.Design.layoutGridLine,
                        ) { edit(original.toggleGrid(row.group.id)) })
                        add(ContextMenuAction("重命名分组", RemixIcon.Design.pencilLine) { renameGroup = row.group })
                        if (row.group.pins.isEmpty()) add(ContextMenuAction("删除空分组", RemixIcon.System.deleteBinLine, destructive = true) {
                            edit(original.removeEmptyGroup(row.group.id))
                        })
                    }
                    else -> Unit
                }
            }
            if (actions.isEmpty()) null else {
                ContextMenuRequest(
                    requested.anchor, actions, requested.touchTargets,
                    header = if (row is SidebarItem.Pin && row.tile) {
                        { SidebarItemDescription(row.info) }
                    } else null,
                )
            }
        }
        if (requested != null && request == null) {
            LaunchedEffect(requested) { if (menu === requested) menu = null }
        }
        AppContextMenu(request) { if (menu === requested) menu = null }
    }
    val renaming = renameGroup
    if (renaming != null) {
        var name by remember(renaming) { mutableStateOf(renaming.title) }
        fun dismiss() { renameGroup = null }
        AlertDialog(onDismissRequest = ::dismiss, title = { Text("编辑分组") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("分组名称") }) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    val title = name.trim()
                    edit(original.copy(groups = original.groups.map { if (it.id == renaming.id) it.copy(title = title) else it }))
                    dismiss()
                }) { Text("保存") }
            },
            dismissButton = {
                Row {
                    if (renaming.pins.isEmpty()) {
                        TextButton(onClick = {
                            edit(original.removeEmptyGroup(renaming.id))
                            dismiss()
                        }) { Text("删除空分组") }
                    }
                    TextButton(onClick = ::dismiss) { Text("取消") }
                }
            })
    }
}

private class SidebarMenu(val key: String, val anchor: IntOffset, val touchTargets: Boolean)

// Equal routes can be distinct stack entries; the root may also appear twice by reference.
private class VisitIdentity(val screen: Screen) {
    override fun equals(other: Any?) = other is VisitIdentity && screen === other.screen
    override fun hashCode() = screen::class.hashCode()
}

@Composable
private fun sidebarItems(
    layout: SidebarLayout, visits: List<Screen>, resolve: (SidebarRoute) -> Screen?, expandedGrid: String?,
): List<SidebarItem> = buildList {
    // Resolve Native resources in composition. Synchronous reads during lazy measurement
    // can pump a frame and re-enter layout while edge scrolling.
    @Composable fun pinRow(pin: SidebarPin, groupId: String?, gridIndex: Int? = null): SidebarItem.Pin {
        val row = key(pin.id) {
            val screen = remember(pin.route, resolve) { resolve(pin.route) }
            sidebarRowInfo(screen, pin.title, pin.artist, pin.route.path)
        }
        return SidebarItem.Pin(pin, groupId, row, gridIndex)
    }
    val entries = layout.topLevel
    for ((index, entry) in entries.withIndex()) {
        // This composition owns the cover flows, separate from the keyed LazyColumn cells.
        // Keep a group's remembered providers when an earlier entry moves or disappears.
        key(entry.key) {
            when (entry) {
                is SidebarPin -> add(pinRow(entry, null))
                is SidebarGroup -> {
                    add(SidebarItem.Group(entry))
                    if (entry.grid && (!entry.collapsed || expandedGrid == entry.id)) {
                        if (entry.pins.isNotEmpty() || expandedGrid == entry.id) {
                            add(SidebarItem.Grid(entry, entry.pins.mapIndexed { i, pin -> pinRow(pin, entry.id, i) }))
                        }
                    } else if (!entry.collapsed) entry.pins.forEach { add(pinRow(it, entry.id)) }
                }
            }
        }
        val next = entries.getOrNull(index + 1)
        if (entry is SidebarGroup || next is SidebarGroup) add(SidebarItem.Gap(entry, next))
    }
    add(SidebarItem.Space(layout.ungrouped.isEmpty() && layout.groups.all { it.pins.isEmpty() }))
    add(SidebarItem.Divider)
    val occurrences = mutableMapOf<VisitIdentity, Int>()
    val visitItems = visits.mapIndexedNotNull { index, screen ->
        if (screen.actualScreen() === HomeScreen) return@mapIndexedNotNull null
        val identity = VisitIdentity(screen)
        val occurrence = occurrences.getOrElse(identity) { 0 }
        occurrences[identity] = occurrence + 1
        key(identity, occurrence) {
            val id = remember { "visit:" + uniqueScreenKey() }
            SidebarItem.Visit(id, index, screen, sidebarRowInfo(screen, screen.sidebarTitle(), screen.sidebarArtist(), (screen as? ScreenWrapper)?.route))
        }
    }
    addAll(visitItems.asReversed())
}

@Composable
private fun sidebarRowInfo(screen: Screen?, label: String?, artist: String?, path: String?): SidebarRowInfo {
    val actual = screen?.actualScreen()
    val info = (actual as? ScreenInfoFactory)?.provideScreenInfo()
    val type = when (path) {
        "/song/detail" -> "歌曲"
        "/pages/albums/detail" -> "专辑"
        "/pages/artists/detail" -> "歌手"
        "/pages/playlist/detail" -> "歌单"
        else -> null
    }
    val title = label ?: info?.title?.invoke() ?: type ?: actual?.let { it::class.simpleName } ?: path ?: "页面"
    val subtitle = type?.let { if (artist == null) it else "$it · $artist" }
    val cover = remember(actual) { (actual as? ScreenInfoFactory)?.sidebarCover() }
    return SidebarRowInfo(title, info?.icon?.let { vectorResource(it) }, subtitle, cover)
}
