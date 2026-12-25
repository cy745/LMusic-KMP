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

group = "com.lalilu.component"
version = "1.0.0"

kotlin {
    setupMultiplatform()
    setupKoin()

    sourceSets {
        jvmMain.get().kotlin.srcDir("src/desktopMain/kotlin")
        listOf("mingwX64Main", "macosArm64Main", "linuxX64Main").forEach {
            findByName(it)?.kotlin?.srcDir("src/desktopMain/kotlin")
        }

        val commonMain by getting {
            dependencies {
                api(project(":common"))
                api(compose.runtime)
                api(compose.foundation)
                api(compose.animation)
                // 端口发布的 com.bitsycore.compose.* klib 不带传递依赖，
                // common metadata 编译需要这里把它们显式补全（见文档第二十节）。
                api("org.jetbrains.compose.animation:animation-core:" + libs.versions.composeMultiplatform.get())
                api("org.jetbrains.compose.foundation:foundation-layout:" + libs.versions.composeMultiplatform.get())
                api("org.jetbrains.compose.runtime:runtime-saveable:" + libs.versions.composeMultiplatform.get())
                api("org.jetbrains.compose.ui:ui-text:" + libs.versions.composeMultiplatform.get())
                api("org.jetbrains.compose.ui:ui-unit:" + libs.versions.composeMultiplatform.get())
                api("org.jetbrains.compose.ui:ui-util:" + libs.versions.composeMultiplatform.get())
                api(compose.material3)
                api(libs.materialKolor)
                api(compose.ui)
                // native 目标的 compose.ui klib 不带 ui-graphics 传递依赖，
                // 会导致 common metadata 编译时 Color / Painter 解析不到
                api(libs.compose.ui.graphics)
                api(compose.preview)
                api(compose.components.resources)

                api(libs.compose.adaptive.get().toString()) {
                    // iOS 同时链接两个 window-core 时，旧版会遮蔽 BREAKPOINTS_V2。
                    exclude(group = "org.jetbrains.androidx.window", module = "window-core")
                }
                api(libs.androidx.window.core)
                api(libs.compose.ui.backhandler)

                api(libs.jbx.navigation3.ui)
                api(libs.androidx.navigation3.runtime)
                implementation("androidx.collection:collection:1.5.0")

                api(libs.bundles.jbx)
                api(libs.bundles.coil)
                // coil-compose 的传递依赖，native 侧不会自动带上
                api(libs.coil.core)
                // coil-compose 的实际入口层，端口也发布了它的 mingw 制品
                api(libs.coil.compose.core)
                api(libs.bundles.settings)
                api(libs.koin.compose)
                api(libs.koin.compose.viewmodel)
                api(libs.remixicon.kmp)
                api(libs.paging.compose)

            }
        }
        val commonTest by getting {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }
        jvmTest.dependencies {
            implementation(libs.compose.ui.test)
            runtimeOnly(compose.desktop.currentOs)
        }
        val androidMain by getting {
            dependencies {
                api(compose.preview)
                api(compose.uiTooling)
                api(libs.coil.gif)
                api(libs.sqlite.bundled)
            }
        }

        val jvmMain by getting {
            dependencies {
                api(libs.sqlite.bundled)
            }
        }

        iosMain.dependencies {
            api(libs.sqlite.bundled)
        }

        webMain.dependencies {
            api(libs.sqlite.web)
        }
    }
}
