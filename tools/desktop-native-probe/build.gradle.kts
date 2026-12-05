plugins {
    kotlin("multiplatform") version "2.4.21"
    kotlin("plugin.compose") version "2.4.21"
    id("org.jetbrains.compose") version "1.13.0"
    // 把 official 坐标在 native desktop 目标上换成端口发布的 klib
    id("com.bitsycore.compose-desktop-native.bridge")
}

kotlin {
    mingwX64()

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            // 原生窗口壳是端口自己的 API，没有 official 坐标可替换，直接依赖
            implementation("com.bitsycore.compose:desktop-native-window:${composeDesktopNative.version}")
        }
    }
}

compose.desktop {
    native {
        // 生成 mingwX64 可执行文件，入口是 com.lalilu.probe.main
        entryPoint = "com.lalilu.probe.main"
    }
}
