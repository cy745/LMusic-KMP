import com.lalilu.gradle.enableTargetOverrides
import com.lalilu.gradle.includeUpstreamSources
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins {
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
}

if (enableTargetOverrides) {
    apply(plugin = "org.jetbrains.kotlin.multiplatform")
    apply(plugin = "org.jetbrains.kotlin.plugin.compose")
    configure<KotlinMultiplatformExtension> {
        mingwX64()
        sourceSets {
            commonMain.dependencies {
                api(libs.filekit.dialogs)
                api(libs.compose.runtime)
                api(libs.compose.ui.graphics)
                implementation(libs.compose.ui)
                implementation(libs.kotlinx.coroutines.core)
                implementation("androidx.annotation:annotation:1.11.0")
            }
            // The non-web API declares the file saver expect used by the desktop actual.
            val nonWebMain by creating { dependsOn(commonMain.get()) }
            includeUpstreamSources(nonWebMain, "nonWebMain")
            mingwX64Main {
                dependsOn(nonWebMain)
                includeUpstreamSources(this, "nonAndroidMain", "jvmAndNativeMain")
            }
        }
    }
}
