@file:OptIn(ExperimentalWasmDsl::class)

import com.lalilu.gradle.setupKoin
import com.lalilu.gradle.stageWindowsTaglibRuntime
import com.lalilu.gradle.setupMultiplatform
import com.lalilu.gradle.setupPublish
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeCompilation
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest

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

    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>()
        .matching { it.name in setOf("macosArm64", "linuxX64") }.configureEach {
            binaries.all { linkerOpts("-L" + rootDir.resolve("build/native/lib")) }
            compilations.getByName("main").cinterops.create("taglib") {
                val root = file("src/nativeInterop/taglib")
                definitionFile.set(root.resolve("Taglib.def"))
                includeDirs(root.resolve("include/taglib"))
            }
        }

    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>()
        .matching { it.name == "mingwX64" }.configureEach {
            stageWindowsTaglibRuntime(this)
            compilations.getByName("main").cinterops.create("taglib") {
                val root = file("src/nativeInterop/taglib")
                definitionFile.set(root.resolve("mingwX64/Taglib.def"))
                includeDirs(root.resolve("include/taglib"), root.resolve("mingwX64/include"))
                dependencyFiles = files()
                tasks.named(interopProcessingTaskName) {
                    inputs.files(root.resolve("include/taglib/tag_c.h"), root.resolve("mingwX64/include/lmusic_taglib_windows.h"), root.resolve("mingwX64/lib/tag_c.lib"))
                }
            }
        }

    sourceSets {
        val nonWebMain by creating {
            dependsOn(commonMain.get())
        }
        val androidAndDesktop by creating {
            dependsOn(nonWebMain)
        }
        nativeMain.get().dependsOn(nonWebMain)
        jvmMain.get().kotlin.srcDir("src/desktopFilesMain/kotlin")
        listOf("mingwX64Main", "macosArm64Main", "linuxX64Main").forEach {
            findByName(it)?.kotlin?.srcDir("src/desktopFilesMain/kotlin")
        }

        commonMain.dependencies {
            implementation(libs.konnection)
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
        // Konnection has no Wasm variant. The Web gate supplies its own implementation.
        configurations.named(wasmJsMain.get().implementationConfigurationName) {
            exclude(group = "dev.tmapps", module = "konnection")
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

// Keep generated music fixtures in Gradle's writable per-task temporary directory.
tasks.withType<KotlinNativeTest>().matching { it.name == "mingwX64Test" }.configureEach {
    environment("TMP", temporaryDir.absolutePath)
}

// KGP's metadata jar visits the shared cinterop output when both tasks are scheduled.
tasks.matching { it.name == "mingwX64MetadataElements" }.configureEach {
    mustRunAfter(tasks.matching { it.name == "commonizeCInterop" })
}
