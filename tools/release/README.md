# LMusic 发布规范

所有平台共用根目录的 [CHANGELOG.md](../../CHANGELOG.md)。一个版本只有一个版本号、发布日期和构建号。[Release](../../.github/workflows/release.yml) 和 [Snapshot](../../.github/workflows/snapshot-test.yml) 共用[打包工作流](../../.github/workflows/packages.yml)，分别分发。

## 下载文件命名

正式版、Beta 和 Snapshot 统一使用 `LMusic-<版本标识>-<平台>[-<架构>][-<用途>].<扩展名>`。正式版和 Beta 采用归档版本号，Snapshot 采用 `snapshot-<提交号前七位>`，与下载页和通知对应。示例如下。

| 平台 | 正式版 | Snapshot |
| --- | --- | --- |
| Windows | `LMusic-1.0.0-Windows-x64-Setup.exe` | `LMusic-snapshot-da7a030-Windows-x64-Setup.exe` |
| Windows 便携版 | `LMusic-1.0.0-Windows-x64.zip` | `LMusic-snapshot-da7a030-Windows-x64-Portable.zip` |
| macOS | `LMusic-1.0.0-macOS-arm64.dmg` | `LMusic-snapshot-da7a030-macOS-arm64.dmg` |
| Android | `LMusic-1.0.0-Android.apk` | `LMusic-snapshot-da7a030-Android.apk` |
| Linux | `LMusic-1.0.0-Linux-x64.deb` | `LMusic-snapshot-da7a030-Linux-x64.deb` |
| iOS | 暂不发布 | `LMusic-snapshot-da7a030-iOS.ipa` |

