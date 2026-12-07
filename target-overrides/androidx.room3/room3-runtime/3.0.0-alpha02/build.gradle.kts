@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class)

import com.lalilu.gradle.enableTargetOverrides
import com.lalilu.gradle.includeUpstreamSources
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins {
    alias(libs.plugins.kotlinMultiplatform) apply false
}

if (enableTargetOverrides) {
    apply(plugin = "org.jetbrains.kotlin.multiplatform")
    configure<KotlinMultiplatformExtension> {
        mingwX64()
        sourceSets {
            commonMain.dependencies {
                api(libs.room3.common)
                api("androidx.sqlite:sqlite:2.7.0-alpha02")
                implementation("androidx.collection:collection:1.5.0")
                implementation("org.jetbrains.kotlinx:atomicfu:0.28.0")
                api(libs.kotlinx.coroutines.core)
            }
            val sharedMain by creating { dependsOn(commonMain.get()) }
            includeUpstreamSources(sharedMain, "jvmNativeWebMain", "nonWebMain")
            mingwX64Main {
                dependsOn(sharedMain)
                includeUpstreamSources(this, "nativeMain")
                generatedKotlin.exclude("**/FileLock.native.kt")
            }
        }
    }
}
