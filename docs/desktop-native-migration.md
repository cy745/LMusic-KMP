# 原生桌面开发指南

Windows、macOS 和 Linux 均使用 Kotlin/Native、Compose Desktop Native 和 [libVLC](../lplayer/README.md)。请在对应系统上构建。仓库中保留的 JVM 源集供部分模块和测试使用，桌面应用没有 JVM 启动任务。

先准备 [JDK 和 Gradle 环境](README.md)。以下命令在仓库根目录执行，用于本地编译。构建可分发安装包时，以 [packages.yml](../.github/workflows/packages.yml) 为准。

## Windows x64

按 [Windows 构建指南](../tools/windows-native-setup/README.md) 安装工具链。首次构建要准备 Compose 窗口补丁和本地依赖。在干净工作区用 PowerShell 执行，版本与工作流保持一致。

```powershell
git clone --depth 1 --branch v1.13.0-2 https://github.com/bitsycore/compose-desktop-native.git .compose-port
./tools/release/windows-deps.ps1
```

[依赖脚本](../tools/release/windows-deps.ps1) 会对该检出应用[实时缩放补丁](patches/desktop-native-window-atomic-resize.patch)，并发布适配产物到 Maven Local。不要对已打补丁的检出重复运行。后续通过 [build.ps1](../tools/windows-native-setup/build.ps1) 构建。遇到第三方库缺少目标时先查 [target-overrides](../target-overrides/README.md)。

## macOS · Apple 芯片

安装 Xcode、命令行工具和 CMake。先构建 TagLib，并为原生播放器准备 VLC。

```sh
bash tools/release/build-taglib.sh
./gradlew :composeApp:vlcSetup -Plalilu.enable.native.desktop=true -Plalilu.disable.ios.targets=true --no-configuration-cache
./gradlew :composeApp:linkReleaseExecutableMacosArm64 -Plalilu.enable.native.desktop=true -Plalilu.disable.ios.targets=true --no-configuration-cache
```

链接完成只得到可执行文件。发布工作流还会[准备并签名运行库](../tools/release/prepare-macos-frameworks.sh)、组装应用、签名、公证和验证 DMG。

## Linux x64

在 Ubuntu 上安装 CMake、C/C++ 工具链、zlib 开发包和相关系统库。其他发行版请对照包名选择等价依赖。

```sh
sudo apt-get install build-essential cmake zlib1g-dev libvlc5 vlc-plugin-base libfontconfig1 libgl-dev libx11-dev libdbus-1-dev libcurl4-openssl-dev
bash tools/release/build-taglib.sh
./gradlew :composeApp:linkReleaseExecutableLinuxX64 -Plalilu.enable.native.desktop=true -Plalilu.disable.ios.targets=true --no-configuration-cache
```

发布时通过 [prepare-deb.sh](../tools/release/prepare-deb.sh) 声明运行依赖，目标系统提供 libVLC。

## 验收

- 选择含中文路径的音乐目录，扫描后重启，确认目录、封面和歌曲可以再次读取。
- 播放后切歌、定位、调整音量。打开歌曲详情，拖动窗口跨过 Compact 布局断点并停住，观察动画和控件位置。
- 有多种 DPI 时切换显示器，检查字形、点击位置和窗口边界。用实际安装包核对版本显示和手动检查更新。

早期实验见[迁移记录存档](https://github.com/cy745/LMusic-KMP/blob/9aa9bf8e2aba6668c5c7ae102a953107a335afae/docs/desktop-native-migration.md)。代码注释引用的第十三节记录 `LocalToaster` 的回退处理，第十九节记录 `FontFileRoot` 和字体加载。
