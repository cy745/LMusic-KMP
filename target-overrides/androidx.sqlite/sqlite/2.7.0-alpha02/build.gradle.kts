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
        sourceSets.commonMain.dependencies { api("androidx.annotation:annotation:1.9.1") }
        sourceSets {
            val nonWebMain by creating { dependsOn(commonMain.get()) }
            includeUpstreamSources(nonWebMain, "nonWebMain")
            mingwX64Main {
                dependsOn(nonWebMain)
                includeUpstreamSources(this, "nativeMain")
            }
        }
    }
}
