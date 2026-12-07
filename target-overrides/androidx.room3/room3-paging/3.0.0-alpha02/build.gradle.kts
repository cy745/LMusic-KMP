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
        sourceSets.commonMain.dependencies {
            api(libs.room3.runtime)
            api(libs.paging.common)
        }
        includeUpstreamSources(sourceSets.mingwX64Main.get(), "jvmNativeWebMain")
    }
}
