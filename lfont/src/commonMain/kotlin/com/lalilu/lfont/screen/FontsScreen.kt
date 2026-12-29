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

package com.lalilu.lfont.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import co.touchlab.kermit.Logger
import com.lalilu.component.scrollbar.ScrollbarLazyColumn
import com.lalilu.RemixIcon
import com.lalilu.extensions.PassThroughHelper
import com.lalilu.krouter.annotation.Destination
import com.lalilu.lfont.component.FontItemCard
import com.lalilu.lfont.entity.FontItem
import com.lalilu.lfont.viewmodel.FontsScreenVM
import com.lalilu.navigation.smartbar.SmartBarColors
import com.lalilu.navigation.AppRouter
import com.lalilu.navigation.ScreenAction
import com.lalilu.navigation.ScreenActionFactory
import com.lalilu.navigation.Screen
import com.lalilu.navigation.ScreenBarFactory
import com.lalilu.navigation.ScreenInfo
import com.lalilu.navigation.ScreenInfoFactory
import com.lalilu.navigation.deepLink
import com.lalilu.navigation.smartbar.CancellableScreenBarPanel
import com.lalilu.navigation.smartbar.NavigatorHeader
import com.lalilu.extensions.ItemSelector
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.openFilePicker
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.readBytes
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

/**
 * 自定义字体管理页入口。
 *
 * 路由：`/settings/fonts`（KRouter）
 */
@Destination("/settings/fonts")
data object FontsScreen : Screen, ScreenInfoFactory, ScreenActionFactory, ScreenBarFactory {

    @Composable
    override fun provideScreenInfo(): ScreenInfo = remember {
        ScreenInfo(
            title = { "自定义字体" },
            icon = RemixIcon.Editor.fontSize
        )
    }

    @Composable
    override fun provideScreenActions(): List<ScreenAction> {
        val vm = koinViewModel<FontsScreenVM>()
        val scope = rememberCoroutineScope()

        return remember {
            val importAction = ScreenAction.Static(
                title = { "导入" },
                icon = { RemixIcon.System.addLine },
                color = { SmartBarColors.Select },
                onAction = {
                    scope.launch {
                        val file = FileKit.openFilePicker(
                            type = FileKitType.File("ttf", "otf", "woff2")
                        ) ?: return@launch

                        try {
                            vm.fontManager.importFont(file.readBytes(), file.name)
                        } catch (e: Exception) {
                            Logger.e(
                                tag = "FontsScreen",
                                messageString = "导入字体失败: ${file.name}",
                                throwable = e
                            )
                        }
                    }
                }
            )
            val selectAction = ScreenAction.Static(
                title = { "选择" },
                icon = { RemixIcon.Design.editBoxLine },
                color = { SmartBarColors.Select },
                onAction = { vm.selector.isSelecting.value = true }
            )
            listOf(
                importAction,
                selectAction,
                importAction.deepLink("import"),
                selectAction.deepLink("select"),
            )
        }
    }

    @Composable
    override fun Content() {
        val vm = koinViewModel<FontsScreenVM>()
        val state by vm.fontManager.state.collectAsState()

        CancellableScreenBarPanel(
            isVisible = { vm.selector.isSelecting.value },
            onDismiss = { vm.selector.isSelecting.value = false },
            screenActions = listOfNotNull(
                ScreenAction.Static(
                    title = { "全选" },
                    icon = { RemixIcon.System.checkboxMultipleLine },
                    color = { SmartBarColors.SelectAll },
                    onAction = { vm.selector.selectAll(state.fonts) }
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
                    onAction = { vm.deleteSelected() }
                )
            )
        )

        FontsScreenContent(
            fonts = state.fonts,
            selector = vm.selector
        )
    }
}

@Composable
private fun FontsScreenContent(
    fonts: List<FontItem>,
    selector: ItemSelector<FontItem>,
) {
    val statusBar = WindowInsets.statusBars.asPaddingValues()
    val navigationBar = WindowInsets.navigationBars.asPaddingValues()
    val smartBarHeight = PassThroughHelper.getValue(
        key = "SmartBarHeight",
        default = { navigationBar.calculateBottomPadding() }
    )

    ScrollbarLazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        contentPadding = PaddingValues(
            top = statusBar.calculateTopPadding() + 16.dp,
            bottom = smartBarHeight() + 16.dp
        )
    ) {
        item(key = "fonts_header") {
            NavigatorHeader(
                modifier = Modifier.fillMaxWidth(),
                title = "自定义字体",
                subTitle = "管理全局界面与歌词字体"
            )
        }

        if (fonts.isEmpty()) {
            item(key = "fonts_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp, vertical = 48.dp)
                ) {
                    Text(
                        text = "暂无字体，点击底部「导入」选择本地字体文件",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                    )
                }
            }
        } else {
            items(
                items = fonts,
                key = { it.id }
            ) { item ->
                FontItemCard(
                    item = item,
                    modifier = Modifier.animateItem(),
                    isSelecting = { selector.isSelecting.value },
                    isSelected = { selector.isSelected(item) },
                    onEnterSelect = { selector.onSelect(item) },
                    onSelect = { selector.onSelect(item) },
                    onNavigate = {
                        AppRouter.route("/settings/fonts/detail")
                            .with("fileName", item.fileName)
                            .jump()
                    }
                )
            }
        }
    }
}
