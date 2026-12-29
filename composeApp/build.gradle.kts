import java.util.Base64
import com.lalilu.gradle.kspDependenciesForAllTargets
import com.lalilu.gradle.setupKoin
import com.lalilu.gradle.stageWindowsTaglibRuntime
import com.lalilu.gradle.stageWindowsVlcRuntime
import com.lalilu.gradle.setupMultiplatform
import org.jetbrains.kotlin.gradle.targets.js.webpack.KotlinWebpackConfig

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    // 把 official 坐标在 native desktop 目标上换成端口发布的 klib，并产出原生可执行文件
    id("com.bitsycore.compose-desktop-native.bridge")
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.stability.analyzer)
    alias(libs.plugins.vlcSetup)
}

val appResourcesPath: java.io.File = layout.buildDirectory.dir("vlc").get().asFile

vlcSetup {
    vlcVersion = "3.0.21"
    shouldCompressVlcFiles = false
    // The plugin's minimal profile targets TS video and excludes HTTP/HTTPS and
    // callback-memory access, both required by LMusic media sources.
    shouldIncludeAllVlcFiles = true
    pathToCopyVlcLinuxFilesTo = appResourcesPath.resolve("linux/vlc")
    pathToCopyVlcMacosFilesTo = appResourcesPath.resolve("macos/vlc")
    pathToCopyVlcWindowsFilesTo = appResourcesPath.resolve("windows/vlc")
}

