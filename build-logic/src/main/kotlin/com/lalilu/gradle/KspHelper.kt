package com.lalilu.gradle

import org.gradle.kotlin.dsl.dependencies
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget


/**
 * copy from https://github.com/eygraber/gradle-conventions/blob/master/conventions-plugin/src/main/kotlin/ksp.kt
 */
interface KspDependencies {
    fun ksp(dependencyNotation: Any)
}

fun KotlinTarget.kspDependencies(block: KspDependencies.() -> Unit) {
    val configurationName =
        "ksp${targetName.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }}"
    project.dependencies {
        object : KspDependencies {
            override fun ksp(dependencyNotation: Any) {
                add(configurationName, dependencyNotation)
            }
        }.block()
    }
}

/**
 * 给所有支持 KSP 的目标挂上处理器。
 *
 * Kotlin/Native 目标（mingwX64 等）会被跳过：KSP 不支持 native，
 * 硬挂上去只会得到一个 `FileNotFoundException: .../kspCaches/mingwX64/...`。
 * native 端的代码生成需要另找办法（见 docs/desktop-native-migration.md）。
 */
fun KotlinMultiplatformExtension.kspDependenciesForAllTargets(block: KspDependencies.() -> Unit) {
    targets.configureEach {
        if (targetName != "metadata") {
            kspDependencies(block)
        }
    }
}

/** KSP 目前只支持 JVM / JS / wasm，没有 Kotlin/Native 后端。 */
private val KotlinTarget.isKspUnsupportedTarget: Boolean
    get() = this is org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

fun KotlinMultiplatformExtension.commonMainKspDependencies(
    block: KspDependencies.() -> Unit,
) {
    project.dependencies {
        object : KspDependencies {
            override fun ksp(dependencyNotation: Any) {
                add("kspCommonMainMetadata", dependencyNotation)
            }
        }.block()
    }

    sourceSets.named("commonMain").configure {
        kotlin.srcDir("build/generated/ksp/metadata/commonMain/kotlin")
    }

    project.tasks.matching { it.name.startsWith("ksp") && it.name != "kspCommonMainKotlinMetadata" }.configureEach {
        dependsOn("kspCommonMainKotlinMetadata")
    }
}