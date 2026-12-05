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

package com.lalilu.lmedia.net

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Kotlin/Native 桌面端（mingwX64）的网络门控。
 *
 * `konnection` 只发布 android / ios / jvm 三个变体，Windows 原生端拿不到。
 * 这里退化为恒定的 [NetworkType.UNKNOWN]：
 * 按门控规则，UNKNOWN 意味着**暂停后台传输**（宁可等一次网络类型变化，也不在可能计费的网络上跑整库补全）。
 * 用户想立即继续时走 UI 的「手动继续」（见 `WebDavSource.allowMeteredTransfer()`）。
 *
 * 后续若要精确，需要接 Windows 的 `NetworkInformation` / `INetworkListManager`（cinterop）。
 */
actual fun observePlatformNetworkType(): Flow<NetworkType> = flowOf(NetworkType.UNKNOWN)
