# Desktop 端迁移到 compose-desktop-native：基线与缺口评估

> 分支 `feature/desktop-native`　·　基线 2026-12-05　·　目标端口 [bitsycore/compose-desktop-native](https://github.com/bitsycore/compose-desktop-native) 1.13.0-2

## 一句话

端口能在本机跑通，收益也确认了：**启动 3.66 s → 0.34 s，内存 910 MB → 116 MB，体积 260 MB → 33 MB**。
但完整迁移不是换个 Gradle 插件的事——桌面端有 65 个 JVM 专属文件（约 4000 行）和 5 组只有 JVM 的依赖要重做。

## 一、基线怎么来的

### 机器

| 项 | 值 |
|---|---|
| OS | Windows 11 专业版 10.0.26300 |
| CPU | Intel Core Ultra 7 270K Plus，24 核 / 24 线程 |
| RAM | 95 GB |
| 显示器 | 4K，200% 缩放 |
| JDK | Corretto 21.0.11（应用运行时）/ Temurin 17.0.19（JAVA_HOME） |
| Gradle | 9.8.1 |

### 口径

`scripts/measure-desktop-startup.ps1`，两个启动方式都支持：

- **JVM**：用 `createDistributable` 产出的真实 classpath 与 JVM 参数启动（`build/run-cmdline.txt`），等价于打包版的启动内容，但不含 jpackage 启动器的干扰。
- **Native**：直接跑 mingwX64 可执行文件，`-WindowClass SDL_app` 过滤掉控制台窗口。

每轮测：进程启动 → 顶层窗口可见、→ 首帧画出来（`PrintWindow` 抓到非纯色内容）、→ 30 秒内每隔 250 ms 采一次工作集和 CPU。
跑 5 轮，第 1 轮记 cold，其余算 warm，汇总取 warm 中位数。

### 结果

| 指标 | JVM（CMP 1.11.0） | Native debug | Native release |
|---|---:|---:|---:|
| 窗口出现 | 3656 ms | 444 ms | **340 ms** |
| 首帧 | 3678 ms | 464 ms | **362 ms** |
| 内存 @5s | 864 MB | 120 MB | 116 MB |
| 内存 @30s | 910 MB | 121 MB | **116 MB** |
| 峰值内存 | 912 MB | 122 MB | 116 MB |
| 30 秒累计 CPU | 12.32 s | 0.90 s | **0.45 s** |
| 线程数 | 131 | 46 | 46 |
| 分发体积 | 260 MB | 54.4 MB | **33.0 MB** |

体积拆解（release）：`exe 11.0 MB` + `skiko-windows-x64.dll 12.5 MB` + `icudtl.dat 3.7 MB` + `data.kres 5.8 MB`。
JVM 那边是 `app 184 MB`（一堆 jar）+ `runtime 76 MB`（jlink 后的 JRE）。

### 这个对比的边界

**必须先说清楚**：native 侧跑的是探针窗口，不是主程序本身。
探针照着主工程首页搭了侧边栏 + 卡片列表 + 底部播放条，能压到同样的文本排版和 Skia 绘制，但没有播放、数据库、媒体源这些真实负载。

所以这组数字说明的是 **运行时 + 窗口壳的差**（JVM 启动、类加载、AWT vs SDL3），不等于迁移完整之后主程序就是这个数。
它已经足以判断方向对不对；真实收益要等 P3/P4 做完再量。

---

## 二、端口的契约

| 项 | 端口要求 | 本仓库现状 |
|---|---|---|
| Kotlin | 2.4.21 | 2.4.20 |
| Compose Multiplatform | 1.13.0 | 1.11.0 |
| 桥接插件 | `com.bitsycore.compose-desktop-native.bridge` 1.13.0-2 | 未接入 |
| 仓库 | `https://maven.bitsycore.com/releases`（公开免鉴权） | 未配置 |
| Windows target | `mingwX64` | 无 |

版本必须对齐着升，不能只升一半：端口发布的 klib 是按 CMP 1.13.0 的 vendored 源码编译的，jvm/android 目标仍解析 official 坐标，两边写的版本要一致。

---

## 三、探针工程

位置：`tools/desktop-native-probe/`（独立 Gradle 工程，不参与主构建，`gradlew -p` 调用）

```powershell
.\gradlew.bat -p tools\desktop-native-probe linkReleaseExecutableMingwX64
.\tools\desktop-native-probe\build\bin\mingwX64\releaseExecutable\desktop-native-probe.exe
```

它证明了这几件事，不需要再怀疑：

1. Kotlin/Native 2.4.21 工具链在本机可用（自动拉 mingw-w64 sysroot，不用自己装）
2. 桥接插件能从 maven.bitsycore.com 正常解析并以 `com.bitsycore.compose.*` 替换 official 坐标
3. SDL3 静态链接、Skia（bitsycore skiko fork）在 Windows 上能渲染，中文字体正常（端口把 Noto Sans 打进 `data.kres`）
4. `skiko-windows-x64.dll` 与 `icudtl.dat` 由插件自动 provision 到 exe 旁边——缺了 icudtl.dat 第一次排版就 abort

踩到的坑：探针工程一开始没写 `gradle.properties`，默认 512 MB 堆，链接阶段 Gradle daemon 直接被 GC 打死。已补 `-Xmx4096M`。

---

## 四、迁移缺口

### A. 构建层

`build-logic/src/main/kotlin/com/lalilu/gradle/MultiplatformHelper.kt` 的 `setupMultiplatform()` 只声明了 android / jvm / wasmJs / ios，**没有 mingwX64**。
27 个模块全部走这个约定，所以：

- 加 `mingwX64()` 是一行，但加完之后每个模块的 `commonMain` 都要真能编成 native。
- `wasmJs` 与 native 并存时 KSP 的目标配置要重新梳理（现在已经在报 `ksp` 配置在 KMP 里 deprecated）。

### B. 依赖层——只有 JVM 的库

已核实的 `jvmMain` 专属依赖：

| 模块 | 依赖 | 影响 |
|---|---|---|
| `lplayer` | `vlcj` | **最大的一块**。桌面播放全靠 VLC，native 没有对应物，必须换后端 |
| `lplayer` | `libwrapper`（JNA） | JNI 加载原生库，只有 JVM |
| `lmedia-core` | `native-lib-loader` | 同上 |
| `common` | `ktor-client-okhttp` + `logback-classic` | native 要换 Ktor engine（winhttp/curl），logback 不可用 |
| `component` | `sqlite-bundled` | 需要 mingw 能用的 SQLite driver |
| `composeApp` | `sentry-java`、`kotlinx-coroutinesSwing`、`jna`、`jna-platform` | 都要换或去掉；菜单栏/窗口框架是 AWT 实现 |
| `lplayer` | `rococoa`（macOS） | 只有 macOS 才相关，但 bundle 是 JVM 侧声明 |

另外两个还不确定的：

- **Room 3 + KSP**：native desktop（mingwX64）有没有可用的 SQLite driver 和 KSP 产物，要单独验证。
- **filekit** 的文件选择器：端口走 SDL3 的文件对话框，filekit 这边是不是还得自己包一层。

端口自己已经 vendor 并替换了一批（Koin、Coil 3、material3-adaptive、navigation3-ui 等），这部分不用我们操心——按 official 坐标写就行。

### C. 平台代码层

`jvmMain` 现有源码规模：

| 模块 | 文件 | 行数 |
|---|---:|---:|
| `composeApp` | 23 | 2325 |
| `lplayer` | 33 | 1493 |
| `component` | 4 | 97 |
| `lfont` | 2 | 52 |
| `common` | 3 | 30 |
| **合计** | **65** | **3997** |

这些要么改写成 `nativeMain` 的 actual，要么和 `jvmMain` 合成 `desktopMain` 共享。

### D. 顺手发现的问题（与迁移无关，但值得修）

`createDistributable` 产出的打包版在本机**起不来**：

```
java.lang.UnsatisfiedLinkError: Failed to create temporary file for
/com/sun/jna/win32-x86-64/jnidispatch.dll library: 拒绝访问。
```

JNA 在 jpackage 启动器上下文里解压 `jnidispatch.dll` 被拒，直接崩在 `WindowFrame` 里，然后落进崩溃反馈页。
用系统 JDK 直接跑同一套 classpath 就正常。这也是基线为什么用命令行而不是 exe——**别把一个本来就坏的打包版当性能数据**。

---

## 五、分阶段计划

| 阶段 | 内容 | 验收 |
|---|---|---|
| **P0** ✅ | 探针工程跑通，拿到 native 侧的启动/内存/体积 | 本文件第三节 |
| **P1** | 升 Kotlin 2.4.21 + CMP 1.13.0，接桥接插件，`setupMultiplatform` 加 mingwX64；先只让纯逻辑模块（`lmedia-domain` 这类）编过 | `compileKotlinMingwX64` 有第一批绿灯 |
| **P2** | 数据层：Room/SQLite driver、Ktor engine、日志 | `lmedia-client`、`lmedia-data` 编过 |
| **P3** | UI 层：`composeApp` + 各 `l*` 模块；AWT 窗口框架/菜单栏换成 `nativeComposeWindow` 那套 | 能起窗口、能切页面 |
| **P4** | 播放层：VLC → native 后端（SDL3 audio 是端口自带的） | 能放歌、能 seek、能接 WebDAV 缓存 |
| **P5** | 打包分发、图标、发布流水线 | 出一份可交付的 Windows 包 |

P1 是分水岭：如果升到 CMP 1.13.0 之后主工程本身编不过，得先把这块啃下来，再谈 native。

---

## 六、复现

```powershell
# JVM 基线（需要先构建并取出真实启动命令行）
.\gradlew.bat :composeApp:createDistributable
.\scripts\measure-desktop-startup.ps1 -CommandFile build\run-cmdline.txt -Runs 5 -SampleSeconds 30

# Native
.\gradlew.bat -p tools\desktop-native-probe linkReleaseExecutableMingwX64
.\scripts\measure-desktop-startup.ps1 -Exe tools\desktop-native-probe\build\bin\mingwX64\releaseExecutable\desktop-native-probe.exe -WindowClass SDL_app -Runs 5 -SampleSeconds 30
```

结果落在 `build/baseline-jvm.json`、`build/baseline-native.json`、`build/baseline-native-release.json`。
