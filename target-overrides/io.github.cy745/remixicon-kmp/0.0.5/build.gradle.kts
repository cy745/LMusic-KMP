import org.jetbrains.compose.resources.ResourcesExtension
import com.lalilu.gradle.enableTargetOverrides
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins {
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
}

if (enableTargetOverrides) {
    apply(plugin = "org.jetbrains.kotlin.multiplatform")
    apply(plugin = "org.jetbrains.kotlin.plugin.compose")
    apply(plugin = "org.jetbrains.compose")
    configure<KotlinMultiplatformExtension> {
        macosArm64()
        linuxX64()
        sourceSets.commonMain.get().generatedKotlin.exclude("com/lalilu/remixicon/**")
        sourceSets.commonMain.dependencies {
            api(libs.compose.resources)
            implementation(libs.compose.runtime)
            implementation(libs.compose.ui)
            implementation(libs.compose.foundation)
        }
    }
    // The upstream drawable XML files are identical across native targets.
    val icons = configurations.create("upstreamIcons")
    dependencies.add(icons.name, "io.github.cy745:remixicon-kmp-mingwx64:0.0.5:kotlin_resources@kotlin_resources.zip")
    val unpack = tasks.register<Sync>("unpackIcons") {
        from(icons.elements.map { zipTree(it.single()) })
        into(layout.buildDirectory.dir("icons"))
    }
    (extensions.getByName("compose") as ExtensionAware).extensions.configure<ResourcesExtension> {
        packageOfResClass = "com.lalilu.remixicon.generated.resources"
        customDirectory("commonMain", unpack.map { layout.buildDirectory.dir("icons/composeResources/com.lalilu.remixicon.generated.resources").get() })
    }
}