Beta 示例为 `LMusic-1.1.0-beta.1-Android.apk`。Windows 安装版升级与便携版共用唯一的完整 ZIP，保留正式版文件名和 `windows-x64-update` 键以兼容旧客户端。下载页仅将带 `portable: true` 标记的正式版 ZIP 展示为便携版。CI 上传前整理文件名，保留已签名包的内容和签名。Snapshot 标签会滚动更新，分享时使用 [Snapshot 发布页](https://github.com/cy745/LMusic-KMP/releases/tag/snapshot)。

## 日常开发

把用户看得见的变化写到文件顶部的待发布区。示例仅说明格式。

```md
## [Unreleased]

### 更新简报

桌面端可以直接在播放队列里搜歌。iOS 暂停播放时，歌词也会停在当前行。

### 新功能
- [Desktop] 可以在播放队列中搜索歌曲。

### 调整
- [Windows, Android] 调整封面的默认大小。

### 问题修复
- [iOS] 修复暂停后歌词仍在滚动的问题。
```

- 待发布区有条目时，在分类前写一段更新简报。选出最有价值的新体验和修复，用一到三句话说明适用平台和使用效果。使用单行纯文本，最多 160 个 UTF-16 单元。简报随版本归档，旧版本无需补写。
- 简报在发布说明、下载页和应用内更新日志中优先展示。平台范围和更新提醒仍以分类明细为准。
- 平台名区分大小写，多项用英文逗号加空格分隔。可选 Windows、macOS、Linux、Android、iOS、Web。Desktop 包含前三项，Mobile 包含 Android 和 iOS，All 包含全部六项。按实际影响填写，范围不得重叠。
- 只保留有内容的分类，待发布区允许完全为空。每条占一行，最多 500 个 UTF-16 单元，每类最多 50 条。归档后单版元数据上限为 64 KiB。
- 使用 Python 3.11+ 和 Node.js 22+，在仓库根目录运行下列命令。工作区与 HEAD 比较，包含未跟踪文件。

```powershell
python -B -X utf8 tools/release/changelog.py --check --base HEAD
python -B -X utf8 -m unittest discover -s tools/release
python -B -X utf8 tools/windows-native-setup/test_release.py
node --test tools/release/worker/test.mjs
```

[工作流](../../.github/workflows/changelog.yml) 在推送和 PR 时校验格式与测试。PR 另与目标分支比较，禁止改写历史，应用源码、资源、iOS 工程内应用文件和 Windows 安装配置等发生变化时要求新增或修改待发布条目。纯文档、测试、发布脚本等无需日志。仅内部改动命中检查时，在 PR 正文单独写一行 `Changelog-Not-Needed: 仅提取内部函数，界面和行为不变`，原因至少六个字符，本地可通过环境变量 `PR_BODY` 传入相同正文。检查只能发现格式错误和明显遗漏，实际平台、内容和豁免理由由评审核对。是否强制阻止合并取决于仓库分支保护。

## 准备发布

修复递增末位，新增功能递增中间位，不兼容变更递增首位。预发布使用 `1.1.0-beta.1`，同版 beta 按数字递增，正式版排在其后。正式版必须重新汇总自上个正式版以来仍然有效的变化，包括仅在 beta 日志中记录过的内容。

发布当天先将验收过的 `dev` 合入 `main`，保留合并历史，在 `main` 的完整克隆中单独执行归档。以下示例会改写日志，不能在日常检查中执行。

```powershell
./tools/release/prepare.ps1 -Version 1.0.1
python -B -X utf8 tools/release/changelog.py --metadata 1.0.1
```

第一条命令将待发布内容移入新版本，顶部保留空的待发布区。也可直接运行 `python -B -X utf8 tools/release/changelog.py --prepare 1.0.1`。十位构建号使用北京时间 YYYYMMDD 加两位序号，01 起步。归档会跳过已合入的 Snapshot 构建号，99 后拒绝继续。发布后将 `main` 合回 `dev`，再开始下一轮 Snapshot。构建号前八位与发布日期一致，版本和构建号均严格递增。校验失败不写入。不自动提交、打标签或上传。

第二条命令向标准输出写入统一 JSON。只包含已归档的目标版本，未发布和未来条目不会混入。版本简报写入顶层 `summary` 字段，旧版本没有简报时省略该字段。每条日志携带展开后的小写平台名。`affectedPlatforms` 表示本版影响的平台，`lastAffectedBuild` 记录截至本版每个平台最后受影响的构建号，未出现为 0。正式版只统计正式历史，beta 也统计此前预发布。

当目标构建号更大时，如果本机构建号小于本平台的 `lastAffectedBuild`，应提示有适用的变化，否则只告知有新版。例如 1.0.1 修复 Windows，1.0.2 只调整 Android，那么 Windows 1.0.0 应看到更新提示，Windows 1.0.1 只看到版本信息。是否可安装还要看是否存在适用的包及本机回退状态。

## 构建和发布

Windows 签名尚未启用。下载页的 [Code signing policy](../../CODE_SIGNING.md) 链接指向部署时的提交，Release 说明指向对应版本标签。获批并接入后，在生成最终 Setup 之后、计算发布清单的大小及摘要之前完成签名和验签。签名或验签失败时终止正式发布。已发布的 1.1.0 文件保持原样。

正式版和 Snapshot 共用 Kotlin/Native 桌面包。macOS arm64 通过 [package-macos.sh](package-macos.sh) 将可执行文件、资源、TagLib 和 VLC 装入应用，逐层签名后创建 DMG，CI 完成公证。Linux x64 通过 [prepare-deb.sh](prepare-deb.sh) 生成 DEB，内置 TagLib，使用系统 VLC。两端先运行 [build-taglib.sh](build-taglib.sh)。旧 JVM 用户数据保留在原处，不迁移。

macOS CI 先用小程序验证 Developer ID 和 Apple 时间戳服务，再签名 TagLib 和 VLC。全部通过后才链接主程序。单次签名限时 20 秒，仅当时间戳服务明确报告不可用时，按 3、10、30 秒间隔重试当前文件。超时、其他错误或重试耗尽均终止该平台构建。应用和 DMG 同样要求时间戳，DMG 公证和验证限时 15 分钟。

日常改动合入 `dev`。推送代码后自动构建 Snapshot，手动运行默认只生成 `snapshot-preview`，不发布、不通知、不上传 TestFlight。单独指定 TestFlight 重试任务时仅重试分发。Snapshot 沿用最新归档版本名，下载文件用提交号区分。内部构建号从最新归档提交起，按提交日期和父提交中的最大编号顺增，跨日从 01 开始，同一提交重跑不变。请勿改写 `dev` 历史。Windows、Android、macOS 和 Linux 共用该编号，Linux 包版本附加 `+构建号`。用户可下载后覆盖安装，随后升级到下一正式版。公开安装包和 Windows 便携 ZIP，清单仅用于校验，不进入正式更新渠道。

下载页在请求时读取 GitHub Releases，发布 Snapshot 后等待页面缓存刷新即可。仅当 `dev` 上的 `release-page/`、`CODE_SIGNING.md` 或部署工作流本身有变更时自动部署到 Vercel。需要单独重部署时手动运行 [Deploy Snapshot Page](../../.github/workflows/deploy-snapshot-page.yml)。

正式版和 Beta 都在 `main` 手动运行两次 Release。只在第一阶段打包。不要手动推送版本标签或在 GitHub 草稿页直接发布。

1. **构建草稿**。归档并清空待发布区后，留空 `publish_run`。CI 检查版本标签、完成多平台构建、签名和 Apple 公证，上传并校验 GitHub Release 草稿。成功后在运行摘要中查看提交和运行 ID。此时用户还收不到更新。
2. **确认公开**。核对安装体验、草稿文件和 `release-preview` 中的清单及说明。再次在同一 `main` 提交运行 Release，在 `publish_run` 填入上一步的数字运行 ID（Actions 链接中 `/runs/` 后的数字）。CI 只下载草稿 ID、清单和说明，核对原草稿和 `main` 当前提交后创建版本标签、公开原文件。Beta 标记为 Prerelease，不占用 GitHub Latest。

Windows 构建从 Maven Central 获取版本目录中指定的 SetupKit 插件和运行库，打包时运行版本判断和下载回退测试。正式发布前确认客户端能读取统一清单，仓库允许匿名下载，并保护 `v*` 标签。

| 平台 | 发布产物和版本 |
| --- | --- |
| Windows x64 | [原生安装 EXE 和便携 ZIP](../windows-native-setup/README.md)，检查 ZIP 内版本、构建号和包摘要 |
| Android | 正式签名 APK，版本名使用完整版本，版本代码使用构建号 |
| macOS arm64 | 签名并公证的 DMG，应用版本使用三段数字，构建号区分 beta |
| Linux x64 | DEB，预发布包版本使用 `~beta.N` |
| Web | 仅编译和链接生产版 Wasm。缺少 SQLite Worker，TagLib 的浏览器依赖也未解析，暂不分发站点包 |
| iOS | 暂不参与 GitHub Release 构建和分发，保留统一更新日志。IPA 和 TestFlight 仍走既有的 [Snapshot 工作流](../../.github/workflows/snapshot-test.yml) |

## 首次配置

在 GitHub Actions 配置以下值。密钥只放在 Secrets 中。

| 类型 | 名称 | 用途 |
| --- | --- | --- |
| Variables | `DOWNLOAD_ORIGIN`（可选） | 默认 `https://lmusic.lalilu.cn`。仅更换 Worker 域名时同步修改，使用 HTTPS 根域名 |
| Secrets | `KEYSTORE_JKS_BASE64`、`KEYSTORE_PROPERTIES_BASE64` | 现有 Android 发布签名和属性文件，CI 负责指定密钥库路径 |
| Secrets | `MACOS_CERT_BASE64`、`MACOS_CERT_PASSWORD`、`APPLE_SIGN_IDENTITY`、`APPLE_ID`、`APPLE_ID_PASSWORD`、`APPLE_TEAM_ID` | 现有 Developer ID 证书及公证凭据 |

## 分发顺序和失败重试

各平台检查全部通过后，`distribution.py` 只收集指定名称的文件。统一 `latest.json` 在发布输入上增加 `assets`，每个包记录文件名、字节数、SHA-256、Cloudflare 和 GitHub 两个 URL。平台可以出现在日志里而没有独立下载包。可先离线运行 `python -B -X utf8 tools/release/distribution.py --input incoming --origin https://downloads.example.com`，其中 `incoming` 下按 windows、android、macos、linux 分目录放置本次构建产物。

正式和预发布版本共用发布队列。两阶段都检查版本和构建号递增，并核对清单及五个包的 SHA-256。草稿上传失败时，在原运行中只重试失败的任务，复用已构建的包并补传缺失文件。确认阶段失败时，核对原因后用原运行 ID 重试，不补传、不重新打包。提交变化、预览过期、草稿内容不符或标签已存在时停止，禁止覆盖公开版本。

### Cloudflare 下载入口

GitHub Releases 保存唯一一份发行文件。[Worker](worker/index.mjs) 使用自定义域名 `lmusic.lalilu.cn`，只转发本仓库公开文件，不用 R2，发布工作流无需 Cloudflare 密钥。仅在首次配置或 Worker 变更时，由已授权的维护者在根目录部署。

```powershell
node --test tools/release/worker/test.mjs
npx wrangler deploy --config tools/release/worker/wrangler.toml
```

- `/stable/latest.json` 读取 [GitHub Latest](https://github.com/cy745/LMusic-KMP/releases/latest/download/latest.json)。`/beta/latest.json` 在 GitHub 最近公开发布的 Atom 订阅中找第一个符合版本格式的 beta，忽略 snapshot。若 beta 已滑出订阅窗口，该入口返回 404。成功清单缓存 120 秒。
- `/releases/<版本>/<文件名>` 支持 GET、HEAD 和单段 Range。Worker 最多复用 5 分钟的 GitHub 临时下载地址，文件本身直接转发，不缓存。GitHub 回源失败时该入口也可能失败。
- 首次发布后分别通过域名与 GitHub 核对清单及下载文件的长度和 SHA-256。发布前缺少对应版本时返回 404，不用快照冒充更新。

## Android 客户端

首次进入主界面时，每个进程自动检查一次。切换页面、回到前台或重建 Activity 不会触发轮询。检查失败时不弹窗，可在设置中再次检查。与 Windows 共用正式版、Beta 清单和平台判断。若仅其他平台有变化，展示版本和日志，隐藏下载操作。

用户选择 Cloudflare 或 GitHub 下载 APK，可取消。下载完成后核对文件大小、SHA-256、包名、版本名、递增的构建号及签名。仅将通过校验的缓存文件交给系统安装器。Android 8 及以上若尚未允许此来源安装，先打开本应用的授权页，返回后由用户再次点击安装。取消系统确认可重试，重新启动后按实际安装版本显示结果并清理旧包。

回归时用相同签名、不同构建号的两个 APK 验证覆盖升级。拒绝授权返回后应继续提示需要权限，允许后应显示“更新已就绪”，两种情况都不应自动安装或重新检查。取消系统确认后应能复用已下载的包。完成安装后核对版本、原有设置与安装包缓存。另测跨平台提示、损坏包和取消下载。演练清单取最近归档的版本，同构建号的产物不能用于验证新版提示。

## Windows 客户端

Windows 安装版在首次正常显示界面后异步检查一次。进入设置、切换页面和窗口恢复均不触发检查。自动检查失败不弹窗，用户可在设置中手动检查。只涉及其他平台时展示新版本与平台日志，不显示下载操作。跳过含 Windows 变化的中间版本时仍提供最新包。已回退的异常构建不能再次安装。

CI 在构建客户端时写入 `DOWNLOAD_ORIGIN`。正式版先读该域名的 `stable/latest.json`，失败后尝试一次 GitHub Latest。beta 版在同一次检查中还读取 `beta/latest.json`，取可获取的较新构建。GitHub Latest 只备份正式渠道。没有配置域名的本地构建只走 GitHub。清单不能向客户端添加新的下载域名。

下载需用户点击。默认使用 Cloudflare，也可选择 GitHub。切换来源时重新下载整个 ZIP，校验通过后才能安装。分发脚本不会把新标签伪装成旧标签。两个入口的复测步骤见[中国大陆下载验证](cloudflare-cn.md)。
