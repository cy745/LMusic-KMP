rootProject.name = "LMusic-KMP"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    includeBuild("build-logic")
    if (providers.gradleProperty("lmusic.windows.version").isPresent) {
        val pluginDir = file(providers.gradleProperty("nativeDesktopDir").getOrElse("../native-desktop")).resolve("packaging-plugin")
        check(pluginDir.resolve("build.gradle.kts").isFile) {
            "Windows packaging requires native-desktop/packaging-plugin. Check out ../native-desktop or set -PnativeDesktopDir=<native-desktop root>."
        }
        includeBuild(pluginDir)
    }
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenLocal()
        mavenCentral()
        gradlePluginPortal()
        // compose-desktop-native 桥接插件与端口 klib 的发布仓库（公开免鉴权）
        maven("https://maven.bitsycore.com/releases")
        // Only the forked VLC plugin is hosted on JitPack. Do not query it for
        // Central plugins or their transitive dependencies (CI can hit HTTP 429).
        maven("https://jitpack.io") {
            content {
                includeModule("com.github.cy745", "vlc-setup")
                includeModule("com.github.cy745.vlc-setup", "vlc-setup")
            }
        }
    }
    plugins {
        // 只在 pluginManagement 里钉版本；真正 apply 在文件末尾的 plugins 块
        id("com.bitsycore.compose-desktop-native.bridge") version "1.13.0-2"
    }
    resolutionStrategy {
        eachPlugin {
            if (requested.id.id == "ir.mahozad.vlc-setup") {
                useModule("com.github.cy745:vlc-setup:${requested.version}")
            }
        }
    }
}

dependencyResolutionManagement {
    repositories {
        providers.gradleProperty("lmusic.windows.reader").orNull?.let { repo ->
            maven(file(repo)) {
                content { includeGroup("dev.nativedesktop.player") }
                metadataSources { gradleMetadata() }
            }
        }
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenLocal()
        mavenCentral()
        maven("https://jitpack.io") {
            content { includeGroup("com.github.cy745.rococoa") }
        }
        // Windows(mingwX64) 走 bitsycore 的 skiko fork，和端口产物同仓库
        maven("https://maven.bitsycore.com/releases")
    }

    versionCatalogs {
        create("kotlincrypto") {
            // https://github.com/KotlinCrypto/version-catalog/blob/master/gradle/kotlincrypto.versions.toml
            from("org.kotlincrypto:version-catalog:0.7.2")
        }
    }
}

plugins {
    id("com.lalilu.target-overrides-discovery")
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    // 多模块工程在 settings 里 apply 一次：native desktop 目标上把 official 坐标
    // 换成端口的 klib，android / jvm / iOS / wasm 不受影响。
    id("com.bitsycore.compose-desktop-native.bridge")
}

include(":androidApp")
include(":composeApp")
include(":common")
include(":component")
include(":lplayer")
include(":lplayer:playback-core")
include(":lplayer:libwrapper")
include(":lplayer:lib-decoder-flac")
include(":llyric")
include(":llyricview")
include(":lhome")
include(":lhistory")
include(":lplaylist")
include(":lalbum")
include(":lartist")
include(":lsearch")
include(":lsettings")
include(":lfont")

include("lmedia-server")
include(":lmedia:lmedia-data")
include(":lmedia:lmedia-core")
include(":lmedia:lmedia-domain")
include(":lmedia:lmedia-content")
include(":lmedia:lmedia-ui")
include(":lmedia:lmedia-server")
include(":lmedia:lmedia-client")
include(":lmedia:lmedia-coil")

val windowsSdkDir = file(providers.gradleProperty("nativeDesktopDir").getOrElse("../native-desktop")).resolve("windows/sdk")
if (System.getProperty("os.name").startsWith("Windows") && windowsSdkDir.resolve("build.gradle.kts").isFile) {
    include(":windowsSdk")
    project(":windowsSdk").projectDir = windowsSdkDir
    if (providers.gradleProperty("lmusic.windows.version").isPresent) {
        include(":windowsSetup")
        project(":windowsSetup").projectDir = file("tools/windows-native-setup")
    }
}
