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
        includeUpstreamSources(sourceSets.mingwX64Main.get(), "nativeMain")
    }
}
