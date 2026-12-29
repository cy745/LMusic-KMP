# LMusic Windows x64 发布

## 版本与变更记录

版本、构建号和平台标注遵循[统一发布规范](../release/README.md)。工具从根目录的 `CHANGELOG.md` 读取已归档版本。播放器内置说明和本地 Windows 清单只保留 Windows 条目。在线检查使用全平台清单，按平台标注展示新版本变化。

## 本地构建

Windows x64，JDK 和 Gradle Wrapper、Kotlin/Native、Visual Studio x64 C++ 工具及可再发行组件、Windows SDK、.NET Framework 4.x、Python 3.11+。SetupKit 插件和运行库通过 Maven Central 解析，版本统一由 `gradle/libs.versions.toml` 中的 `setupkit` 指定。准备好工程的 Windows 依赖及 Okio mingwX64 3.18.2 源码缓存。资源归档的共享读取适配在本目录的 `player_okio.py`。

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
| LMusic-1.0.0-Windows-x64.zip | 完整便携版，安装版升级也使用同一份文件，禁止重新压缩 |
| lmusic-windows-x64.json | 版本、构建号、发布日期、三类日志、ZIP 长度和 SHA-256 |
| notes.md | Windows 本地说明，统一发布时重新汇总所有平台的日志 |

按[统一发布规范](../release/README.md)执行。CI 用本地 Windows JSON 检查便携包，再把 EXE 和 ZIP 写入全平台清单。公开发布只使用统一标签 `v<版本>`。

CI 还会完整解压 ZIP，在包含中文和空格的临时目录中无参数启动播放器，检查本地曲库创建和进程存活。可用以下命令在 Windows 复测。

```powershell
./tools/windows-native-setup/test_portable.ps1 -ZipPath ./build/release/1.0.0/LMusic-1.0.0-Windows-x64.zip
```

### 使用便携版

选择明确标记为便携版的 ZIP，将所有文件解压到可写目录后双击 `Player.exe`。程序在旁边的 `data` 目录保存设置、曲库数据库和缓存。音乐文件仍在原位置，换盘符后可能需要重新指定媒体目录。升级前退出程序，将新版解压到新目录，再把原来的 `data` 整个复制过去。便携版不执行安装版的自动更新流程。

SetupKit 生成的 `update.zip` 包含完整程序和运行库。发布时只分发这一份完整 ZIP，保留 `nd-manifest` 校验清单，不嵌套或另发增量包。直接运行和安装版启动器传入会话参数时分别走便携和安装模式。旧版 1.1.4 等未标记为便携版的 ZIP 只能供安装版更新使用。

安装版通过 `latest.json` 获取 `windows-x64-update`。构建时可设置环境变量 `DOWNLOAD_ORIGIN` 为 Cloudflare 的 HTTPS 根域名，未配置时只使用 GitHub 正式版。仅识别旧清单的客户端需先手动下载安装包。升级 ZIP 上限为 512 MiB。SDK 校验长度与 SHA-256，用户确认后重启并验证。当前无独立发布签名，摘要仅用于核对下载内容。

## 安装和回退

默认安装到 `%LOCALAPPDATA%/Programs/LMusic`。旧日常包 2026122301 没有在线升级能力，需要先从 Windows 已安装的应用卸载再安装一次，保留原曲库。以后使用设置中的检查更新。若新版在七天内反复崩溃而触发回退，恢复升级前数据库，放弃坏版中的编辑。后续由恢复后的旧库直接升级。无可用旧版时只引导下载。卸载保留个人资料及用户另放的文件。
