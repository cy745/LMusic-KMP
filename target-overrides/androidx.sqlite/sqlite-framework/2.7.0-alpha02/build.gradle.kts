@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class)

import com.lalilu.gradle.ExtractCommonSources
import com.lalilu.gradle.enableTargetOverrides
import com.lalilu.gradle.includeUpstreamSources
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import java.lang.module.ModuleDescriptor.Version

plugins {
    alias(libs.plugins.kotlinMultiplatform) apply false
}

if (enableTargetOverrides) {
    apply(plugin = "org.jetbrains.kotlin.multiplatform")
    configure<KotlinMultiplatformExtension> {
        compilerOptions.optIn.add("kotlinx.cinterop.ExperimentalForeignApi")
        mingwX64 {
            compilations.getByName("main").cinterops.create("sqlite3") {
                definitionFile.set(file("src/nativeInterop/mingwX64/sqlite3.def"))
                // WinSQLite ships with Windows. The SDK supplies its ABI and import library.
                if (System.getProperty("os.name").startsWith("Windows")) {
                    val kits = file(System.getenv("WindowsSdkDir")
                        ?: "${System.getenv("ProgramFiles(x86)")}/Windows Kits/10")
                    val sdk = kits.resolve("Include").listFiles().orEmpty()
                        .filter { it.resolve("um/winsqlite/winsqlite3.h").isFile &&
                            kits.resolve("Lib/${it.name}/um/x64/winsqlite3.lib").isFile }
                        .maxByOrNull { Version.parse(it.name) }
                        ?: error("Install the Windows 10 or 11 SDK to build WinSQLite")
                    compilerOpts("-I${sdk.resolve("um/winsqlite")}")
                    extraOpts("-libraryPath", kits.resolve("Lib/${sdk.name}/um/x64").absolutePath,
                        "-staticLibrary", "winsqlite3.lib")
                }
            }
        }
        sourceSets.commonMain.dependencies { api("androidx.sqlite:sqlite:2.7.0-alpha02") }
        sourceSets.mingwX64Main {
            includeUpstreamSources(this, "nativeMain")
            generatedKotlin.exclude("**/NativeSQLite.kt")
        }
        // sqlite-framework publishes only platform sources.
        tasks.named<ExtractCommonSources>("extractUpstreamCommonSources") {
            sourceSetNames.set(setOf("nativeMain"))
        }
    }
}
