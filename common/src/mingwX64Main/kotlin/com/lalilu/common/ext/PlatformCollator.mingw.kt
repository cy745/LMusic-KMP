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

package com.lalilu.common.ext

/**
 * Kotlin/Native 桌面端（mingwX64）的排序实现。
 *
 * 目前按 UTF-16 码位比较，**不做语言相关的排序规则**：
 * JVM 用 `java.text.Collator`、Web 用 `Intl.Collator`，中文的拼音序在这里不会生效。
 * 真要精确到平台一致的排序，需要接 Windows 的 `CompareStringEx`（cinterop）。
 *
 * 这里先保证能编译、能按稳定顺序排；对名字排序这类用途，码位序是可接受的退化。
 */
@Suppress("ACTUAL_CLASSIFIER_MUST_HAVE_THE_SAME_MEMBERS_AS_NON_RESTRICTED")
actual class PlatformCollator actual constructor(private val localeTag: String) {

    actual fun compare(s1: String, s2: String): Int = s1.compareTo(s2)
}
