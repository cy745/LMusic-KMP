<p align="center">
  <a href="https://snapshot.lalilu.cn/release"><img src="docs/images/lmusic.png" alt="LMusic" width="100%"></a>
</p>

<h1 align="center">你的音乐，随身听</h1>

<p align="center">
  一款开源的跨平台音乐播放器。把手机、电脑和自建服务器里的音乐放进同一个曲库。
</p>

<p align="center">
  <a href="https://github.com/cy745/LMusic-KMP/releases/latest"><img alt="GitHub Release" src="https://img.shields.io/github/v/release/cy745/LMusic-KMP?label=Release&amp;color=56599c"></a>
  <a href="https://kotlinlang.org/multiplatform/"><img alt="Kotlin Multiplatform" src="https://img.shields.io/badge/-KMP-6754b5?logo=kotlin&amp;logoColor=white"></a>
  <a href="LICENSE"><img alt="Apache 2.0" src="https://img.shields.io/badge/-Apache--2.0-346a78"></a>
</p>

<p align="center">
  <strong><a href="https://snapshot.lalilu.cn/release">下载正式版</a></strong> ·
  <a href="https://github.com/cy745/LMusic-KMP/releases/latest">GitHub Releases</a> ·
  <a href="https://snapshot.lalilu.cn/">Snapshot</a> ·
  <a href="README.en.md">English</a>
</p>

## 从自己的音乐开始

打开 **媒体源**，选择本地音乐文件夹或授权访问曲库。音乐在 NAS 上？连接 WebDAV、Subsonic 或 Navidrome。

- **整理曲库**　按歌曲、专辑或歌手浏览，将喜欢的歌加入歌单，或从播放历史找回昨天听过的曲目。
- **专注播放**　调整接下来的播放顺序，跟着 LRC 或 TTML 歌词听歌。播放界面的配色随封面变化。
- **在家共享**　开启局域网共享，让同一网络里的另一台 LMusic 访问你的音乐。

## 选择安装包

日常使用推荐 [正式版](https://snapshot.lalilu.cn/release)。想提前试用新功能，可以选择来自 `dev` 的 [Snapshot](https://github.com/cy745/LMusic-KMP/releases/tag/snapshot)。每次构建提供的平台以下载页为准。

| 平台 | 安装包 | 安装提示 |
| --- | --- | --- |
| Android | APK | Android 7.0 及以上 |
| Windows | x64 · EXE | 选择文件名以 `Setup.exe` 结尾的安装器，当前未签名 |
| Windows 便携版 | x64 · ZIP | 选择下载页标有「便携 ZIP」的包，全部解压到可写目录后双击 `Player.exe`。旧版 1.1.4 及更早的 ZIP 无法独立启动 |
| macOS | arm64 · DMG | 适用于 Apple 芯片，将 LMusic 拖到“应用程序” |
| Linux | x64 · DEB | 在 Debian / Ubuntu 上用 `apt` 安装本地包及依赖 |
| iOS | 测试版 | 暂无正式版。TestFlight 需受邀，部分 Snapshot 提供需自行签名的 IPA |

遇到下载问题，可从 [GitHub Releases](https://github.com/cy745/LMusic-KMP/releases) 获取对应文件。安装前请核对来源和 [签名说明](CODE_SIGNING.md)。

在 Windows 上，如果网络歌曲拖动进度后回到开头，或部分 Ogg Vorbis 歌曲跳错位置、直接切到下一首，请升级到 1.1.5 或更高版本。未缓存的部分仍需音源支持分段读取才能直接跳转。

## 从源码运行

以 Android 为例，准备 JDK 21、Android SDK 和一台已连接的设备或模拟器。

```sh
git clone --branch dev https://github.com/cy745/LMusic-KMP.git
cd LMusic-KMP
./gradlew :androidApp:installDebug "-Plalilu.disable.ios.targets=true"
```

Windows PowerShell 请将 `./gradlew` 换成 `.\gradlew.bat`。桌面应用使用 Kotlin/Native 和 libVLC。其他平台的入口、环境配置和测试方法见 [开发文档](docs/README.md)。

## 参与项目

欢迎 [反馈问题](https://github.com/cy745/LMusic-KMP/issues/new/choose)、[阅读更新日志](CHANGELOG.md) 或按 [贡献指南](CONTRIBUTING.md) 向 `dev` 提交改动。安全问题请 [私下报告](SECURITY.md)。

感谢 Kotlin、Compose Multiplatform、TagLib、VideoLAN 和所有贡献者。LMusic 自有代码采用 [Apache-2.0](LICENSE)，第三方组件及字体见 [NOTICE](NOTICE)。

[隐私政策](PRIVACY.md) · [签名策略](CODE_SIGNING.md) · [行为准则](CODE_OF_CONDUCT.md)
