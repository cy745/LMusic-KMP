import com.lalilu.gradle.enableTargetOverrides
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins {
    alias(libs.plugins.kotlinMultiplatform) apply false
}

if (enableTargetOverrides) {
    apply(plugin = "org.jetbrains.kotlin.multiplatform")
    configure<KotlinMultiplatformExtension> {
        listOf(macosArm64(), linuxX64()).forEach {
            it.compilations.getByName("main").cinterops.create("network") {
                definitionFile.set(file("src/nativeInterop/posix.def"))
                dependencyFiles = files()
            }
        }
        mingwX64 {
            compilations.getByName("main").cinterops.create("network") {
                definitionFile.set(file("src/nativeInterop/mingwX64/network.def"))
                includeDirs(project.file("src/nativeInterop/mingwX64/include"))
                tasks.named(interopProcessingTaskName) { inputs.file("src/nativeInterop/mingwX64/include/konnection_network.h") }
            }
        }
        sourceSets.commonMain.dependencies { api(libs.kotlinx.coroutines.core) }
        listOf(sourceSets.macosArm64Main, sourceSets.linuxX64Main, sourceSets.mingwX64Main).forEach {
            it.get().kotlin.srcDir("src/desktopMain/kotlin")
        }
        sourceSets.macosArm64Main.get().kotlin.srcDir("src/posixMain/kotlin")
        sourceSets.linuxX64Main.get().kotlin.srcDir("src/posixMain/kotlin")
        sourceSets.macosArm64Main.dependencies { implementation(libs.ktor.client.darwin) }
        sourceSets.linuxX64Main.dependencies { implementation(libs.ktor.client.curl) }
        sourceSets.mingwX64Main.dependencies { implementation(libs.ktor.client.winhttp) }
    }
}
