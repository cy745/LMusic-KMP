@file:OptIn(ExperimentalWasmDsl::class)

import com.lalilu.gradle.setupKoin
import com.lalilu.gradle.setupMultiplatform
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.ksp)
}

group = "com.lalilu.lhistory"
version = "1.0.0"

kotlin {
    setupMultiplatform()
    setupKoin()

    sourceSets {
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
            implementation(libs.paging.compose)
        }
        jvmTest.dependencies {
            implementation(libs.compose.ui.test)
            runtimeOnly(compose.desktop.currentOs)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
