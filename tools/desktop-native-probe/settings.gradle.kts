pluginManagement {
    repositories {
        // 端口自己的 klib 与桥接插件都在这儿，公开、免鉴权
        maven("https://maven.bitsycore.com/releases")
        gradlePluginPortal()
        mavenCentral()
        google()
    }
    plugins {
        // 只钉版本，真正 apply 在下面 build.gradle.kts 里做
        id("com.bitsycore.compose-desktop-native.bridge") version "1.13.0-2"
    }
}

dependencyResolutionManagement {
    repositories {
        // Windows(mingwX64) 走 bitsycore 的 skiko fork，和端口产物同在 releases
        maven("https://maven.bitsycore.com/releases")
        google()
        mavenCentral()
    }
}

rootProject.name = "desktop-native-probe"
