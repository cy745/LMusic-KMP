import java.util.Base64
import com.lalilu.gradle.kspDependenciesForAllTargets
import com.lalilu.gradle.setupKoin
import com.lalilu.gradle.stageWindowsTaglibRuntime
import com.lalilu.gradle.stageWindowsVlcRuntime
import com.lalilu.gradle.setupMultiplatform
import org.gradle.jvm.toolchain.JavaToolchainService
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.targets.js.webpack.KotlinWebpackConfig

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    // 把 official 坐标在 native desktop 目标上换成端口发布的 klib，并产出 mingwX64 可执行文件
    id("com.bitsycore.compose-desktop-native.bridge")
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.stability.analyzer)
    alias(libs.plugins.vlcSetup)
}

val appResourcesPath: java.io.File = rootDir.resolve("lplayer/src/jvmMain/assets")

vlcSetup {
    vlcVersion = "3.0.21"
    shouldCompressVlcFiles = true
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
        .matching { it.konanTarget == org.jetbrains.kotlin.konan.target.KonanTarget.MINGW_X64 }
        .configureEach {
            // Release composeApp.exe is a GUI program, including when launched directly.
            // Keep the Kotlin/Native CRT entry point; changing only the subsystem can select WinMain.
            binaries.withType<org.jetbrains.kotlin.gradle.plugin.mpp.Executable>()
                .matching { it.buildType == org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType.RELEASE }
                .configureEach {
                    linkerOpts("-Wl,--subsystem,windows", "-Wl,--entry,mainCRTStartup")
                }
            val distribution = providers.gradleProperty("lmusic.windows.version").orElse("")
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
                commandLine("python", "-X", "utf8", generator.asFile, distribution.get(), "--metadata", notes.asFile)
            }.standardOutput.asBytes.map { Base64.getEncoder().encodeToString(it) }
            val icon = rootProject.layout.projectDirectory.file("androidApp/src/main/res/mipmap-xxxhdpi/ic_launcher.png")
            val generated = layout.buildDirectory.dir("generated/windowsPackage")
            val hasWindowsSdk = rootProject.findProject(":windowsSdk") != null
            val metadata = tasks.register("generateWindowsPackage") {
                inputs.property("hasWindowsSdk", hasWindowsSdk)
                inputs.property("version", distribution)
                inputs.property("notes", release)
                inputs.property("downloadOrigin", downloadOrigin)
                inputs.file(icon)
                outputs.dir(generated)
                doLast {
                    check(hasWindowsSdk) {
                        "Windows build requires native-desktop/windows/sdk. " +
                            "Check out ../native-desktop or set -PnativeDesktopDir=<native-desktop root>."
                    }
                    val build = if (distribution.get().isEmpty()) 0 else {
                        val json = Base64.getDecoder().decode(release.get()).decodeToString()
                        (groovy.json.JsonSlurper().parseText(json) as Map<*, *>)["build"].toString().toInt()
                    }
                    val png = Base64.getEncoder().encodeToString(icon.asFile.readBytes())
                    generated.get().file("WindowsPackage.kt").asFile.writeText(
                        """
                        package com.lalilu.lmusic
                        internal const val WINDOWS_PACKAGE_BUILD = $build
                        internal const val WINDOWS_DOWNLOAD_ORIGIN = "${downloadOrigin.get()}"
                        internal val WINDOWS_NOTES = listOf("${release.get().chunked(30000).joinToString("\",\"")}").joinToString("")
                        internal const val ANDROID_ICON = "$png"
                        """.trimIndent()
                    )
                }
            }
            compilations.getByName("main").defaultSourceSet.kotlin.srcDir(metadata)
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
            compilations.getByName("main").cinterops.create("layered") {
                definitionFile.set(file("src/nativeInterop/mingwX64/layered.def"))
                // Only Win32 headers are needed. Passing the entire app classpath exceeds CreateProcess limits.
                dependencyFiles = files()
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
        mingwX64Main.dependencies {
            rootProject.findProject(":windowsSdk")?.let { implementation(it) }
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
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.sentry.java)
            implementation(libs.kotlinx.coroutinesSwing)
            implementation(libs.jna)
            implementation(libs.jna.platform)
            implementation(libs.sqlite.bundled)
            implementation(libs.koin.test)
            implementation(libs.koin.test.junit4)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
            implementation(libs.kotlinx.serialization)
            implementation(compose.preview)
            implementation(libs.sqlite.bundled)
        }
        iosMain.dependencies {
            implementation(libs.sqlite.bundled)
        }
        webMain.dependencies {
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

// Packaging must use the same full JDK as the JVM target, not the Gradle daemon's JDK.
// ProGuard needs its jmods; the daemon runtime on CI may not contain them.
val desktopJavaHome = extensions.getByType<JavaToolchainService>().launcherFor {
    languageVersion.set(JavaLanguageVersion.of(21))
}.map { it.metadata.installationPath.asFile.absolutePath }

compose.desktop {
    application {
        mainClass = "com.lalilu.lmusic.MainKt"
        javaHome = desktopJavaHome.get()

        buildTypes.release.proguard {
            configurationFiles.from("proguard-desktop.pro")
        }

        nativeDistributions {
            appResourcesRootDir.set(appResourcesPath)
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "com.lalilu.lmusic"
            val desktopVersion = providers.gradleProperty("lmusic.desktop.version").getOrElse("1.0.0")
            packageVersion = desktopVersion.substringBefore('-')
            linux {
                debPackageVersion = desktopVersion.replace("-beta.", "~beta.")
                modules("jdk.security.auth")
                iconFile.set(project.layout.projectDirectory.file("src/main/resources/icons/icon-linux-512.png"))
            }
            macOS {
                packageBuildVersion = providers.gradleProperty("lmusic.release.build").orNull
                iconFile.set(project.layout.projectDirectory.file("src/main/resources/icons/icon-mac.icns"))
                bundleID = "com.lalilu.lmusic"
                appCategory = "public.app-category.music"

                // 条件签名 + 公证：仅在 CI 环境变量存在时启用
                // fork 用户不设这些变量则走无签名打包，不受影响
                val signIdentity = providers.environmentVariable("APPLE_SIGN_IDENTITY").orNull?.takeIf { it.isNotEmpty() }
                val appleIdEnv = providers.environmentVariable("APPLE_ID").orNull?.takeIf { it.isNotEmpty() }
                val applePwdEnv = providers.environmentVariable("APPLE_ID_PASSWORD").orNull?.takeIf { it.isNotEmpty() }
                val teamIdEnv = providers.environmentVariable("APPLE_TEAM_ID").orNull?.takeIf { it.isNotEmpty() }

                if (signIdentity != null && appleIdEnv != null && applePwdEnv != null && teamIdEnv != null) {
                    signing {
                        sign.set(true)
                        identity.set(signIdentity)
                    }
                    notarization {
                        appleID.set(appleIdEnv)
                        password.set(applePwdEnv)
                        teamID.set(teamIdEnv)
                    }
                }
            }
            windows {
                iconFile.set(project.layout.projectDirectory.file("src/main/resources/icons/icon-windows.ico"))
            }
        }
    }
}
// Windows 原生桌面端（mingwX64）：SDL3 + Skia，无 JVM。
// 由 com.bitsycore.compose-desktop-native.bridge 插件提供，产出可执行文件。
compose.desktop {
    native {
        entryPoint = "com.lalilu.lmusic.main"
    }
}
