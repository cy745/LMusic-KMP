import com.lalilu.gradle.enableTargetOverrides
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins {
    alias(libs.plugins.kotlinMultiplatform) apply false
}

if (enableTargetOverrides) {
    apply(plugin = "org.jetbrains.kotlin.multiplatform")
    configure<KotlinMultiplatformExtension> {
        mingwX64 {
            compilations.getByName("main").cinterops.create("network") {
                definitionFile.set(file("src/nativeInterop/mingwX64/network.def"))
                includeDirs(project.file("src/nativeInterop/mingwX64/include"))
                tasks.named(interopProcessingTaskName) { inputs.file("src/nativeInterop/mingwX64/include/konnection_network.h") }
            }
        }
        sourceSets.commonMain.dependencies { api(libs.kotlinx.coroutines.core) }
        sourceSets.mingwX64Main.dependencies { implementation(libs.ktor.client.winhttp) }
    }
}
