@file:OptIn(ExperimentalWasmDsl::class)

import com.lalilu.gradle.setupKoin
import com.lalilu.gradle.setupMultiplatform
import com.lalilu.gradle.setupPublish
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeCompilation

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.vanniktech.pulish)
    alias(libs.plugins.dokka)
    alias(libs.plugins.ksp)
    alias(libs.plugins.osdetector)
    alias(libs.plugins.ktorfit)
}

group = "com.lalilu.lmedia"
version = "1.0.0"
extra.set("artifactId", "core")

ktorfit {
    compilerPluginVersion.set(libs.versions.ktorfit.compiler.get())
}

kotlin {
    setupMultiplatform(
        setupIosTarget = {
            forEach {
                // iOS 真机与模拟器的 TagLib 静态库是不同 Mach-O 平台（device/simulator），
                // 同架构名无法用 lipo 合并成一份 fat 库，必须按 target 选择各自变体。
                val isSimulator = it.name == "iosSimulatorArm64"
                it.compilations.getByName<KotlinNativeCompilation>("main") {
                    val musicKitWrapper by cinterops.creating
                    musicKitWrapper.apply {
                        definitionFile.set(file("src/nativeInterop/MusicKitWrapper/MusicKitWrapper.def"))
                    }

                    val taglib by cinterops.creating
                    taglib.apply {
                        definitionFile.set(
                            file(
                                if (isSimulator) "src/nativeInterop/taglib/ios-simulator/TaglibSimulator.def"
                                else "src/nativeInterop/taglib/ios-device/TaglibDevice.def"
                            )
                        )
                        headers(file("src/nativeInterop/taglib/include/taglib/tag_c.h"))
                    }
                }
            }
        }
    )
    setupKoin()

    sourceSets {
        val nonWebMain by creating {
            dependsOn(commonMain.get())
        }
        val androidAndDesktop by creating {
            dependsOn(nonWebMain)
        }
        nativeMain.get().dependsOn(nonWebMain)

        // 网络门控：konnection 只有 android / ios / jvm 变体，因此依赖与实现都放在非 Web 源集，
        // 避免把"没有 wasm 变体"的依赖带进 commonMain 打挂 Web 编译。
        val konnectionMain by creating {
            dependsOn(nonWebMain)
        }
        konnectionMain.dependencies {
            implementation(libs.konnection)
        }
        androidMain.get().dependsOn(konnectionMain)
        jvmMain.get().dependsOn(konnectionMain)
        // iOS 目标在 Windows 上会被关掉，用 findByName 兜底
        findByName("iosMain")?.dependsOn(konnectionMain)

        commonMain.dependencies {
            api(project(":lmedia:lmedia-domain"))
            api(project(":common"))
            api(libs.compose.ui)
            // 显式声明 ui-graphics：native 目标的 compose.ui klib 不带这个传递依赖，
            // 会导致 common metadata 编译时访问不到 androidx.compose.ui.graphics.painter
            api(libs.compose.ui.graphics)
            api(libs.compose.resources)
            api(libs.koin.core)
            api(libs.koin.annotations)
            api(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.io)
            api(libs.filekit.core)
            api(libs.bundles.settings)
            api(libs.ktor.server.core)
            api(libs.ktor.server.cors)
            api(libs.ktor.server.cio)
            api(libs.ktor.server.content.negotiation)
            api(libs.ktorfit)
            api(kotlincrypto.hash.md)
            api(kotlincrypto.hash.sha2)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        androidMain {
            dependsOn(androidAndDesktop)
            dependencies {
                api(libs.androidx.core.ktx)
            }
        }
        jvmMain {
            dependsOn(androidAndDesktop)
            dependencies {
                api(libs.native.lib.loader)
            }
        }
        wasmJsMain.dependencies {
            implementation(npm("taglib-wasm", "0.5.4"))
        }
    }
}

compose {
    resources {
        publicResClass = true
    }
}

setupPublish()
