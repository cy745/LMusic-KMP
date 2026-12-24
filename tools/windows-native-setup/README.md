# LMusic Windows x64 发布

## 版本与变更记录

版本、构建号和平台标注遵循[统一发布规范](../release/README.md)。工具从根目录的 `CHANGELOG.md` 读取已归档版本。播放器内置说明和本地 Windows 清单只保留 Windows 条目。在线检查使用全平台清单，按平台标注展示新版本变化。

## 本地构建

Windows x64，JDK 和 Gradle Wrapper、Kotlin/Native、Visual Studio x64 C++ 工具及可再发行组件、Windows SDK、.NET Framework 4.x、Python 3.11+。同级检出 `native-desktop`（插件、SDK、资源读取器）。准备好工程的 Windows 依赖及 Okio mingwX64 3.18.2 源码缓存。非同级目录给 build.ps1 传 `-NativeDesktopDir`，在 IDE 中使用 Gradle 属性 `nativeDesktopDir` 指定同一路径。

在 LMusic-KMP 根目录执行以下 PowerShell 命令。脚本只做本地构建，不上传。

```powershell
python -B -X utf8 tools/windows-native-setup/test_release.py
python -B -X utf8 tools/windows-native-setup/test_windows_build.py
./tools/windows-native-setup/build.ps1 -Version 1.0.0
```

品牌、安装目录、图标、向导配图、颜色、安装与卸载提示、应用身份及数据库相对路径均在本目录 `build.gradle.kts` 配置。已安装应用依赖安装时的启动器与维护工具。变更应用身份、数据库路径或维护协议需要另外评估迁移。运行依赖 DLL 的清单摘要在升级依赖时需复核。普通开发构建不带发布版本，不接入安装会话。

## Windows 产物与统一发布

在 `build/release/1.0.0/` 找到以下文件。上线前先对照本次发布版本、发布仓库和签名状态。

| 文件 | 用途 |
| --- | --- |
| LMusic-1.0.0-Windows-x64-Setup.exe | 面向用户的完整安装程序 |
| LMusic-1.0.0-Windows-x64.zip | 应用内升级包，原样上传，禁止重新压缩 |
| lmusic-windows-x64.json | 版本、构建号、发布日期、三类日志、ZIP 长度和 SHA-256 |
| notes.md | Windows 本地说明，统一发布时重新汇总所有平台的日志 |

按[统一发布规范](../release/README.md)执行。CI 用本地 Windows JSON 检查升级包，再把 EXE 和 ZIP 写入全平台清单。公开发布只使用统一标签 `v<版本>`。

安装版通过 `latest.json` 获取 `windows-x64-update`。构建时可设置环境变量 `DOWNLOAD_ORIGIN` 为 Cloudflare 的 HTTPS 根域名，未配置时只使用 GitHub 正式版。仅识别旧清单的客户端需先手动下载安装包。升级 ZIP 上限为 512 MiB。SDK 校验长度与 SHA-256，用户确认后重启并验证。当前无独立发布签名，摘要仅用于核对下载内容。

## 安装和回退

默认安装到 `%LOCALAPPDATA%/Programs/LMusic`。旧日常包 2026122301 没有在线升级能力，需要先从 Windows 已安装的应用卸载再安装一次，保留原曲库。以后使用设置中的检查更新。若新版在七天内反复崩溃而触发回退，恢复升级前数据库，放弃坏版中的编辑。后续由恢复后的旧库直接升级。无可用旧版时只引导下载。卸载保留个人资料及用户另放的文件。