kotlin {
    setupMultiplatform(
        setupAndroidTarget = {
            namespace = "com.lalilu.app"
            packaging {
                resources {
                    merges += "/META-INF/services/**"
                    pickFirsts += "/META-INF/{AL2.0,LGPL2.1}"
                    pickFirsts += "/META-INF/INDEX.LIST"
                    pickFirsts += "/META-INF/io.netty.versions.properties"
                }
            }
        },
        setupWasmTarget = {
            outputModuleName.set("composeApp")
            browser {
                val rootDirPath = project.rootDir.path
                val projectDirPath = project.projectDir.path
                commonWebpackConfig {
                    outputFileName = "composeApp.js"
                    devServer = (devServer ?: KotlinWebpackConfig.DevServer()).apply {
                        static = (static ?: mutableListOf()).apply {
                            add(rootDirPath)
                            add(projectDirPath)
                        }
                        client = KotlinWebpackConfig.DevServer.Client(
                            overlay = KotlinWebpackConfig.DevServer.Client.Overlay(
                                errors = false,
                                warnings = false
                            )
                        )
                    }
                }
            }
            binaries.executable()
        },
        setupIosTarget = {
            forEach {
                it.binaries.framework {
                    baseName = "ComposeApp"
                    isStatic = true
                }
            }
        }
    )
    jvmToolchain(21)
    setupKoin()

    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>()
        .matching { it.name in setOf("mingwX64", "macosArm64", "linuxX64") }.configureEach {
            val platform = when (name) {
                "macosArm64" -> "macos"
                "linuxX64" -> "linux"
                else -> "windows"
            }
            val versionKey = if (platform == "windows") "lmusic.windows.version" else "lmusic.desktop.version"
            val distribution = providers.gradleProperty(versionKey).orElse("")
            val downloadOrigin = providers.environmentVariable("DOWNLOAD_ORIGIN").orElse("").map {
                val origin = it.trimEnd('/')
                require(origin.isEmpty() || Regex("""https://(?:[a-zA-Z0-9-]+\.)+[a-zA-Z]{2,}""").matches(origin)) {
                    "DOWNLOAD_ORIGIN must be an HTTPS origin without a path"
                }
                origin
            }
            val notes = rootProject.layout.projectDirectory.file("CHANGELOG.md")
            val generator = rootProject.layout.projectDirectory.file("tools/windows-native-setup/release.py")
            val release = if (distribution.get().isEmpty()) providers.provider { "" } else providers.exec {
                commandLine(if (platform == "windows") "python" else "python3", "-X", "utf8", generator.asFile, distribution.get(), "--metadata", notes.asFile,
                    "--platform", platform)
            }.standardOutput.asBytes.map { Base64.getEncoder().encodeToString(it) }
            val icon = layout.projectDirectory.file("src/main/resources/icons/icon-desktop-512.png")
            val generated = layout.buildDirectory.dir("generated/desktopPackage")
            val metadata = tasks.register("generateDesktopPackage") {
                inputs.property("version", distribution)
                inputs.property("notes", release)
                inputs.property("downloadOrigin", downloadOrigin)
                inputs.file(icon)
                outputs.dir(generated)
                doLast {
                    val build = if (distribution.get().isEmpty()) 0 else {
                        val json = Base64.getDecoder().decode(release.get()).decodeToString()
                        (groovy.json.JsonSlurper().parseText(json) as Map<*, *>)["build"].toString().toInt()
                    }
                    val png = Base64.getEncoder().encodeToString(icon.asFile.readBytes())
                    generated.get().file("DesktopPackage.kt").asFile.writeText(
                        """
                        package com.lalilu.lmusic
                        internal const val DESKTOP_PACKAGE_BUILD = $build
                        internal const val DESKTOP_DOWNLOAD_ORIGIN = "${downloadOrigin.get()}"
                        internal val DESKTOP_NOTES = listOf("${release.get().chunked(30000).joinToString("\",\"")}").joinToString("")
                        internal const val DESKTOP_ICON = "$png"
                        """.trimIndent()
                    )
                }
            }
            compilations.getByName("main").defaultSourceSet.kotlin.srcDir(metadata)
        }

    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>()
        .matching { it.name in setOf("macosArm64", "linuxX64") }.configureEach {
            val bridge = file("src/nativeInterop/$name")
            compilations.getByName("main").cinterops.create("status") {
                definitionFile.set(bridge.resolve("status.def"))
                includeDirs(bridge)
                dependencyFiles = files()
            }
            if (name == "macosArm64") {
                tasks.matching { it.name == "cinteropStatusMacosArm64" }.configureEach {
                    inputs.file(bridge.resolve("status.h"))
                }
                val obj = layout.buildDirectory.file("native/status.o").get().asFile
                val compile = tasks.register<Exec>("compileMacStatus") {
                    inputs.files(bridge.resolve("status.m"), bridge.resolve("media.m"),
                        bridge.resolve("status.h"), file("src/nativeInterop/media.h"))
                    outputs.file(obj)
                    doFirst { obj.parentFile.mkdirs() }
                    commandLine("xcrun", "clang", "-arch", "arm64", "-mmacosx-version-min=11.0", "-fobjc-arc", "-O2", "-c",
                        bridge.resolve("status.m"), "-o", obj)
                }
                binaries.all {
                    linkTaskProvider.configure { dependsOn(compile); inputs.file(obj) }
                    linkerOpts(obj.absolutePath, "-framework", "AppKit", "-framework", "MediaPlayer")
                }
            }
            val rpath = if (name == "macosArm64") "@executable_path/../Frameworks" else "\$ORIGIN"
            binaries.all {
                linkerOpts("-L" + rootDir.resolve("build/native/lib"), "-Wl,-rpath,$rpath")
            }
        }

    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>()
        .matching { it.konanTarget == org.jetbrains.kotlin.konan.target.KonanTarget.MINGW_X64 }
        .configureEach {
            // Release composeApp.exe is a GUI program, including when launched directly.
            // Keep the Kotlin/Native CRT entry point; changing only the subsystem can select WinMain.
            binaries.withType<org.jetbrains.kotlin.gradle.plugin.mpp.Executable>()
                .matching { it.buildType == org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType.RELEASE }
                .configureEach {
                    linkerOpts("-Wl,--subsystem,windows", "-Wl,--entry,mainCRTStartup")
                }
            val obj = layout.buildDirectory.file("native/media.obj").get().asFile
            val resources = obj.resolveSibling("player.obj")
            val version = providers.gradleProperty("lmusic.windows.version").orElse("")
            val compile = tasks.register<Exec>("compileWindowsMedia") {
                inputs.files("src/nativeInterop/media.h", "src/nativeInterop/mingwX64/media.cpp",
                    "src/nativeInterop/mingwX64/media.cmd", "src/nativeInterop/mingwX64/resources.py",
                    "src/main/resources/icons/icon-windows.ico")
                inputs.property("version", version)
                environment("LMUSIC_FILE_VERSION", version.get())
                outputs.files(obj, resources)
                doFirst { obj.parentFile.mkdirs() }
                commandLine("cmd.exe", "/d", "/c", "src\\nativeInterop\\mingwX64\\media.cmd", obj)
            }
            binaries.all {
                linkTaskProvider.configure { dependsOn(compile); inputs.files(obj, resources) }
                linkerOpts(obj.absolutePath, resources.absolutePath, "-lruntimeobject", "-lshlwapi")
            }
            stageWindowsTaglibRuntime(this)
            stageWindowsVlcRuntime(this)
            // The bridge provisions Skia for the desktop executable. Native tests import the same DLL.
            val debugRuntime = layout.buildDirectory.dir("bin/mingwX64/debugExecutable")
            tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest>()
                .matching { it.name == "mingwX64Test" }.configureEach {
                    val audioFixture = providers.environmentVariable("LMUSIC_NATIVE_AUDIO_FIXTURE")
                    inputs.property("nativeAudioFixture", audioFixture.orElse(""))
                    outputs.upToDateWhen { !audioFixture.isPresent }
                    outputs.doNotCacheIf("Uses an external audio fixture") { audioFixture.isPresent }
                    dependsOn("provisionSkikoDllDebugMingwX64")
                    environment("PATH", debugRuntime.get().asFile.absolutePath + ";" + System.getenv("PATH"))
                }
            tasks.matching { it.name == "cinteropMediaMingwX64" }.configureEach {
                inputs.file("src/nativeInterop/media.h")
            }
            tasks.matching { it.name == "cinteropLayeredMingwX64" }.configureEach {
                inputs.file("src/nativeInterop/mingwX64/tray.h")
            }
            compilations.getByName("main").cinterops.create("layered") {
                definitionFile.set(file("src/nativeInterop/mingwX64/layered.def"))
                includeDirs("src/nativeInterop/mingwX64")
                // Only Win32 headers are needed. Passing the entire app classpath exceeds CreateProcess limits.
                dependencyFiles = files()
            }
        }

    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>()
        .matching { it.name in setOf("mingwX64", "macosArm64") }.configureEach {
            compilations.getByName("main").apply {
                defaultSourceSet.kotlin.srcDir("src/systemMediaMain/kotlin")
                cinterops.create("media") {
                    definitionFile.set(file("src/nativeInterop/media.def"))
                    includeDirs("src/nativeInterop")
                    dependencyFiles = files()
                }
            }
        }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":common"))
            implementation(project(":component"))
            implementation(project(":lmedia:lmedia-domain"))
            implementation(project(":lmedia:lmedia-core"))
            implementation(project(":lmedia:lmedia-data"))
            implementation(project(":lmedia:lmedia-coil"))
            implementation(project(":lmedia:lmedia-ui"))
            implementation(project(":lmedia:lmedia-client"))
            implementation(project(":lplayer"))
            implementation(project(":llyricview"))
            implementation(project(":lhome"))
            implementation(project(":lhistory"))
            implementation(project(":lplaylist"))
            implementation(project(":lalbum"))
            implementation(project(":lartist"))
            implementation(project(":lsearch"))
            implementation(project(":lsettings"))
            implementation(project(":lfont"))

            implementation(libs.compose.ui.backhandler)
            implementation(libs.compose.resources)
            implementation(libs.compose.preview)

            implementation(libs.filekit.dialogs)
        }
        val roomMain by creating {
            dependsOn(getByName("commonMain"))
        }
        roomMain.dependencies {
            implementation(libs.room3.runtime)
            implementation(libs.room3.paging)
        }
        getByName("androidMain").dependsOn(roomMain)
        // Only these targets currently provide an in-app updater.
        getByName("androidMain").kotlin.srcDir("src/updateMain/kotlin")
        findByName("mingwX64Main")?.kotlin?.srcDir("src/updateMain/kotlin")
        getByName("jvmMain").dependsOn(roomMain)
        findByName("webMain")?.dependsOn(roomMain)
        findByName("iosMain")?.dependsOn(roomMain)

        findByName("mingwX64Main")?.dependsOn(roomMain)
        findByName("mingwX64Test")?.dependencies { implementation(libs.ktor.client.mock) }
        listOfNotNull(findByName("macosArm64Main"), findByName("linuxX64Main")).forEach { desktop ->
            desktop.dependsOn(roomMain)
            desktop.kotlin.srcDir("src/updateMain/kotlin")
            desktop.dependencies {
                implementation("org.jetbrains.kotlinx:atomicfu:0.28.0")
                implementation(if (desktop.name == "linuxX64Main") libs.ktor.client.curl else libs.ktor.client.darwin)
                implementation(libs.sqlite.bundled)
                implementation(libs.kotlinx.serialization)
                implementation("com.bitsycore.compose:desktop-native-window:${composeDesktopNative.version}")
            }
        }
        findByName("mingwX64Main")?.dependencies {
            implementation("org.jetbrains.kotlinx:atomicfu:0.28.0")
            implementation(libs.setupkit.runtime)
            implementation(libs.kotlinx.serialization)
            implementation("androidx.sqlite:sqlite-framework:2.7.0-alpha02")
            // Ktor 在 Windows 原生的 HTTP 引擎（基于 WinHTTP）
            implementation(libs.ktor.client.winhttp)
            // 端口的原生窗口壳（SDL3 + Skia）
            val windowPort = "${composeDesktopNative.version}.12-lmusic"
            implementation("com.bitsycore.compose:desktop-native-window:$windowPort")
            implementation("com.bitsycore.compose.ui:ui:$windowPort") { version { strictly(windowPort) } }
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
        jvmTest.dependencies {
            implementation(libs.compose.ui.test)
        }
        // Host-side test harness only. Desktop packages use the native executable.
        jvmMain.dependencies {
            implementation(libs.settings.no.arg)
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutinesSwing)
            implementation(libs.sqlite.bundled)
            implementation(libs.koin.test)
            implementation(libs.koin.test.junit4)
        }
        androidMain.dependencies {
            implementation(libs.settings.no.arg)
            implementation(libs.ktor.client.okhttp)
            implementation(libs.kotlinx.serialization)
            implementation(compose.preview)
            implementation(libs.sqlite.bundled)
        }
        iosMain.dependencies {
            implementation(libs.settings.no.arg)
            implementation(libs.sqlite.bundled)
        }
        webMain.dependencies {
            implementation(libs.settings.no.arg)
            implementation(libs.sqlite.web)
        }
    }

    kspDependenciesForAllTargets {
        ksp(libs.room3.compiler)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// 由 com.bitsycore.compose-desktop-native.bridge 插件提供，产出可执行文件。
compose.desktop {
    native {
        entryPoint = "com.lalilu.lmusic.main"
    }
}
