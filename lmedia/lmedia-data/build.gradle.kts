@file:OptIn(ExperimentalWasmDsl::class)

import com.lalilu.gradle.setupMultiplatform
import com.lalilu.gradle.setupKoin
import com.lalilu.gradle.setupPublish
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.vanniktech.pulish)
    alias(libs.plugins.dokka)
    alias(libs.plugins.ksp)
}

group = "com.lalilu.lmedia"
version = "1.0.0"
extra.set("artifactId", "data")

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
            api(project(":lmedia:lmedia-domain"))
            api(project(":lmedia:lmedia-core"))
            api(libs.koin.core)
            api(libs.koin.annotations)
            api(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.io)
        }
        commonTest.dependencies {
            api(libs.kotlin.test)
            api(libs.kotlinx.coroutines.test)
        }
        androidMain.dependencies {
            api(libs.androidx.core.ktx)
            api(libs.androidx.test.ktx)
        }
    }
}

setupPublish()
