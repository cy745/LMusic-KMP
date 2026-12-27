# LMusic 开发文档

[下载和使用](../README.md) · [贡献指南](../CONTRIBUTING.md) · [更新日志](../CHANGELOG.md)

## 运行项目

使用 JDK 21 和仓库自带的 Gradle Wrapper。在 Windows PowerShell 下将 `./gradlew` 替换为 `.\gradlew.bat`。Android SDK 的编译版本见 [Constants.kt](../build-logic/src/main/kotlin/com/lalilu/Constants.kt)，NDK 及依赖版本见[版本目录](../gradle/libs.versions.toml)。通过 Android Studio 或 `local.properties` 中的 `sdk.dir` 配置本机 SDK 路径。

| 目标 | 开始位置 |
| --- | --- |
| Android | 启动模拟器或连接设备，运行 `./gradlew :androidApp:installDebug "-Plalilu.disable.ios.targets=true"`，在设备上打开 LMusic |
| Windows、macOS、Linux | 按[原生桌面开发指南](desktop-native-migration.md)准备宿主环境 |
| iOS | 在 macOS 上用 Xcode 打开 [iosApp.xcodeproj](../iosApp/iosApp.xcodeproj)，选择目标设备和签名团队，启用 iOS 目标 |
| Web | 用 `./gradlew :composeApp:compileProductionExecutableKotlinWasmJs "-Plalilu.disable.ios.targets=true" --no-configuration-cache` 检查编译，当前不发布安装包 |

## 阅读代码

- [应用入口](../composeApp/README.md) 和 [侧边栏导航](ui/sidebar-navigation.md) 说明从平台启动到共享界面的路径。
- [界面行为](ui/README.md)和[设置项开发](settings-guide.md)介绍曲库、队列、收听统计与设置页面的交互约定。
- [播放与媒体架构](architecture/README.md)、[播放引擎](../lplayer/README.md) 和 [内容访问与缓存](architecture/content-access-cache.md) 介绍曲库到播放的流程。
- [原生二进制来源](native-binaries.md)、[KMP 目标补齐](../target-overrides/README.md) 和 [第三方声明](../NOTICE) 说明平台依赖如何接入。

## 验证与发布

修改播放队列或媒体内容逻辑时，可以先在本机运行相关模块的 JVM 测试。它们不覆盖桌面窗口、解码或系统权限。

```sh
./gradlew :lplayer:playback-core:jvmTest :lmedia:lmedia-content:jvmTest "-Plalilu.disable.ios.targets=true"
```

按改动范围补充[自动化测试](testing-guide.md)与[播放验收](player-playback-acceptance.md)。当前发布行为以[共享打包工作流](../.github/workflows/packages.yml)、[发布规范](../tools/release/README.md)、[签名策略](../CODE_SIGNING.md)和 [TestFlight 分发](testflight.md)为准。
