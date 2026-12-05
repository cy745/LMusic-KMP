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

@file:Suppress("unused", "UNUSED_PARAMETER")

package androidx.room3.migration

import androidx.sqlite.SQLiteConnection

/**
 * mingwX64 上 `Migration` 的桩。
 *
 * native 桌面端没有本地数据库，迁移不会被执行；保留签名只为让 `LMusicDatabase.kt` 能编过。
 */
class Migration(
    val startVersion: Int,
    val endVersion: Int,
    val migrate: (SQLiteConnection) -> Unit = {},
)
