# Cloudflare 大陆下载验证 · 2026-12-24

**保留 Cloudflare 和 GitHub 两个入口。** 本机整包下载走 GitHub 更快。大陆三网连接 Cloudflare 仍有失败，不能认定已稳定加速。

## LMusic 实际下载域名

北京时间 16:40 到 16:46，通过 `lmusic.lalilu.cn` 的 Worker 和 [GitHub 快照](https://github.com/cy745/LMusic-KMP/releases/tag/snapshot) 下载同一个公开的 `com.lalilu.lmusic-1.0.0.msi`。没有发布正式版本。临时快照路径测完已关闭，正式路径只接受约定的五类发行文件。

### 本机完整下载

每次新建 curl 进程，计时包含建连、重定向和下载。每轮按 Cloudflare、GitHub、GitHub、Cloudflare、Cloudflare、GitHub 交替。校验 106,054,492 字节和 GitHub 提供的 SHA-256 `65278e357c3cd264c16d4246033f2d10d44ce5ee3223f76e48b00902d26acad5`。未执行安装包。速度为每次实际字节数除以总时间，1 MB 为一百万字节。

| 入口 | 校验成功 | 速度范围 MB/s | 速度中位 MB/s | 耗时中位秒 | 首字节中位秒 |
| --- | ---: | ---: | ---: | ---: | ---: |
| Cloudflare | 6/6 | 5.99–14.14 | 11.35 | 9.48 | 0.63 |
| GitHub | 6/6 | 62.42–77.33 | 64.32 | 1.65 | 0.32 |

首次三对测试后，Worker 改为短时复用 GitHub 临时下载地址，继续流式转发文件。复测三对的速度中位为 Cloudflare 10.00 MB/s、GitHub 65.75 MB/s。两轮样本有限，不能据此判断改动对吞吐量的影响。本机到自有域名每次均在同一连接查询 trace，显示 CN，经 LAX 节点。GitHub 出口未确认，不同域名可能走不同线路。

### 大陆三网首段

使用 Globalping 向自有域名请求同一文件前 8 KiB。要求探针成功结束、HTTP 206、长度 8192、Content-Range 为 `bytes 0-8191/106054492`、未截断且探针返回的文本与原始首段按相同 UTF-8 替换方式解码的文本一致。响应头到达后超时也计入失败。此测试只衡量首段可达性，无法测量整包速度。

| 网络 | 调整前 5 轮 | 复测 3 轮 | 复测成功耗时中位 / P95 毫秒 |
| --- | ---: | ---: | ---: |
| 电信 AS4134 | 9/23 | 10/12 | 1051 / 1488 |
| 联通 AS4837 | 6/15 | 6/12 | 4699 / 8471 |
| 移动 AS9808 | 10/25 | 8/15 | 2173 / 6647 |
| 合计 | 25/63 | 24/39 | 1461 / 6647 |

部分节点向 GitHub 请求地址时收到 429 或 403。复测 15 次失败中 2 次为 GitHub 429，12 次未收到 HTTP 状态码，1 次收到 206 后超时。探针和时段存在差异，不能把改善全部归因于复用地址。可抽查[调整前](https://api.globalping.io/v1/measurements/2kJ5NUxIp11iV26bO00021k8f)、[复测一](https://api.globalping.io/v1/measurements/26Ag1fgzWhECpCAba00021k8i)、[复测二](https://api.globalping.io/v1/measurements/2PcZ4RSpQVWlHgrmG00021k8i)、[复测三](https://api.globalping.io/v1/measurements/2Jy3fOjkFBdhHOIgs00021k8j)。

## 早期对照样本（使用其他项目的 R2 文件）

以下为绑定 LMusic 域名前的数据，与上述 Worker 测量分开统计。

### 大陆节点

北京时间 13:47 至 13:58，使用 Globalping 公开 HTTP 探针，限定中国大陆电信 AS4134、联通 AS4837、移动 AS9808。按实际返回的请求数统计，失败计入分母。相同城市和探针会重复出现，短时结果不能代表全国长期可用率。下表合并首轮和复测。用时取成功请求的总耗时，P95 取排序后第 ⌈0.95 × 样本数⌉ 项。

| 网络 | 清单成功 | 中位 / P95 毫秒 | ZIP 首段成功 | 中位 / P95 毫秒 |
| --- | ---: | ---: | ---: | ---: |
| 电信 | 25/28 | 749 / 3470 | 23/28 | 792 / 2192 |
| 联通 | 19/19 | 781 / 2018 | 18/18 | 798 / 2055 |
| 移动 | 19/19 | 897 / 2314 | 19/19 | 1062 / 2980 |
| 合计 | 63/66（95.5%） | 818 / 2314 | 60/65（92.3%） | 814 / 2055 |

使用 [Node.js 官方 R2 分发服务](https://github.com/nodejs/release-cloudflare-worker) 的公开静态文件作为替代样本。没有上传 LMusic 文件。具体请求如下。

- [校验清单](https://r2.nodejs.org/dist/v22.14.0/SHASUMS256.txt) 模拟小型更新信息。要求 HTTP 200，未截断，与[主站清单](https://nodejs.org/dist/v22.14.0/SHASUMS256.txt) 的 3777 字节内容一致。
- [Windows ZIP](https://r2.nodejs.org/dist/v22.14.0/node-v22.14.0-win-x64.zip) 请求 `Range: bytes=0-8191`。要求 HTTP 206、未截断、Content-Length 为 8192、Content-Range 为 `bytes 0-8191/34906389`。[探针实现](https://github.com/jsdelivr/globalping-probe/blob/master/src/command/handlers/http/undici.ts) 限制响应正文长度，无法用它测完整下载。首段时间包含建连等开销，不能据此推算 MB/s。

首轮覆盖 13 个城市，交替测试各 5 轮。清单 53/56，ZIP 首段 50/55。西安电信 6 次 TCP 建连超时，约 15 秒一次。南京电信 1 次 DNS 超时、1 次连接被重置。随后各复测一轮，R2 两项均 10/10，换用 nodejs.org 主站分别为 9/10 和 10/10，仍有一次西安电信建连超时。没有足够证据将失败归因于某个域名或存储服务。123 次 R2 成功响应中有 121 次 CF-Ray 末尾为 LAX 或 SJC。

另用 [Cloudflare 8 KiB 测速文件](https://speed.cloudflare.com/__down?bytes=8192) 对照 6 轮，逐字节匹配 75/76，南宁联通 1 次测量超时。可抽查公开测量记录（有保留期限）[清单超时](https://api.globalping.io/v1/measurements/2GLiXlGzb1x63JW9w00021k5v)、[分段失败](https://api.globalping.io/v1/measurements/2tr689v0hyBh2CkAp00021k5x)、[主站对照](https://api.globalping.io/v1/measurements/2e3KamSI4GJvjtyDX00021k61)、[清单复测](https://api.globalping.io/v1/measurements/2lzvZYrjLx5Kg87cT00021k61)、[分段复测](https://api.globalping.io/v1/measurements/2kzFZl4Y4eBxbM0ci00021k61)。

### 香港出口对照

本机和局域网 Mac 的 Cloudflare trace 均显示香港出口。本机对同一 R2 ZIP 的 3 次整包下载均命中 HKG 缓存，耗时 0.710、0.710、0.900 秒，按十进制约 38.8–49.2 MB/s。每次均验证 34,906,389 字节及官方 SHA-256 `55b639295920b219bb2acbcfa00f90393a2789095b7323f79475c9f34795f217`。没有执行文件。另测 50,000,000 字节 Cloudflare 测速文件，3/3 完整，用时 0.739–1.080 秒。

## Windows 客户端联调

用本地已有的 1.0.0 安装器和更新 ZIP 生成统一清单。其他平台使用占位文件，仅用于走通清单生成。Worker 在本地读取模拟的 GitHub 响应，Windows 客户端通过模拟网络读取 Worker 输出和 GitHub 原文件。旧构建识别到可用更新，同构建显示已是最新。两条路径读到的 ZIP 均为 48,568,639 字节，SHA-256 与清单一致。未发布这些文件。

另用 Windows 客户端的 WinHTTP 下载代码，真实访问 [GitHub 快照 APK](https://github.com/cy745/LMusic-KMP/releases/tag/snapshot)，跟随重定向后取得 27,702,708 字节，与测试当时 GitHub 提供的 SHA-256 一致。快照会被替换。这项测试只验证 GitHub 下载路径，未执行安装或重启。

北京时间 17:19，另用临时 Cloudflare HTTPS 地址仅提供 Windows 清单和本机打包的真实 1.0.0 ZIP。Windows 原生测试进程使用客户端的 WinHTTP、清单解析、版本判断和下载代码。首次检查未取得清单，重试后检查用时 877 ms。模拟旧构建 2026122301 提示更新，同构建 2026122401 显示已是最新。下载 48,568,639 字节用时 5.436 秒，约 8.94 MB/s，SHA-256 为 `020d12eb9570c471ef39b26c3cee0e5bafabb32a571d7792a5dac772b3fcefdb`，与清单一致。隔离解包后逐文件比对安装器通过。临时入口已关闭。此轮未经过正式域名或 GitHub 回源，不能据此推断大陆速度。另用测试程序和合成数据库验证了升级、连续崩溃回退及跳过故障版本再升级，未对日常安装执行更新。

北京时间 18:27，用 [同一轮 CI](https://github.com/cy745/LMusic-KMP/actions/runs/51559838484) 的 Windows 安装包与升级包、Android 签名包、Linux DEB 以及已公证的 macOS DMG 在本地生成五文件清单。临时 Cloudflare 地址仅提供清单与 Windows ZIP，测试进程使用临时域名，GitHub 备用路径保持不变。检查耗时 1.036 秒，旧构建提示更新，同构建显示已是最新。下载 48,633,334 字节耗时 5.273 秒，约 9.22 MB/s。SHA-256 为 `dc50a3790c4cac26c65fbbdf1f027b435a493af398b77002a287635777ae82be`，与清单一致。ZIP 与安装器内文件逐个比对通过，测试入口已关闭。没有对日常安装执行升级。

## 上线前还需验证

普通 R2 入口不能假定有大陆境内加速，见 [Cloudflare 中国网络产品说明](https://developers.cloudflare.com/china-network/reference/available-products/)。保留 GitHub Release 独立下载入口。用最终域名、真实清单和更新包，在大陆三网直连环境分别测试白天与晚高峰，记录失败阶段、缓存命中、总耗时和整包摘要。拟用清单成功率至少 99%、成功请求 P95 不超过 3 秒、50 MB 文件在 60 秒内完整下载的比例至少 98%、完成的文件摘要全部匹配作为上线判断依据。LMusic 正式清单和大陆三网整包指标待测。
