@file:OptIn(ExperimentalWasmDsl::class)

import com.lalilu.gradle.setupKoin
import com.lalilu.gradle.setupMultiplatform
import com.lalilu.gradle.setupPublish
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.vanniktech.pulish)
    alias(libs.plugins.dokka)
    alias(libs.plugins.ksp)
    alias(libs.plugins.ktorfit)
}

group = "com.lalilu.lmedia"
version = "1.0.0"
extra.set("artifactId", "coil")

ktorfit {
    compilerPluginVersion.set(libs.versions.ktorfit.compiler.get())
}

kotlin {
    setupMultiplatform()
    setupKoin()

    sourceSets {
        jvmTest.dependencies {
            implementation(kotlin("test"))
        }
        commonMain.dependencies {
            api(project(":component"))
            // native 目标的 compose.ui klib 不带 ui-graphics 传递依赖
            api(libs.compose.ui.graphics)
            api(project(":lmedia:lmedia-core"))
        }
    }
}

setupPublish()
