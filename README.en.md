<p align="center">
  <a href="https://snapshot.lalilu.cn/release"><img src="docs/images/lmusic.png" alt="LMusic" width="100%"></a>
</p>

<h1 align="center">Your music, wherever you go</h1>

<p align="center">
  An open-source music player for your phone and desktop. One library for local files and music on your own server.
</p>

<p align="center">
  <a href="https://github.com/cy745/LMusic-KMP/releases/latest"><img alt="GitHub Release" src="https://img.shields.io/github/v/release/cy745/LMusic-KMP?label=Release&amp;color=56599c"></a>
  <a href="https://kotlinlang.org/multiplatform/"><img alt="Kotlin Multiplatform" src="https://img.shields.io/badge/-KMP-6754b5?logo=kotlin&amp;logoColor=white"></a>
  <a href="LICENSE"><img alt="Apache 2.0" src="https://img.shields.io/badge/-Apache--2.0-346a78"></a>
</p>

<p align="center">
  <strong><a href="https://snapshot.lalilu.cn/release">Download LMusic</a></strong> ·
  <a href="https://github.com/cy745/LMusic-KMP/releases/latest">GitHub Releases</a> ·
  <a href="https://snapshot.lalilu.cn/">Snapshot</a> ·
  <a href="README.md">简体中文</a>
</p>

## Start with your collection

Open **Media sources** and select a music folder or grant access to your device library. If you keep music on a NAS, connect a WebDAV or Subsonic server. Navidrome works too.

- **Browse your library.** Find music by song, album or artist. Save playlists or revisit a track from your listening history.
- **Make it yours.** Reorder the queue and follow along with LRC or TTML lyrics. The player picks its colors from the cover art.
- **Listen across devices.** Enable LAN sharing on a supported device to let another LMusic client on the same network access your music.

## Choose a build

Use the [stable release](https://snapshot.lalilu.cn/release) for everyday listening. [Snapshots](https://github.com/cy745/LMusic-KMP/releases/tag/snapshot) let you preview changes from `dev`. Available platforms vary by build.

| Platform | Package | Installation |
| --- | --- | --- |
| Android | APK | Android 7.0 or later |
| Windows | x64 · EXE | Choose the file ending in `Setup.exe`. Currently unsigned. |
| macOS | arm64 · DMG | On Apple silicon, drag LMusic to Applications. |
| Linux | x64 · DEB | Install the local package with `apt` on Debian or Ubuntu. |
| iOS | Beta | No stable release yet. TestFlight is by invitation. Some Snapshots include an IPA that you must sign yourself. |

If the download site is unavailable, use [GitHub Releases](https://github.com/cy745/LMusic-KMP/releases). Check the source and [signing status](CODE_SIGNING.md) before installing.

## Build from source

For Android, start with JDK 21, the Android SDK and a connected device or emulator.

```sh
git clone --branch dev https://github.com/cy745/LMusic-KMP.git
cd LMusic-KMP
./gradlew :androidApp:installDebug "-Plalilu.disable.ios.targets=true"
```

In Windows PowerShell, replace `./gradlew` with `.\gradlew.bat`. Desktop builds use Kotlin/Native and libVLC. See the [developer guide](docs/README.md) for other targets, setup and tests. Most development notes are in Chinese.

## Get involved

[Report an issue](https://github.com/cy745/LMusic-KMP/issues/new/choose), read the [changelog](CHANGELOG.md) or follow the [contribution guide](CONTRIBUTING.md) to submit changes to `dev`. Please [report security issues privately](SECURITY.md).

Thanks to Kotlin, Compose Multiplatform, TagLib, VideoLAN and everyone who contributes. LMusic's own code is licensed under [Apache-2.0](LICENSE). See [NOTICE](NOTICE) for third-party components and fonts.

[Privacy policy](PRIVACY.md) · [Code signing policy](CODE_SIGNING.md) · [Code of conduct](CODE_OF_CONDUCT.md)
