# LMusic Windows x64 发布

## 版本与变更记录

仓库根目录的 `CHANGELOG.md` 是 Windows 发布的唯一版本来源。给用户显示 `1.0.0`、`1.0.1`、`1.1.0`，预发布为 `1.1.0-beta.1`。修复递增末位，新增功能递增中间位，不兼容的大改递增首位。相同主次修订号下 beta 按数字排序，正式版在所有 beta 之后。内部仍用十位正整数 `YYYYMMDDNN` 比较升级和屏蔽坏版。日期与发布日一致，同一天递增末两位。切换 beta 和正式版也要增加构建号。不要重用已分发的构建号。

按版本和构建号从大到小排列，UTF-8，不加其他标题。示例只演示格式。

```md
## [1.1.0-beta.1] - 2026-12-26 (2026122601)

### 新功能
- 可从设置检查更新。

### 调整
- 调整专辑封面的间距。

### 问题修复
- 修复返回列表后位置丢失的问题。
```

只写有内容的分类，每类最多 50 条，每条一行，最多 500 个 UTF-16 单元。版本清单不超过 64 KiB。发布工具会拒绝倒序错误、重复标题、空分类、日期不一致和包内身份不符。播放器内置日志与线上清单取自相同的版本条目。

## 本地构建

Windows x64，JDK 和 Gradle Wrapper、Kotlin/Native、Visual Studio x64 C++ 工具及可再发行组件、Windows SDK、.NET Framework 4.x、Python 3.11+。同级检出 `native-desktop`（插件、SDK、资源读取器）。准备好工程的 Windows 依赖及 Okio mingwX64 3.18.2 源码缓存。非同级目录给 build.ps1 传 `-NativeDesktopDir`，在 IDE 中使用 Gradle 属性 `nativeDesktopDir` 指定同一路径。

在 LMusic-KMP 根目录执行以下 PowerShell 命令。脚本只做本地构建，不上传。

```powershell
python -B -X utf8 tools/windows-native-setup/test_release.py
python -B -X utf8 tools/windows-native-setup/test_windows_build.py
./tools/windows-native-setup/build.ps1 -Version 1.0.0
```

品牌、安装目录、图标、向导配图、颜色、安装与卸载提示、应用身份及数据库相对路径均在本目录 `build.gradle.kts` 配置。已安装应用依赖安装时的启动器与维护工具。变更应用身份、数据库路径或维护协议需要另外评估迁移。运行依赖 DLL 的清单摘要在升级依赖时需复核。普通开发构建不带发布版本，不接入安装会话。

## 分发

在 `build/release/1.0.0/` 找到以下文件。上线前先对照本次发布版本、发布仓库和签名状态。

| 文件 | 用途 |
| --- | --- |
| LMusic-1.0.0-Windows-x64-Setup.exe | 面向用户的完整安装程序 |
| LMusic-1.0.0-Windows-x64.zip | 应用内升级包，原样上传，禁止重新压缩 |
| lmusic-windows-x64.json | 版本、构建号、发布日期、三类日志、ZIP 长度和 SHA-256 |
| notes.md | GitHub Release 正文 |

在 cy745/LMusic-KMP 创建草稿，标签严格使用 `windows-1.0.0`。上传 EXE、ZIP 和 JSON，粘贴 notes.md，确认三件资产齐全后才发布。正式版标为 Latest，beta 使用 `windows-1.1.0-beta.1` 形式的标签并标为预发布，不占 Latest。仓库共享 Latest 的其他平台版本也需包含对应 Windows 资产，或保持 Windows 正式版作为 Latest。客户端要求资产可匿名访问。未发布清单、网络错误或清单无效会显示检查失败。

用户主动检查时，LMusic 从 `https://github.com/cy745/LMusic-KMP/releases/latest/download/lmusic-windows-x64.json` 读取清单。按构建号和本机回退记录决定是否提示。下载限定在上述仓库对应版本的 ZIP 和 GitHub 资产域名，最多 512 MiB。SDK 校验长度与 SHA-256，用户确认后重启并验证。首次在线验收需用较旧安装包对照已发布的较新正式版，检查版本、日志、重启及卸载项。当前无独立发布签名，清单与 ZIP 同源，摘要仅用于核对下载内容。

## 安装和回退

默认安装到 `%LOCALAPPDATA%/Programs/LMusic`。旧日常包 2026122301 没有在线升级能力，需要先从 Windows 已安装的应用卸载再安装一次，保留原曲库。以后使用设置中的检查更新。若新版在七天内反复崩溃而触发回退，恢复升级前数据库，放弃坏版中的编辑。后续由恢复后的旧库直接升级。无可用旧版时只引导下载。卸载保留个人资料及用户另放的文件。
