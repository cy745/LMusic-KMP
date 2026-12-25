import com.lalilu.gradle.enableTargetOverrides
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins {
    alias(libs.plugins.kotlinMultiplatform) apply false
    id("dev.drewhamilton.poko") version "0.23.2" apply false
}

if (enableTargetOverrides) {
    apply(plugin = "org.jetbrains.kotlin.multiplatform")
    apply(plugin = "dev.drewhamilton.poko")
    configure<KotlinMultiplatformExtension> {
        mingwX64()
        linuxX64()
        macosArm64()
        sourceSets.commonMain.dependencies {
            implementation("dev.drewhamilton.poko:poko-annotations:0.23.2")
        }
    }
}
