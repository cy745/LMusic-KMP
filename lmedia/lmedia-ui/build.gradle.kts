@file:OptIn(ExperimentalWasmDsl::class)

import com.lalilu.gradle.setupMultiplatform
import com.lalilu.gradle.setupKoin
import com.lalilu.gradle.setupPublish
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.vanniktech.pulish)
    alias(libs.plugins.dokka)
    alias(libs.plugins.ksp)
    alias(libs.plugins.ktorfit)
}

group = "com.lalilu.lmedia"
version = "1.0.0"
extra.set("artifactId", "ui")

ktorfit {
    compilerPluginVersion.set(libs.versions.ktorfit.compiler.get())
}

kotlin {
    setupMultiplatform()
    setupKoin()

    sourceSets {
        commonMain.dependencies {
            api(libs.compose.resources)
            // native 目标的 compose.ui klib 不带 ui-graphics 传递依赖
            api(libs.compose.ui.graphics)
            api(project(":component"))
            api(project(":lmedia:lmedia-core"))
            api(project(":lmedia:lmedia-server"))
            api(project(":lmedia:lmedia-client"))
            api(libs.koin.core)
            api(libs.koin.annotations)
            api(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.io)
            api(libs.filekit.core)
            api(libs.filekit.dialogs)
            api(libs.bundles.settings)
            api(kotlincrypto.hash.md)
        }
        // 目录选择器只在 android / jvm 的源集里用（各自已有平台实现），
        // filekit-dialogs-compose 没有 mingwX64 变体，放 commonMain 会堵住 native。
        androidMain.dependencies {
            api(libs.filekit.dialogs.compose)
        }
        jvmMain.dependencies {
            api(libs.filekit.dialogs.compose)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        // 二维码只在 iOS 的沙盒文件源界面用到；它没有 mingwX64 变体，
        // 放在 commonMain 会把 native desktop 目标一起堵死。
        iosMain.dependencies {
            implementation(libs.qrcode.kotlin)
        }
        jvmTest.dependencies {
            implementation(libs.compose.ui.test)
            runtimeOnly(compose.desktop.currentOs)
        }
    }
}

setupPublish()
