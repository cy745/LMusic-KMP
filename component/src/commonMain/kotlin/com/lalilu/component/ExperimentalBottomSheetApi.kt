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

package com.lalilu.component

/**
 * 标记仍在校准中的 BottomSheet API。
 *
 * 这两个文件是从 Material 2 拷进来的（M3 没有对应的 ModalBottomSheetLayout），
 * 原本借用 `androidx.compose.material.ExperimentalMaterialApi` 当标记。
 * 为了不再依赖 Material 2（Kotlin/Native 桌面端没有 M2 产物），改用本地注解。
 */
@RequiresOptIn(
    message = "BottomSheet 的 API 仍在调整，升级时可能发生破坏性变更",
    level = RequiresOptIn.Level.WARNING
)
@Retention(AnnotationRetention.BINARY)
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.TYPEALIAS
)
annotation class ExperimentalBottomSheetApi
