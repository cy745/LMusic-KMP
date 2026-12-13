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

package com.lalilu.navigation

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.jetbrains.compose.resources.DrawableResource
import org.koin.mp.KoinPlatform

/**
 * 数据类用于表示屏幕的基本信息。
 *
 * @property title 屏幕标题，通过可组合函数提供动态标题内容。
 * @property icon 屏幕图标，可选参数，默认为 null。
 */
data class ScreenInfo(
    val title: @Composable () -> String,
    val icon: DrawableResource? = null
)

/**
 * 接口定义了提供屏幕信息的工厂方法。
 */
interface ScreenInfoFactory {
    /** 按需订阅页面的主封面，返回 Coil 可识别的数据。未提供数据流或发出 null 时沿用页面图标。 */
    fun provideScreenCover(): Flow<Any?>? = null

    fun isTabScreen(): Boolean = false

    /**
     * 提供屏幕信息的可组合函数。
     *
     * @return 返回包含屏幕标题和图标的 [ScreenInfo] 对象。
     */
    @Composable
    fun provideScreenInfo(): ScreenInfo
}

/**
 * 页面已携带媒体数据时直接使用。否则收集时才解析可选仓库，容器或注册缺失时回退到图标。
 * 仓库创建和查询异常交给展示层处理。页面自身的必需依赖不应使用此入口。
 */
inline fun <reified R : Any> screenCoverFrom(
    model: Any? = null,
    crossinline load: (R) -> Flow<Any?>,
): Flow<Any?> {
    if (model != null) return flowOf(model)
    return flow {
        val repository = KoinPlatform.getKoinOrNull()?.getOrNull<R>()
        if (repository == null) emit(null) else emitAll(load(repository))
    }
}
