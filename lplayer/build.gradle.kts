@file:OptIn(ExperimentalWasmDsl::class)

import com.lalilu.gradle.stageWindowsVlcRuntime
import com.lalilu.gradle.setupKoin
import com.lalilu.gradle.setupMultiplatform
import com.lalilu.gradle.setupPublish
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeCompilation

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.vanniktech.pulish)
    alias(libs.plugins.dokka)
    alias(libs.plugins.ksp)
    alias(libs.plugins.stability.analyzer)
}

group = "com.lalilu.lplayer"
version = "1.0.0"
extra.set("artifactId", "core")

composeStabilityAnalyzer {
    enabled = true
    // Opt in for a diagnosis build; normal builds keep the narrower annotations.
    traceAll {
        enabled.set(providers.gradleProperty("lmusic.trace.player").map { it.toBooleanStrict() }.orElse(false))
        threshold.set(1)
    }
}

composeCompiler {
    reportsDestination = layout.buildDirectory.dir("compose-reports")
    metricsDestination = layout.buildDirectory.dir("compose-metrics")
}

kotlin {
    setupMultiplatform(
        setupAndroidTarget = {
            withDeviceTest {
                instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                multidex.enable = true
            }
        },
        setupIosTarget = {
            forEach {
                it.compilations.getByName<KotlinNativeCompilation>("main") {
                    val observer by cinterops.creating
                    observer.apply {
                        definitionFile.set(file("src/nativeInterop/cinterop/observer.def"))
                    }
                }
            }
        }
    )
    setupKoin()
    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>()
        .matching { it.name in setOf("mingwX64", "macosArm64", "linuxX64") }.configureEach {
            if (name == "mingwX64") stageWindowsVlcRuntime(this)
            if (name == "linuxX64" || name == "macosArm64") binaries.all {
                linkerOpts("-L" + rootDir.resolve("build/native/lib"))
            }
            compilations.getByName("main").cinterops.create("libvlc") {
                val root = file("src/nativeInterop/vlc")
                definitionFile.set(root.resolve("vlc.def"))
                includeDirs(root)
                dependencyFiles = files()
                tasks.named(interopProcessingTaskName) { inputs.file(root.resolve("lmusic_vlc.h")) }
            }
        }

    sourceSets {
        commonMain.dependencies {
            api(project(":lplayer:playback-core"))
            api(project(":lmedia:lmedia-content"))
            api(project(":component"))
            api(project(":lmedia:lmedia-core"))
            api(project(":lmedia:lmedia-data"))
            api(project(":llyricview"))
            implementation(project(":lsettings"))
            api(libs.compose.resources)
            api(libs.materialKolor)
            api(libs.compose.preview)
            api(libs.koin.core)
            api(libs.koin.annotations)
            api(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.io)
            api(libs.filekit.core)
            api(libs.bundles.settings)
        }
        commonTest.dependencies {
            implementation(project(":lmedia:lmedia-client"))
            implementation(libs.ktor.client.mock)
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.turbine)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
            implementation(libs.media3.session)
            implementation(libs.media3.exoplayer)
            implementation(libs.kotlinx.coroutines.guava)
            // SystemBarsVisibilityEffect 的 Android 实现使用 WindowInsetsControllerCompat
            // （兼容 API 21+；minSdk 为 23）
            implementation(libs.androidx.core.ktx)
            implementation(project(":lplayer:lib-decoder-flac"))
        }
        val androidDeviceTest by getting {
            dependencies {
                implementation("androidx.test:runner:1.6.2")
                implementation("androidx.test.ext:junit:1.2.1")
            }
        }
        jvmMain.dependencies {
            implementation(libs.ktor.client.okhttp)
            implementation(libs.vlcj)
            implementation(libs.bundles.rococoa)
            implementation(project(":lplayer:libwrapper"))
        }
        findByName("macosArm64Main")?.dependencies { implementation(libs.ktor.client.darwin) }
        findByName("linuxX64Main")?.dependencies { implementation(libs.ktor.client.curl) }
        findByName("mingwX64Main")?.dependencies { implementation(libs.ktor.client.winhttp) }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        val jvmTest by getting {
            dependencies {
                implementation(libs.compose.ui.test)
                // Compose 的图形引擎(Skiko)严格分平台，运行时必须拿到宿主平台那一份。
                // compose-sonner 这类库在发布时把发布者平台(macos-arm64)焊进了元数据，
                // 会把 macOS 的原生库带给所有宿主，故此处显式补回宿主平台的一份。
                runtimeOnly(compose.desktop.currentOs)
                implementation("org.junit.jupiter:junit-jupiter-api:5.13.4")
                implementation("org.junit.jupiter:junit-jupiter-engine:5.13.4")
                implementation("org.junit.platform:junit-platform-launcher:1.13.4")
            }
        }
    }
}

setupPublish()
// Opt-in native checks depend on generated libraries outside Gradle's normal classpath.
tasks.withType<Test>().configureEach {
    val nativeResources = providers.environmentVariable("LMUSIC_NATIVE_RESOURCES")
    inputs.property("nativeResources", nativeResources.orElse(""))
    inputs.property("nativeAudioFixture", providers.environmentVariable("LMUSIC_NATIVE_AUDIO_FIXTURE").orElse(""))
    outputs.upToDateWhen { !nativeResources.isPresent }
    outputs.cacheIf { !nativeResources.isPresent }
}
