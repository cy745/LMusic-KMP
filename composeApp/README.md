# composeApp

LMusic 的共享应用界面和平台入口。先看 [App.kt](src/commonMain/kotlin/com/lalilu/lmusic/App.kt)，再从目标平台跟踪窗口、生命周期和服务的初始化。

| 平台 | 入口 |
| --- | --- |
| Android | [androidApp · MainActivity](../androidApp/src/main/kotlin/com/lalilu/lmusic/MainActivity.kt) |
| iOS | [MainViewController](src/iosMain/kotlin/com/lalilu/lmusic/MainViewController.kt) |
| Windows x64 | [mingwX64Main](src/mingwX64Main/kotlin/com/lalilu/lmusic/main.mingw.kt) |
| macOS arm64、Linux x64 | [posixDesktopMain](src/posixDesktopMain/kotlin/com/lalilu/lmusic/main.kt) |
| Web 编译目标 | [wasmJsMain](src/wasmJsMain/kotlin/com/lalilu/lmusic/main.kt) |

运行与测试见[开发文档](../docs/README.md)。桌面端使用 [Kotlin/Native](../docs/desktop-native-migration.md)，平台打包由 [packages.yml](../.github/workflows/packages.yml) 统一管理。
