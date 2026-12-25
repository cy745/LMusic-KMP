import com.lalilu.gradle.enableTargetOverrides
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
        linuxX64()
        macosArm64()
        sourceSets.commonMain.dependencies {
            api("com.materialkolor:material-color-utilities:4.0.4")
            implementation("org.jetbrains.compose.material3:material3:1.9.0-beta03")
            implementation(libs.compose.runtime)
            implementation(libs.compose.ui.graphics)
            implementation(libs.compose.ui)
            implementation("com.github.ajalt.colormath:colormath:3.6.1")
        }
    }
}
