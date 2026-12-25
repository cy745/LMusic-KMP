plugins {
    kotlin("multiplatform") version "2.4.21"
    kotlin("plugin.compose") version "2.4.21"
    id("org.jetbrains.compose") version "1.13.0"
    // 把 official 坐标在 native desktop 目标上换成端口发布的 klib
    id("com.bitsycore.compose-desktop-native.bridge")
    id("app.cash.sqldelight") version "2.1.0"
}

kotlin {
    mingwX64 {
        // SQLDelight 的 native 驱动靠 -lsqlite3 链系统库，Windows 没有，用自编的那份。
        // 生成办法见 docs/desktop-native-migration.md 第二十五节。
        binaries.configureEach {
            linkerOpts("-L" + project.file("libs").absolutePath)
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            // Remix Icon 走的就是这条：DrawableResource + composeResources
            implementation(compose.components.resources)
            // 原生窗口壳是端口自己的 API，没有 official 坐标可替换，直接依赖
            implementation("com.bitsycore.compose:desktop-native-window:${composeDesktopNative.version}")
            // SQLDelight 是唯一在 mingwX64 上有原生驱动的本地数据库方案
            implementation("app.cash.sqldelight:runtime:2.1.0")
            implementation("app.cash.sqldelight:native-driver:2.1.0")
        }
    }
}

compose.resources {
    packageOfResClass = "com.lalilu.probe.resources"
}

compose.desktop {
    native {
        // 生成 mingwX64 可执行文件，入口是 com.lalilu.probe.main
        entryPoint = "com.lalilu.probe.main"
    }
}

sqldelight {
    databases {
        create("ProbeDatabase") {
            packageName.set("com.lalilu.probe.db")
        }
    }
}