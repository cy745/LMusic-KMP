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

package com.lalilu.lfont.preview

import androidx.compose.ui.text.font.FontFamily

/**
 * Kotlin/Native 桌面端（mingwX64）：与 iOS / Web 一致返回 null，回退默认字体。
 *
 * 压缩字体（ttf/otf/woff2）在 native 上要接入需要额外的解码与注册路径；
 * 目前 Windows 端只能显示系统/打包字体。
 */
actual fun loadFontFamily(fileName: String): FontFamily? = null
