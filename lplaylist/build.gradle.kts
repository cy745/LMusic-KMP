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

import com.lalilu.gradle.setupKoin
import com.lalilu.gradle.setupMultiplatform

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.ksp)
}

group = "com.lalilu.lplaylist"
version = "1.0.0"

kotlin {
    setupMultiplatform()
    setupKoin()

    sourceSets {
        // sh.calvin.reorderable 没有 mingwX64 制品，只给能用它的目标继承。
        // mingwX64Main 自己给出退化实现（见 ReorderableList.mingw.kt）。
        val reorderableMain by creating {
            dependsOn(getByName("commonMain"))
        }
        reorderableMain.dependencies {
            implementation(libs.reorderable)
        }
        getByName("androidMain").dependsOn(reorderableMain)
        getByName("jvmMain").dependsOn(reorderableMain)
        getByName("webMain").dependsOn(reorderableMain)
        findByName("iosMain")?.dependsOn(reorderableMain)

        // androidx.room3 没有 mingwX64 制品。所有 Java/Apple/Web 目标共用一个源集继承它，
        // mingwX64Main 用 common 模块里的桩（见 docs/desktop-native-migration.md 第二十七节）。
        val roomTargetsMain by creating {
            dependsOn(getByName("commonMain"))
        }
        roomTargetsMain.dependencies {
            implementation(libs.room3.runtime)
        }
        getByName("androidMain").dependsOn(roomTargetsMain)
        getByName("jvmMain").dependsOn(roomTargetsMain)
        findByName("webMain")?.dependsOn(roomTargetsMain)
        findByName("iosMain")?.dependsOn(roomTargetsMain)
        commonMain.dependencies {
            // 原先经由 :common 的 api 转发拿到 Room，这里显式声明
            implementation(project(":component"))
            implementation(project(":lmedia:lmedia-core"))
            implementation(project(":lmedia:lmedia-data"))
            implementation(project(":lmedia:lmedia-ui"))
            implementation(project(":lplayer"))
            implementation(libs.remixicon.kmp)
            implementation(libs.compose.resources)
            implementation(libs.compose.preview)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
