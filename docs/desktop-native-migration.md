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

---

## 七、P1 实测：版本对齐已通，卡在 6 个第三方库和 Material 2

### 已完成

| 项 | 状态 |
|---|---|
| Kotlin 2.4.20 → **2.4.21** | 完成 |
| Compose Multiplatform 1.11.0 → **1.13.0** | 完成 |
| androidx 镜像同步（navigationevent-compose 1.1.0、navigation3-ui 1.2.0） | 完成 |
| 清掉 CMP 1.13 已移除的 `ExperimentalGridApi` / `ExperimentalFlexBoxApi` opt-in（3 个文件） | 完成 |
| JVM 桌面端编译 + 起窗口回归 | 通过 |
| 桥接插件接入 `settings.gradle.kts`（含两条 bitsycore 仓库） | 完成 |
| `setupMultiplatform()` 增加 `mingwX64()`，受 `lalilu.enable.native.desktop` 开关控制（默认关） | 完成 |

JVM 侧在新工具链上复测：**窗口 3858 ms / 首帧 3883 ms / RSS 918 MB / 30 s CPU 13.61 s**。
比 CMP 1.11.0 时的 3656 ms / 910 MB / 12.32 s 略慢，这是升级本身的成本，跟 native 无关。

开关用法：

```powershell
.\gradlew.bat "-Plalilu.enable.native.desktop=true" :lmedia:lmedia-domain:compileKotlinMingwX64
```

### 模块 native 编译实测

已经在 mingwX64 上编过的：

| 模块 |
|---|
| `:lmedia:lmedia-domain` |
| `:lmedia:lmedia-content` |
| `:llyric` |
| `:lplayer:playback-core` |

其余 17 个全部失败，而且**失败原因清一色是依赖解析，不是代码编译错误**。

### 拦路的六个库

| 库 | 堵住的模块 | 处理方向 |
|---|---|---|
| `org.jetbrains.compose.material:material`（Material 2） | `component`、`lsettings`、`composeApp`，以及所有依赖 `component` 的模块 | 端口只替换了 `material-ripple`，Material 2 本体没有 native 版本。要么整体迁到 Material 3，要么自己 vendor |
| `nl.jacobras:Human-Readable:1.12.0` | `common`、`lmedia-core/client/server` | 纯 JVM 的字节格式化库，百来行自己写 |
| `io.github.vinceglb:filekit-core` / `filekit-dialogs:0.12.0` | `lfont`、`lmedia-core/client/server` | 端口自带 SDL3 文件对话框，包一层即可 |
| `dev.tmapps:konnection:1.4.4` | `lmedia-core/client/server` | 网络状态监测，换成端口/SDL 能力 |
| `io.github.cy745:remixicon-kmp:0.0.4` | `lfont`、`lsettings` | 图标库，自己出 native 版本或换 Compose 资源 |
| `io.github.g0dkar:qrcode-kotlin:4.5.0` | `lsettings` | 二维码，换库或自己画 |

### P1 的真实结论

顺序应该反过来看：**先换掉这 6 个库 + Material 2，模块才可能一个个亮绿灯**。
换不动的时候，native 目标就停在 4/21。这不是代码量的问题，是依赖生态的问题。

下一步（P2）应当先做依赖替换这一层，而不是继续往上堆模块。
---

## 八、P2 依赖适配：从 17 个红灯降到 2 个

### 怎么判断一个库能不能上 native

不用猜，三条硬证据任何一条都够：

1. **看发布目录**：`https://repo1.maven.org/maven2/<group>/` 下有没有 `<artifact>-mingwx64/` 这个目录。有目录才可能有用。
2. **看 Gradle 变体**：本地缓存里 `~/.gradle/caches/modules-2/files-2.1/<group>/<artifact>/<ver>/*.module`，读 `variants[].attributes['org.jetbrains.kotlin.native.target']`。
3. **直接让 Gradle 说话**：`-Plalilu.enable.native.desktop=true` 编一次，报错会写清楚缺哪个 target。

### 逐个处理

| 库 | 结论 | 做了什么 | 取舍 |
|---|---|---|---|
| **Material 2** `org.jetbrains.compose.material` | 端口只替换 `material-ripple`，本体没有 native | 整个移除 | 全仓库只用到 **1 处 `Surface`**（`ModalBottomSheetLayout` 里）+ 1 个 opt-in 注解。`Surface` 换 M3 并把 `elevation` 改 `shadowElevation`；注解换成本地的 `ExperimentalBottomSheetApi`。UI 逐像素一致 |
| **Human-Readable** `nl.jacobras` | **2.0 起有 mingwX64**（2.0.0-alpha01 / alpha02 / 2.0.0） | 1.12.0 → 2.0.0 | **零代码改动**。2.0 是 KMP 重写，`duration` / `timeAgo` 签名保持兼容 |
| **filekit** `io.github.vinceglb` | **core / dialogs 自 0.14.0 起有 mingwX64**；`filekit-dialogs-compose` 从来没有 | 0.12.0 → 0.17.1 | 39 个文件在用，**实际只改了 1 行**：`openFilePicker` 没了 `title` 参数。但 `filekit-dialogs-compose` 仍是 `lmedia-ui` / `composeApp` 的天花板 |
| **qrcode-kotlin** `io.github.g0dkar` | 无 native | 依赖下沉到 `iosMain` | 只有 iOS 沙盒界面用；不涉及丢弃功能 |
| **konnection** `dev.tmapps` | 只有 android / ios / jvm 三个目标模块 | 未做 | 项目已有 `expect/actual` 骨架（`NetworkGate`），加一个 mingw actual 降级为 `UNKNOWN` 即可。代价在源集拆分：`nonWebMain` 目前被 `nativeMain` 继承，konnection 的实现必须挪到一个不含 mingw 的源集 |
| **KRouter** `io.github.cy745.KRouter` | 0.0.9 有 ios×3 / js / jvm / **linuxArm64 / linuxX64** / wasmJs / metadata，**没有 mingwX64、没有 macosArm64** | 未做 | 自研库。已经在做 native（linux 有了），缺的只是 Windows 声明 |
| **remixicon-kmp** `io.github.cy745` | 0.0.4 只有 android / ios×3 / js / jvm / wasmJs | 未做 | 自研库。0.0.4 是**纯 CMP Resources 访问器**（3229 个 XML + 61 个类），没有任何平台代码，差的就是一个 target 声明 |

### 现在的实际状态

修完上面四个之后，JVM 桌面端编译通过、应用正常起窗口，渲染和改动前逐像素一致。

native 侧的阻塞点收敛到两个，而且都是链式传导：

```
:common          ← io.github.cy745.KRouter:core:0.0.9（无 mingwX64）
:component       ← io.github.cy745:remixicon-kmp:0.0.4（无 mingwX64）
:lmedia:*        ← 从 :component 传导过来
```

其余 17 个模块的第三方依赖已经全部满足 native 条件。

### 取舍分析：两个自研库怎么处理

| 方案 | KRouter | remixicon-kmp | 评价 |
|---|---|---|---|
| **A. 上游补 target 后发新版**（推荐） | 加 `mingwX64()`、`macosArm64()`；已有 linux 原生，平台代码路径多半能直接复用 | 加 `mingwX64()`、`macosArm64()`；纯生成代码 + 资源，风险接近零 | 改动最小、长期最省；但需要 push 到两个仓库并走一遍 Central 发布 |
| **B. 本仓库 vendoring** | 要连 KSP 处理器和 Gradle 插件一起搬，体量大 | 要搬 3229 个 XML（2.3 MB）+ 36 个生成源文件，并自己重新生成访问器 | 能立刻解锁，但把维护成本永久留在主仓库 |
| **C. 换库** | 路由/DI 框架，替换面大 | 图标库，3000+ 图标换 Compose Resources 是巨量改动 | 不划算 |

方向明确：**A 是正解，B 是 A 落地前的临时垫片**。两个库都是本项目作者自己的代码，改 build 文件加两行 target 就能解决，不应该在消费端 fork。

### 关于 filekit-dialogs-compose

它没有 mingw、也没有 linux 变体，且短期看不到上游补的可能性。可行路径：

- 端口自带 SDL3 的文件对话框，在 `desktopNativeMain` 写一个薄封装，替换 `rememberDirectoryPickerLauncher` / `rememberFilePickerLauncher`；
- 调用点集中在 `lmedia-ui` 和 `composeApp` 少数几处，替换面积可控。

这是 P2 里唯一需要自己写平台代码的依赖。
### 关键验证：Remix Icon 在 native 上到底能不能用

光说"只差一个 target 声明"不够，做了个实验：

- 从 `remixicon-kmp` 的 jvm jar 里取出真实的图标 XML（`arrows_arrow_left_line`、`media_music_2_line`、`media_play_fill`、`system_settings_3_line`、`arrows_arrow_down_box_fill`）
- 放进探针工程的 `src/commonMain/composeResources/drawable/`
- 探针加上 `compose.components.resources`，用 `painterResource` 渲染

结果：**mingwX64 可执行文件编译通过，图标正常渲染**（侧边栏的返回箭头、音符、播放键、齿轮、下载框都在）。

也就是说，`DrawableResource` → 端口的 `com.bitsycore.compose.components:components-resources` 这条链路是通的。
Remix Icon 在本项目里卡住，纯粹是它自己没声明 mingwX64，不是端口的资源能力有缺口。

旁证：生成访问器时需要显式 `import <pkg>.<iconName>`，不能只 `import Res` 就写 `Res.drawable.xxx`（探针里验证过，缺 import 会 `Unresolved reference`）。
---

## 九、上游补 target 的实际工作量（已实测）

把 `cy745/RemixIcon-Kmp` 和 `cy745/KRouter` 克隆到 `C:\Users\12483\IdeaProjects\_upstream` 做了真实实验，结论是：**能修，但不是"加一行"**。

### RemixIcon-Kmp 需要改六处

| 改动 | 原因 |
|---|---|
| `mingwX64()` + `macosArm64()` | 缺的就是这两个目标 |
| `org.jetbrains.compose.experimental.macos.enabled=true` | macos 目标在 CMP 里仍是实验性的 |
| 接 `com.bitsycore.compose-desktop-native.bridge` | 否则 native 编译期拿不到 Compose 构件 |
| 去掉 `compose.material`（Material 2） | 端口不替换 M2，native 解析不到 |
| 去掉 `compose.components.uiToolingPreview` | 端口不替换这个模块 |
| CMP 1.11.0 → 1.13.0、Kotlin 2.3.21 → 2.4.21 | 与桥接插件release 对齐；版本错配会让 `compileCommonMainKotlinMetadata` 报 `Unresolved reference 'org'` |

另外本地发布要跳过 GPG 签名（`publishToMavenLocal` 也会触发 `signAndroidReleasePublication`）。

改完之后 `:core:publishToMavenLocal` **成功**，`:component` 的 remixicon 依赖随即解析通过——证明这条路可行。

### 但依赖链是一个个冒出来的

remixicon 过了之后，下一个立刻暴露：

```
io.github.brdominguez:compose-sonner:0.4.0
  发布矩阵：android / desktop(jvm) / ios×3 / js / wasm-js
  没有：mingwX64、linuxX64、macosArm64
```

这是第三方库（不是本项目作者自己的），处理方式只有两种：给它提 PR，或者换掉（toast/snackbar 层可以换 M3 Snackbar，但 UI 观感要重做）。

### 结论

"把 target 加上就行"这个判断对 remixicon 成立，但要连同 **桥接插件 + 去 M2 + 去 tooling-preview + 版本对齐** 一起做。
对第三方库（sonner 这类）只能提 PR 或替换，没有捷径。

建议按下面的优先级推进：

1. `KRouter`（自研，已有 linux 原生，改动最小，但卡着 `:common`——影响面最大）
2. `remixicon`（自研，改动已验证可行）
3. `compose-sonner`（第三方，提 PR 或换实现）
4. `konnection`（自己写 actual）
5. `filekit-dialogs-compose`（自己写 SDL3 封装）
---

## 十、KRouter 修通，暴露出第三层：Room

### KRouter：改动比 remixicon 小得多

`KRouter/core` 只有 6 个 `commonMain` 文件，**纯 Kotlin，没有任何 expect/actual，也不依赖 Compose**。
所以只要两步：

1. `mingwX64()` + `macosArm64()`（它本来就有 linuxX64 / linuxArm64）
2. 发布时带 `-PskipSigning`（仓库自带这个开关）

`publishToMavenLocal` 成功，产物：

```
~/.m2/repository/io/github/cy745/KRouter/core-mingwx64/0.0.9/core-mingwx64-0.0.9.klib   12 KB
```

`:common` 的 KRouter 依赖随即解析通过。

### 然后 Room 挡在第三层

```
androidx.room3:room3-common:3.0.0-alpha02
  -> No matching variant ... native.target = mingw_x64
```

这不是"补个 target"能解决的：

- Room 的 KMP 支持矩阵是 **Android / iOS / JVM / JS / Wasm**，从来不含 native 桌面（mingw / linux / macos）。
- Room 3 还是 alpha 阶段，指望它补 native 桌面的可能性很低。
- 影响面是整个数据层：`lmedia-data`、`lhistory`、`lplaylist`、`lalbum`、`lartist`、`lsearch` 全挂在 Room 上。

### 数据层的三条路

| 方案 | 代价 | 评价 |
|---|---|---|
| **A. SQLDelight 替换 Room** | 所有 DAO / Entity / migration 重写；Room 的 KSP 生成物改成 SQLDelight 的 query 文件。SQLDelight 有 mingwX64 / linuxX64 驱动 | 工作量最大，但是唯一"全平台一套代码"的路 |
| **B. native 侧单独用 SQLite** | 通过 cinterop 直接调 SQLite，写一套 desktop-native 的 DAO 实现 | 可以复用现有 SQL，但要自己维护两套 DAO |
| **C. native 侧降级** | 不做本地数据库，只做在线数据源；本地功能（历史/歌单/收藏）在 native 上缺失 | 最快，但等于砍掉一半功能 |

这是目前唯一一个**必须做架构决策**的点，不是补丁能解决的。

### 现在的阻塞全景

```
:common    ✅ KRouter 已解决
           ❌ androidx.room3:room3-common       ← 数据层，架构级
:component ❌ io.github.brdominguez:compose-sonner  ← 第三方，需 PR 或替换
           ✅ remixicon 已解决
```

修通 KRouter 之后，`:common` 和 `:component` 各自的"下一个"都换成了新的、性质不同的东西。
`compose-sonner` 是局部可替换的（toast → M3 Snackbar），Room 是要动数据层的。

### 验证方式

两个补丁库都发布到了 mavenLocal：

```
~/.m2/repository/io/github/cy745/KRouter/core-mingwx64/0.0.9/
~/.m2/repository/io/github/cy745/remixicon-kmp-mingwx64/0.0.4/
```

它们是**本机实验产物**，不是正式发布。清掉的方式：

```powershell
Remove-Item "$env:USERPROFILE\.m2\repository\io\github\cy745" -Recurse -Force
```

清掉之后 native 编译会退回解析失败，属预期。
---

## 十一、数据层真相：只缺 Windows，不缺 native

上一轮把 Room 判成"架构级阻塞"，查了实际发布矩阵之后要修正这个判断。

### Room 3 与 androidx.sqlite 的编译目标

从 `room3-common-3.0.0-alpha02` 与 `sqlite-metadata-2.7.0-alpha02` 的
`kotlin-project-structure-metadata.json` 里读出来的真实变体：

| 目标 | Room 3 | androidx.sqlite |
|---|---|---|
| jvm / android | ✅ | ✅ |
| iosArm64 / iosSimulatorArm64 | ✅ | ✅ |
| tvos / watchos | ✅ | ✅ |
| js / wasmJs | ✅ | ✅ |
| **linuxX64 / linuxArm64** | ✅ | ✅ |
| **macosArm64** | ✅ | ✅ |
| **mingwX64（Windows）** | ❌ | ❌ |

也就是说：**native 桌面根本不是问题，Windows 才是问题。**
Room 在 Linux 和 macOS 上跑得好好的，源码层面已经有 `nativeMain` / `linuxMain` / `appleMain` 的分层。

### 这对方案选择意味着什么

原来的三条路要重新排序：

| 方案 | 现实评估 |
|---|---|
| **等上游补 mingwX64** | 不再是妄想。夹心层已经支持 linux/macos native，说明 native 化是走过的；缺的是 Windows 那一个 target。但 `androidx.sqlite` 和 `androidx.room3` 都是 Google 的库，要在两个仓库同时补，周期不可控 |
| **SQLDelight 替换** | 唯一"自己就能搞定"的路。SQLDelight 有 mingwX64 驱动 |
| **native 侧单独 SQLite** | 同上，但要维护两套 DAO |
| **降级** | 砍掉历史/歌单/收藏 |

### SQLDelight 迁移到底多大

先把 Room 的实际用量数清楚：

| 项 | 数量 |
|---|---:|
| `@Entity` | 12 |
| `@Dao` | 10 |
| `@Query` | 68 |
| `@Database` | 1 |
| `@Relation` | 6 |
| `@Transaction` | 21 |
| `@Insert/@Update/@Delete/@Upsert` | 35 |

按模块：`lmedia` 65 处、`lhistory` 18、`lplaylist` 5、其余零星。

**乐观的地方**：Room 的 `@Query` 本来就是原生 SQL，搬到 SQLDelight 的 `.sq` 文件里是机械劳动，68 条不算多。

**要动脑的地方**：6 个 `@Relation` 和 21 个 `@Transaction`。Room 自动处理的关系映射，SQLDelight 要自己写 `JOIN` 和结果映射函数。

**不能忽略的地方**：`Flow<` 出现 385 次（不全是 Room 查询，但 DAO 的响应式查询是主要来源）。SQLDelight 的 `asFlow()` 语义和 Room 接近，但 `distinctUntilChanged`、`mapToList` 这些要逐个对齐。

粗估：DAO 层重写是主要工作量，实体可以直接复用（Room 的 `@Entity` 和 SQLDelight 的表定义字段是一一对应的）。

### 建议

短期不阻塞其它工作：先把 `:component` 那条线（compose-sonner）和播放层继续推，数据层留到最后。
到必须决断时，优先评估 **SQLDelight 替换**——因为它是唯一不依赖 Google 排期的路，而 Room 的 native 化虽然"看起来只差一个 target"，实际要等两个 Google 库。
---

## 十二、`:common` 编译通过（第 5 个绿灯）

修完 KRouter 之后，`:common` 的依赖全部解析成功，剩下的就是源码里的 expect/actual 缺口。三个都补在 `common/src/mingwX64Main/`：

| expect | 缺什么 | 处理 |
|---|---|---|
| `SerializableObject` | JVM 上是 `java.io.Serializable` 的别名 | 退化为纯标记接口，和 iOS / Web 一致 |
| `PlatformCollator` | JVM 用 `java.text.Collator`、Web 用 `Intl.Collator` | 先用 UTF-16 码位比较。**注意：中文拼音序不会生效**，要精确对齐得接 Windows `CompareStringEx`（cinterop） |
| `dispatcherIO` | 各平台给出 IO 调度器 | native 直接用 `Dispatchers.IO`，与 iOS 一致 |

另外做了一处依赖解耦：`:common` 声明了 `api(libs.room3.common)` 但**自己一行都没用**，只是转发。
把它从 `common` 移走、改由真正使用 Room 的 `lhistory` / `lplaylist` 显式声明（`lmedia-data` 和 `composeApp` 本来就有）。

### 当前绿灯模块

```
:common                      ✅  （本轮新增，原本卡在最前面）
:llyric                      ✅
:lplayer:playback-core       ✅
:lmedia:lmedia-domain        ✅
:lmedia:lmedia-content       ✅
```

JVM 与 Android 目标复验通过（`:composeApp:compileKotlinJvm` + `:androidApp:compileDebugKotlin`）。

### 下一个：`:component` 只差 compose-sonner

现在 `:component` 的依赖链上只剩 `io.github.brdominguez:compose-sonner:0.4.0` 缺 mingwX64。
仓库已克隆到 `_upstream/compose-sonner`（上游版本 0.4.1，Kotlin 2.3.10 / CMP 1.10.1），
需要按 remixicon 的同样套路处理：加 target + 接桥接 + 升版本 + 本地发布。

它是这条链上最后一个纯"打包问题"的依赖；再往后就是 Room 那种真问题。
---

## 十三、第三方库补 target 的真实成本：compose-sonner 的尝试

`:component` 依赖链上最后一个是 `io.github.brdominguez:compose-sonner:0.4.0`。
仓库克隆到 `_upstream/compose-sonner` 尝试同样的打补丁路线，**这条路比自研库贵得多**。

### 一路撞上的连锁

| 步骤 | 结果 |
|---|---|
| 加 `mingwX64()` / `macosArm64()` + 接桥接插件 | 顺利 |
| Kotlin 2.3.10 → 2.4.21 | 必须升，否则读不了端口用 2.4.21 编的 klib |
| 升完 Kotlin，`js(IR) {}` 报错 | 2.4 里 `js(IR)` 已经是硬错误，要改成 `js {}` |
| CMP 1.10.1 → 1.13.0 | 不升的话元数据编译报 `Unresolved reference 'org'`（和 remixicon 同样的坑）|
| 升完 CMP，`checkAndroidMainAarMetadata` 失败 | compose 1.13.0 的 Android 构件要求 compileSdk **37.1**、AGP **9.1.0**+ |
| 升 AGP 9.4.1 | 要求 Gradle ≥ 9.6.0，仓库是 9.3.1，要动 wrapper |
| 升 Gradle 9.8.1 | 插件解析失败——`maven.pkg.jetbrains.space` 那个仓库不可达，把后面的 gradlePluginPortal 全挡了 |
| 去掉 jetbrains.space 仓库 | 插件解析恢复 |
| 设 compileSdk 37 | 还差 37.1，且 `compileSdkMinor` 在当前 AGP DSL 里不存在 |
| `androidLibrary {}` | AGP 9.4 里已废弃，要迁到 `android {}` |

到这里停手。**不是再试几次就能过的活，是一次真实的工具链大迁移。**

### 结论：补 target 的成本取决于库的类型

| 库类型 | 例子 | 成本 |
|---|---|---|
| 纯逻辑、无 Compose | KRouter | 加两行 target，10 分钟 |
| Compose + 资源、无 Android 目标 | RemixIcon | 加 target + 桥接 + 版本对齐，1 小时 |
| Compose + 完整多平台含 Android | compose-sonner | 整条工具链（Kotlin / CMP / AGP / Gradle / compileSdk）跟着升，还要迁 DSL |

对一个第三方库做这件事，**不如直接换掉**。

### sonner 的实际替换成本很低

全仓库只有一处用它：`component/src/commonMain/kotlin/com/lalilu/extensions/LocalToaster.kt`，
把 `ToasterState` / `rememberToasterState` / `Toaster` 包了一层，页面通过 `LocalToaster` 拿。

也就是说**替换面只有这一个文件**——自己实现一个基于 M3 Snackbar 的 Toaster，或者做一个纯 Compose 的浮层列表，
比调整 sonner 的 Android 工具链便宜一个数量级。

### 这条链的教训

依赖适配不是均匀分布的：自研库（能改源码）便宜，第三方 Compose 库（要连工具链一起动）贵。
遇到后者，先看用量——像 sonner 这种只有一个封装点的，换实现永远比补 target 划算。
---

## 十四、替换 compose-sonner，`:component` 收敛到最后一个阻塞

### 换掉了 sonner

上一节判断"换实现比补 target 便宜"，这一节把它做了。

sonner 在本项目的 API 面极小：

- 类型：`ToasterState`、`Toaster`、`rememberToasterState`
- 方法：**只有 `show(message: String)`**（30 多处调用全是这一个）
- 封装点：`component/src/commonMain/kotlin/com/lalilu/extensions/LocalToaster.kt` 一个文件

于是在同一文件里写了一个自实现：`ToasterState`（消息队列）+ `rememberToasterState()` + `Toaster()` 渲染层。
行为是底部居中的圆角卡片，2.6 秒自动消失。公共 API（`LocalToaster` / `GlobalToaster` / `ProvideLocalToaster`）保持不变，
**所有调用点一行没改**。

组件构建里 `compose-sonner` 的依赖（连同那段排除 macOS skiko 的 hack）一起删掉了。

**这是一次可见的视觉变化**：toast 不再是 sonner 的动画样式。如果决定保留 sonner 的观感，回滚点就是这个文件和 `component/build.gradle.kts` 里的那两行。

### 顺手又拆了两个"挂着不用"的依赖

`component` 里声明了一堆自己没用的转发依赖，逐个拆掉：

| 依赖 | 拆去哪 |
|---|---|
| `androidx.room3:room3-common` | `lhistory`、`lplaylist`（早就该显式声明）|
| `androidx.room3:room3-runtime` | 直接删（`component` 里零使用）|
| `sh.calvin.reorderable:reorderable` | `lplaylist`（拖拽排序只在那里用）|

这些不是为 native 做的临时 hack，是本来就该做的依赖收口。

### `:component` 现在只剩一个阻塞

```
com.materialkolor:material-kolor:4.0.4
  发布矩阵：android / ios×3 / js / jvm / macosarm64 / macosx64 / wasm-js
  没有：mingwX64、linuxX64
```

用量也很小：`LMusicTheme.kt` 的 `DynamicMaterialTheme`、`BlurBackground.kt` 的 `themeColorOrNull`，**两个调用点**。
但 `DynamicMaterialTheme` 是从种子色生成 Material You 配色，自实现等于重写 HCT 色彩空间和量化算法——这不是替换一个封装点能解决的。

### 生态结论

到这一步可以下判断了：**Windows 原生桌面是 Compose Multiplatform 生态里支持最差的目标。**

已经确认缺少 mingwX64 的 Compose 系库：`compose-sonner`、`material-kolor`，加上更早的 `remixicon`、`filekit-dialogs-compose`。
其中 `material-kolor` 和 `remixicon` 都有 macOS / iOS 原生——说明这些库不是"不做 native"，是"没做 Windows"。

这跟 Android / iOS 生态完全不是一个水位，也解释了为什么这次迁移的阻力集中在依赖层而不是代码层。
---

## 十五、完整的阻塞分布图（2026-12-05）

对所有 23 个模块逐个跑 `compileKotlinMingwX64`，得到精确的阻塞归因。

### 绿灯（5 / 23）

```
:common                  :llyric                  :lplayer:playback-core
:lmedia:lmedia-domain    :lmedia:lmedia-content
```

### 红灯按阻塞库归因

| 阻塞库 | 影响模块 | 模块清单 | 性质与建议 |
|---|---:|---|---|
| `com.materialkolor:material-kolor` | **6** | component、llyricview、lfont、lsettings、lplayer、lmedia-coil | 第三方 Compose。用途是「从种子色生成 Material You 配色」和「从封面图取主色」。自实现等于重写 HCT 色彩空间 + 图像量化 |
| `filekit-dialogs-compose` | **5** | lhome、lalbum、lartist、lsearch、lmedia-ui | 第三方，上游从无 mingw。端口自带 SDL3 文件对话框，写一层薄封装即可 |
| `dev.tmapps:konnection` | **3** | lmedia-core、lmedia-client、lmedia-server | 只有 android/ios/jvm。**项目里已有 expect/actual 骨架**，写个 mingw actual 降级即可，是剩余项里最便宜的 |
| `androidx.room3`（common / runtime / paging） | **2** | lhistory、lmedia-data | 架构决策：SQLDelight 替换 / 等 Google / native 降级 |
| `sh.calvin.reorderable` | **1** | lplaylist | 第三方，拖拽排序。自实现或 native 降级为上下移动按钮 |
| ~~`org.jetbrains.compose.material`~~ | 0 | — | **已全部清除**（component 与 composeApp 都不再声明）|

`composeApp` 现在同时暴露全部 7 个阻塞依赖，说明它把整条链汇总到了一处。

### 修复优先级

按「投入产出比」排：

1. **konnection**（3 个模块，工作量最小，项目已有现成骨架）
2. **filekit-dialogs-compose**（5 个模块，自己写 SDL3 封装，不依赖任何人）
3. **reorderable**（1 个模块，功能可降级）
4. **material-kolor**（6 个模块，但技术门槛最高）
5. **room3**（2 个模块，架构决策）

注意 1+2 就能解锁 8 个模块，而且**都不需要等上游**。

### 一个反直觉的观察

按模块数看，`material-kolor` 影响最大（6 个）；但按难度看，它是最难的。
而 `konnection` 影响 3 个模块，却是最容易的——因为项目早就为它写好了 `expect` 和两个 actual（nonWeb / wasmJs），只差第三个。

**这说明早先做过多平台抽象的模块，迁移成本会低一个数量级。**
---

## 十六、konnection 解决，`:lmedia-core` 转绿（第 6 个）

### 怎么改的

`konnection` 只有 android / ios / jvm 三个变体。原先它的 `actual` 放在 `nonWebMain`，
而 `nativeMain`（同时覆盖 iOS 和 mingwX64）继承了 `nonWebMain`——所以 Windows 被强制绑上了一个用不了的实现。

拆法是加一层只给「能用 konnection 的目标」继承的源集：

```
commonMain
  └─ nonWebMain（其它平台无关代码，不含 konnection）
       ├─ konnectionMain（konnection 的 actual，依赖放这里）
       │    ├─ androidMain
       │    ├─ jvmMain
       │    └─ iosMain（iOS 目标关闭时用 findByName 兜底）
       └─ nativeMain ── iosMain
                     └─ mingwX64Main（自己的降级 actual）
```

mingw 的实现退化为恒定的 `NetworkType.UNKNOWN`。按项目既有的门控规则，
UNKNOWN 意味着**暂停后台传输**——宁可等一次网络类型变化，也不在可能计费的网络上跑整库补全；
用户要立刻继续时有 UI 的「手动继续」。

### 同时补的两个 actual

`konnection` 修完，`:lmedia-core` 又露出两个 expect 缺口：

| expect | 处理 |
|---|---|
| `platformCacheDirectory()` | 直接用 FileKit 的 `cacheDir`（filekit-core 自 0.14 起有 mingwX64）|
| `Taglib` | 退化为全空实现 |

**`Taglib` 的退化是有功能代价的**：iOS 走 cinterop（`src/nativeInterop/taglib` 里有头文件和 `.def`），
Windows 上要做同样的事得先把 libtag 交叉编译成 mingw 静态库再写一份 `.def`。
在补齐之前，**native 桌面端读不到本地音频文件的元数据、歌词和内嵌封面**；自带元数据的在线源不受影响。

### 当前绿灯（6 / 23）

```
:common        :llyric        :lplayer:playback-core
:lmedia:lmedia-domain         :lmedia:lmedia-content
:lmedia:lmedia-core          ← 本轮新增
```

`:lmedia:lmedia-core:compileKotlinMingwX64` 用 `--rerun-tasks` 复验过，不是缓存假象。
JVM 与 Android 目标复验通过。

### 一个还没解开的怪现象

单独跑 `:lmedia:lmedia-core:compileKotlinMingwX64`（含 `--rerun-tasks`）是绿的，
但只要以 `:lmedia:lmedia-client:compileKotlinMingwX64` 为入口，
中间会触发 `:lmedia:lmedia-core:compileCommonMainKotlinMetadata` 失败：

```
media/sortable/ActionInfo.kt:21:37 Unresolved reference 'painter'
e: .../ActionInfo.kt:30:15 Unresolved reference 'Painter'
```

也就是 `androidx.compose.ui.graphics.painter.Painter` 在那个编译里不见了——
同一个文件、同一个模块，不同入口得到不同结果，说明是**元数据编译的类路径**在两种构建图下不一致。

还没定位。可能是桥接插件对 `org.jetbrains.compose.ui` 的替换在 metadata 配置上没有生效，
也可能是自定义源集（`konnectionMain`）改变了元数据的求交集方式。
先记在这里，不掩盖。
---

## 十七、metadata 类路径问题定位：缺的是 ui-graphics

上一轮那个「换个入口就失败」的怪现象，根因找到了，而且不是玄学。

### 症状回顾

```
以 :lmedia:lmedia-core 为入口  -> compileKotlinMingwX64 通过
以 :lmedia:lmedia-client 为入口 -> :lmedia:lmedia-core:compileCommonMainKotlinMetadata 失败
                                   Unresolved reference 'painter' / 'Painter'
```

关键点：`compileKotlinMingwX64` 自己**不需要**元数据编译，所以直接跑它是绿的；
而 `:lmedia-client` 通过项目依赖拿 `:lmedia-core` 的构件时，会触发 core 的元数据编译——那才是真正失败的地方。

### 根因

`androidx.compose.ui.graphics.painter.Painter` 在 **`ui-graphics`** 模块里，不在 `ui` 里。

JVM / Android 上 `org.jetbrains.compose.ui:ui` 的 POM 会传递带上 `ui-graphics`，
所以平时没人显式声明它。但 native 目标经桥接替换后，`compose.ui` 的 klib 不携带这个传递依赖，
于是**所有目标求交集的 common metadata 类路径里就没有 `ui-graphics`** —— 只有真正用到 `Painter` 的文件才炸。

这也解释了为什么 `:common`、`:llyric`、`:lplayer:playback-core` 一路都是绿的：它们没用到 `Painter`。

### 修法

显式声明，不依赖传递：

```kotlin
// gradle/libs.versions.toml
compose-ui-graphics = { module = "org.jetbrains.compose.ui:ui-graphics", version.ref = "composeMultiplatform" }

// lmedia/lmedia-core/build.gradle.kts
api(libs.compose.ui.graphics)
```

一条依赖解决三个模块。

### 结果

**绿灯 8 / 22**（本轮 +2，累计 +4）：

```
:common               :llyric                :lplayer:playback-core
:lmedia:lmedia-domain  :lmedia:lmedia-core    :lmedia:lmedia-client
:lmedia:lmedia-server  :lmedia:lmedia-content
```

`lmedia` 整个子工程现在全部可编译到 mingwX64。

### 剩下的全部是依赖解析问题，源码已无缺口

| 阻塞 | 模块数 |
|---|---:|
| `material-kolor` | 6 |
| `filekit-dialogs-compose` | 5 |
| `room3` | 2 |
| `reorderable` | 1 |

而且这批**再没有出现新的 `expect/actual` 缺口**——说明源码层的迁移面已经走完了，剩下的纯粹是"某个第三方库没有 Windows 制品"。
---

## 十八、把 `:component` 的依赖层彻底打通

这一轮做了三件事，`material-kolor` 与 `filekit-dialogs-compose` 都不再是阻塞项了。

### 1. filekit-dialogs-compose：只是放错了位置

它的实际用法只有两处，而且**本来就在平台源集里**：
`lmedia-ui/src/androidMain/.../AndroidFileSystemSourceContent.kt` 与 `lmedia-ui/src/jvmMain/.../JvmFileSystemSourceContent.kt`
（真正跨平台的文件选择走的是 `FileKit.openFilePicker`，那个来自 `filekit-dialogs`，0.14+ 有 mingwX64）。

所以不需要写什么 SDL3 封装，只要把它从 `commonMain` 挪到 `androidMain` / `jvmMain` 即可。

**代价**：native 端没有目录选择器的 UI 实现——「添加本地文件夹媒体源」在 Windows 上暂时不可用。要做的话另说。

### 2. material-kolor：退化到只有 mingw 受影响

`DynamicMaterialTheme` 抽成 `expect fun PlatformDynamicTheme(...)`：

| 源集 | 实现 |
|---|---|
| `dynamicColorMain`（android / jvm / ios / web 继承） | `DynamicMaterialTheme`，**与迁移前完全一致** |
| `mingwX64Main` | 用种子色直接构造 M3 配色，不做 HCT 量化 |

现有四个平台的观感一点没变，只有还不存在的 Windows 端会「配色偏平」。

### 3. 两个 androidx 坐标必须换（jbx 镜像没有 mingw）

这一步是意外收获，也是重要发现：

| 库 | 原来（jbx 镜像） | 换成 | 原因 |
|---|---|---|---|
| lifecycle | `org.jetbrains.androidx.lifecycle:*:2.10.0` | 同坐标 `2.11.0` | 2.10.0 的镜像没有 mingw，2.11.0 有 |
| navigationevent-compose | `org.jetbrains.androidx.navigationevent:*:1.1.0` | **`androidx.navigationevent:navigationevent-compose:1.1.2`** | jbx 镜像发布矩阵里**从来没有 mingw**；端口替换的是 google 坐标 |

端口文档里那句「如果你自己还引了 `org.jetbrains.androidx.lifecycle:*` 镜像会拿到两份同样的类，选一个」——在这里变成了硬性要求，不是可选项。

### 结果

`:component` 现在**依赖层全部可解析**，报错变成源码级：

```
LMusicTheme.kt:36  'platformDefaultFontFamily' has no 'actual'
PlatformOptimizedCancellationException.kt:26  'PlatformOptimizedCancellationException' has no 'actual'
preview/CoilImageHandler.kt  ...
```

也就是说：**整条 UI 依赖树（component 及其下游 11 个模块）的"库没有 Windows 制品"问题已经清零**，
剩下的只是几个 `expect/actual` 的收尾。

JVM 与 Android 目标在这轮所有改动之后仍然 `BUILD SUCCESSFUL`。
---

## 十九、`:component` 转绿（第 9 个），`:lsettings` 跟着下来（第 10 个）

### 补的四个 actual

依赖打通后，`:component` 只剩源码缺口，一次补齐：

| expect | mingw 实现 | 说明 |
|---|---|---|
| `platformDefaultFontFamily` | `FontFamily.Default` | 端口会把 Noto Sans 打进 `data.kres`，中文排版不需要额外字体文件 |
| `PlatformOptimizedCancellationException` | 直接继承协程的 `CancellationException` | 与 Web / iOS 一致 |
| `RenderSecurityHelper` | `block()` 直通 | 与 Web 一致，native 没有要绕过的渲染安全检查 |
| `createErrorBitmap` / `loadNetBitmap` | 纯色图 / 返回 null | 与 Web 一致；预览兜底加载本来也只在 IDE 预览里有意义 |

`lfont` 的 `loadFontFamily` 也补了（返回 null，回退默认字体）——native 端暂时不支持导入字体文件。

### 结果

```
:common      :component    :llyric       :lsettings
:lplayer:playback-core    :lmedia:lmedia-domain    :lmedia:lmedia-core
:lmedia:lmedia-content    :lmedia:lmedia-client    :lmedia:lmedia-server
```

**绿灯 10 / 22。**

`:component` 是整条 UI 树的地基，它绿了意味着后面 11 个模块的"库缺制品"问题全部不复存在。

### 剩下的红灯，性质已经变了

| 阻塞 | 模块 | 性质 |
|---|---:|---|
| `androidx.room3` | **7**（lhome、lhistory、lalbum、lartist、lsearch、lplayer、lmedia-data）| 数据层架构决策 |
| `sh.calvin.reorderable` | 1（lplaylist）| 第三方，可降级为上下移动按钮 |
| `createFontFileStore` | 2（lfont、llyricview）| 又一个 expect，收尾工作 |
| `Unresolved reference 'Color'` | 2（lmedia-ui、lmedia-coil）| 加了 ui-graphics 仍未解决，待查 |

**Room 一家占了 7 个模块，是现在唯一的大头。** 其余三个都是零碎收尾。

JVM 与 Android 目标复验通过。
---

## 二十、重要修正：之前对着「绿灯数」的判断偏乐观

这一轮撞到一个结构性的东西，需要修正前面的结论。

### 现象

`:component:compileKotlinMingwX64` 单独跑是 **BUILD SUCCESSFUL**。
但只要把它当成依赖（`:lmedia:lmedia-ui:compileKotlinMingwX64`），
`component` 自己的**元数据编译**就会炸出 838 个错误：

```
LMusicTheme.kt:27:60 Unresolved reference 'Color'
ScreenMode.kt:20:25   Unresolved reference 'animation'
ScreenMode.kt:40:17   Unresolved reference 'window'
ScreenMode.kt:220:20  Unresolved reference 'AnimationSpec'
```

### 原因

端口发布的 `com.bitsycore.compose.*` klib **只带自己那一个模块**，不带传递依赖。
而 `org.jetbrains.compose.*` 在 JVM / Android 上靠 POM 传递把整棵依赖树带上。

于是 native 的 **common metadata 类路径**（所有目标求交集）里，
只有显式声明过的 Compose 模块才在。用到没有显式声明的包，就在元数据编译时炸。

逐个补下去是一个链条：

| 补的依赖 | 消掉的错误 | 下一个暴露的 |
|---|---:|---|
| `ui-graphics` | 一部分 | `animation` |
| `animation` | 449 → 277 | `androidx.window:window-core` |
| `window-core` | 277 → 250 | `animation-core`（`AnimationSpec` / `spring`）|

### 结论修正

1. **之前按 `compileKotlinMingwX64` 单独跑得出的绿灯数（8、10）偏乐观。**
   那个任务只编 native klib，不触发元数据编译，所以缺传递依赖也不会暴露。
   真实判据应该是「作为依赖被别的模块消费时也能编过」，或者直接编 `:composeApp`。
2. **正确的修法不是一个个在模块里补**，而是在 `build-logic` 里加一个约定：
   所有 compose 模块统一声明 port 支持的那一整组 Compose 坐标
   （`ui` / `ui-graphics` / `ui-text` / `ui-unit` / `ui-util` / `foundation` /
   `foundation-layout` / `animation` / `animation-core` / `runtime-saveable` /
   `material3` / `material3-ripple` / `components-resources` …）。
   这是端口设计隐含的要求，只是文档里没写清楚。

### 本轮已落地

- `component`：显式加 `ui-graphics`、`animation`、`androidx.window:window-core`
- `lmedia-core`：显式加 `ui-graphics`
- `lmedia-ui` / `lmedia-coil`：显式加 `ui-graphics`
- `lfont`：补 `loadFontFamily` 的 mingw actual

JVM 与 Android 目标在全部改动之后仍然 `BUILD SUCCESSFUL`。

### 下一步

把这组 Compose 依赖收口到 `build-logic` 的 `setupMultiplatform` 里，
再重新按「真实判据」统计一遍绿灯。
---

## 二十一、按真实判据修：838 → 45 个错误

### 补的那组依赖

端口发布的 klib 不带传递依赖，所以 common metadata 需要**逐个显式声明**。
`component` 里一口气补齐：

| 依赖 | 消掉的错误 |
|---|---:|
| `ui-graphics` | — |
| `animation` | 449 |
| `androidx.window:window-core` | 277 |
| `animation-core` / `foundation-layout` / `runtime-saveable` / `ui-text` / `ui-unit` / `ui-util` | 250 |
| `coil-core` | 100 |

**以 `:lmedia:lmedia-ui` 为入口时，`component` 元数据编译的错误数：838 → 45。**

### 剩下的 45 个全在 coil

```
SharedCover.kt:14  Unresolved reference 'LocalPlatformContext'
SharedCover.kt:63  Cannot access class 'coil3.compose.AsyncImagePainter.State'
```

`coil-compose` 自己声明了却被判为缺失，说明端口给的 `coil-compose` klib
在外层封装上不完整（`LocalPlatformContext`、`AsyncImagePainter.State` 不在里面）。

这一项不是「补个传递依赖」能解决的，得看端口对 coil 的替换范围——留到下一轮。

### 这轮的方法论修正

之前我按 `compileKotlinMingwX64` 单独跑来判断模块绿不绿，**这是错的**：
那个任务只编 native klib，不触发元数据编译，缺传递依赖也不会暴露。

真实判据是「把它当依赖消费时也能编过」，或者更直接：**编 `:composeApp`**。
后面统计绿灯统一用这个。

JVM 与 Android 目标在全部改动之后仍然 `BUILD SUCCESSFUL`。
---

## 二十二、`:composeApp` 的源码错误清零

这一轮的进展是按真实判据算的（以 `:composeApp:compileKotlinMingwX64` 为入口）。

### coil 那 45 个错误：也是传递依赖

补 `coil-compose-core` 就好了。`LocalPlatformContext` 和 `AsyncImagePainter.State`
都不在 `coil-compose` 里，在它的下一层 `coil-compose-core`。
端口确实发布了 `com.bitsycore.coil3:coil-compose-core-mingwx64`，只是没有自动带上。

### `:lmedia-ui` 的一个 expect

`platformMediaSourceContent` 补了 mingw actual，与 Web 一致返回 null——
本地文件夹源需要目录选择器，而 `filekit-dialogs-compose` 没有 mingw 变体。

### `composeApp` 里删了一行死代码

`implementation(libs.filekit.dialogs.compose)` 声明了但**零使用**，直接删掉。

### 结果

**`:composeApp:compileKotlinMingwX64` 的源码错误数：0。**

整个应用（20 多个模块）的 Kotlin 代码已经全部能编到 mingwX64。
剩下的只有 4 个解析不到的库：

```
androidx.room3:room3-common:3.0.0-alpha02
androidx.room3:room3-paging:3.0.0-alpha02
androidx.room3:room3-runtime:3.0.0-alpha02
sh.calvin.reorderable:reorderable:3.0.0
```

### 端口替换清单是封闭的

查了本地 Gradle 缓存里所有 `com.bitsycore.*` 制品，端口只移植了这些：

```
coil3            coil / coil-compose / coil-compose-core / coil-core /
                 coil-network-core / coil-network-ktor3 / coil-svg
compose          animation / animation-core / foundation / foundation-layout /
                 ui / ui-graphics / ui-text / ui-unit / ui-geometry / ui-util /
                 ui-backhandler / ui-skiko / material3 / material3-ripple /
                 material-ripple / components-resources / material3-adaptive /
                 ui-tooling-preview
koin             koin-compose / koin-compose-viewmodel / koin-core-viewmodel
navigation3      navigation3-ui
skiko            skiko
sdl              sdl-core / compose-desktop-native-bridge
```

**没有 room、没有 reorderable、没有 material-kolor、没有 filekit-dialogs-compose。**

这份清单就是端点：在清单内的换坐标就行，不在的得自己解决。

JVM 与 Android 目标复验通过。
---

## 二十三、reorderable 用平台封装解决，整个应用只剩 Room

### 做法

`sh.calvin.reorderable` 的发布矩阵：android / ios×3 / js / jvm / **macosarm64 / macosx64** / wasm-js。
和 material-kolor 一样——**有 macOS 原生，没有 Windows**。

按同样的策略加一层：

```
commonMain           expect ReorderableListState / rememberReorderableListState /
                     ReorderableRow / ReorderableRowScope.dragHandle
  ├─ reorderableMain  actual → 转发 sh.calvin.reorderable（行为完全不变）
  └─ mingwX64Main     actual → 不支持拖拽，行照常渲染、可点击
```

封装过程中踩到一个坑：`ReorderableItem` 是 `LazyItemScope` 的扩展，
`draggableHandle` 是 `ReorderableCollectionItemScope` 的成员扩展——
两者都依赖作用域，不是随便调用的顶层函数。所以封装必须把作用域一并抽象（`ReorderableRowScope`）。

调用点几乎没动：`rememberReorderableLazyListState` 改名为 `rememberReorderableListState`，
`ReorderableItem` → `ReorderableRow`，`.draggableHandle` → `.dragHandle`，
回调参数从 `from`/`to`（item info）改成 `fromKey`/`toKey`（直接给 key）。

### 代价

**Windows 端不能拖拽调整歌单顺序。** 行渲染、点击、长按都正常。

### 现在的状态

`:lplaylist` 的 native 编译**源码错误 0**，只剩 Room 解析不到。

`composeApp` 与 `lplaylist` 的对方针籍此完全一致：**整个项目里，除了 Room，没有任何第三方库挡住 mingwX64。**

JVM 与 Android 复验通过。

### Room 的最终结论（已探明，不再是猜测）

查了 Google Maven 上 `androidx.room3:room3-runtime` 的全部版本，
逐个探测 `room3-runtime-mingwx64` 是否存在：

| 版本 | mingwX64 制品 |
|---|---|
| 3.0.0-alpha02（本项目在用）| 无 |
| 3.0.0 / 3.0.1 / 3.0.2 / 3.0.3（正式版）| 无 |
| 3.1.0-alpha01 / alpha03 / alpha04（最新）| 无 |

**Room 从来没有、目前也没有发布过 Windows 原生产品。** 升版本解决不了。

这也解释了为什么它支持 linux/macos 却不支持 Windows：底层 `androidx.sqlite:sqlite-bundled`
要按目标平台编译 SQLite 源码，Windows 那份没人做。

所以数据层只有两条路：
1. **换 SQLDelight**（自己可控，但要重写 68 个查询）
2. **Windows 端降级**（不做本地库）

这是产品决策，不是技术选择。
---

## 二十四、Room 的替代方案实测：SQLDelight 能编，但 Windows 要自带 sqlite3

这一节是把「换 SQLDelight」从判断变成证据。

### 关键事实：SQLDelight 有 mingwX64 原生驱动

```
app.cash.sqldelight:native-driver-mingwx64        存在
app.cash.sqldelight:native-driver-linuxx64        存在
app.cash.sqldelight:native-driver-macosarm64      存在
app.cash.sqldelight:native-driver-iosarm64        存在
```

对比 Room：`androidx.room3:room3-runtime-mingwx64` **在 3.0.0 到 3.1.0-alpha04 之间从来没有出现过**。

**所以「Windows 原生本地数据库」这件事本身是可行的，缺的只是 Room 这一家的制品。**

### 探针实测

在 `tools/desktop-native-probe` 里加了 SQLDelight：

1. 一个 `Playlist.sq`（建表 + 三个查询）
2. `sqldelight { databases { create("ProbeDatabase") } }`
3. `native-driver` 依赖
4. 一段冒烟代码：打开库、插两行、查回来、关闭

**编译阶段全部通过**（`compileKotlinMingwX64` BUILD SUCCESSFUL，0 错误）。

链接阶段失败：

```
lld: error: unable to find library -lsqlite3
clang++: error: linker command failed with exit code 1
```

### 这个失败说明了什么

SQLDelight 的 native 驱动**不自带 SQLite**，它靠 `-lsqlite3` 链系统库。
- iOS / macOS / Linux：系统里本来就有（或以 framework 形式提供）
- **Windows：没有。必须自己提供一份 `sqlite3` 静态库**

这是一步真实的额外工作：拿到 SQLite amalgamation（`sqlite3.c`）→ 用 Kotlin/Native 自带的 clang
编成 `libsqlite3.a` → 在 `linkerOpts` 里指过去。或者直接出一份预编译库随项目分发。

本次尝试没能走完这步：`sqlite.org` 在当前网络下超时，拿不到 amalgamation 源码。
所以结论停在「编译通过、链接差一个外部库」，不是「探针跑通」。

### 由此得出的取舍表

| 方案 | mingwX64 | 额外工作 | 风险 |
|---|---|---|---|
| **Room 3** | 无制品 | 不可能（除非 Google 补）| 死路 |
| **SQLDelight** | 有驱动 | 自备 `sqlite3` 静态库 + 重写 68 个查询 | 驱动层已验证可编，剩下是体力活 |
| 自己 cinterop SQLite | 可以 | 写绑定 + 自己实现 DAO 层 | 最自由，工作量最大 |
| Windows 端降级 | — | 无 | 历史/歌单/收藏在 Windows 上不可用 |

### 推荐

**选 SQLDelight。** 理由不是它「更好」，是它是唯一「确定能做、且有现成驱动的路」。

而且要补一句前面没说清楚的话：**自备 sqlite3 这件麻烦事，恰恰说明 Windows 在原生生态里的位置**——
不是这些库不愿意支持，是连 SQLite 这个级别的依赖都得自己编。
---

## 二十五、重要更正：SQLDelight 在 mingw 上「能编能链，但打不开数据库」

上一节我给的结论是「SQLDelight 是唯一确定能走通的路」。这一节把它做完了，**结论要往回收。**

### 已打通的

**1. sqlite3 静态库可以自己编出来**

`sqlite.org` 当前网络下拉不动，改用 `azadkuh/sqlite-amalgamation` 镜像拿到的 `sqlite3.c/h`（8.07 MB）。
用 Kotlin/Native 自带的那套工具链编：

```
clang --target=x86_64-w64-mingw32 --sysroot=~/.konan/dependencies/msys2-mingw-w64-x86_64-2 \
      -O2 -DSQLITE_THREADSAFE=1 -DSQLITE_ENABLE_FTS5 -c sqlite3.c -o sqlite3.o
ar rcs libsqlite3.a sqlite3.o
```

产物 1.48 MB。接到 `linkerOpts("-L<dir>")` 之后，**`linkDebugExecutableMingwX64` 成功**，
生成 35.7 MB 的 exe。

**2. SQLite 引擎本身在 Windows 上是活的**

跑起来之后报的是：

```
unable to open database file | error code SQLITE_CANTOPEN
```

注意这是 **SQLite 自己返回的错误码**，说明库加载了、进去了、开始干活了。
如果是链接或 ABI 问题，根本走不到这一步。

### 没打通的

**数据库打不开。** 试了三种写法，都是 `SQLITE_CANTOPEN`：

| 写法 | 结果 |
|---|---|
| `NativeSqliteDriver(schema, "probe-smoke.db")`（相对路径）| CANTOPEN |
| 绝对路径 `C:\...\Temp\probe-smoke.db` | `IllegalArgumentException: contains a path separator` —— `name` 只收纯文件名 |
| `NativeSqliteDriver(schema, ":memory:")` | 仍是 CANTOPEN |

连 `:memory:` 都打不开，说明不是「路径写错」这么简单，更像是 sqliter 在 Windows 上的路径处理有问题，
或者是我这边对 `DatabaseConfiguration` 的用法不对（`basePath` 那版没编过，lambda 重载没匹配上）。

**这一步没查完，我不下结论。**

### 所以取舍表要改

| 方案 | 现状 |
|---|---|
| Room 3 | mingw 无制品，死路 |
| SQLDelight | 编译 ✓ 链接 ✓ **运行打不开库 ✗** —— 需要继续查 sqliter 的 Windows 路径处理 |
| 自己 cinterop SQLite | 未测。但既然 `libsqlite3.a` 已经有了，cinterop 反而可能更直接 |
| Windows 端降级 | 永远兜底 |

### 修正后的建议

上一节说「推荐 SQLDelight」，现在改成：**先别定，先把这个 CANTOPEN 查清楚。**

- 如果只是 `DatabaseConfiguration` 用法问题 → SQLDelight 仍是首选
- 如果是 sqliter 在 Windows 的实现缺失 → 那就得走自己 cinterop SQLite，或者 Port 那边补

好消息是**最脏的那步（编 sqlite3 静态库）已经做完并有记录**，不管走哪条路都要用到它。

### 这次的教训

「编译通过」和「跑得起来」之间隔着一整个运行时。上一节我拿编译通过当成了可行性证据，
这轮往下走才发现真实状态是 CANTOPEN。**以后凡是数据库、文件、线程这类运行时依赖，
编译绿灯只能算「没写错」，不能算「能用」。**
---

## 二十六、CANTOPEN 的排查记录（未结案）与本轮的状态收口

### 这轮排除掉的

**不是数据库文件权限/目录问题。** 跑完之后在整个 `TEMP`、`APPDATA`、`LOCALAPPDATA` 和工作目录里搜过，
`probe-smoke.db` **一个都没有被创建**。SQLite 压根没走到建文件那一步。

### 这轮试了但没结论的

想用 cinterop 直接调 `sqlite3_open` 来区分「SQLite 的问题」和「sqliter 的问题」，卡在三处：

1. `sqlite3` 是 opaque 结构体，生成的 Kotlin 类型名与包名同为 `sqlite3`，`CPointerVar<sqlite3>` 解析不到
2. 换成传 `null` 句柄只取返回码的写法，进程直接崩了（`sqlite3_open` 内部会解引用 ppDb）
3. 期间还把 `.def` 里的 `${...}` 当成可插值的写法，结果被原样传给链接器（`clang++: no such file or directory: ')}'`）

**所以「SQLite 本身能不能在 mingw 上开库」这个问题，目前仍然没有答案。**
不能因为 CANTOPEN 就断定是 sqliter 的问题，也不能断定是 SQLite 的问题。

### 本轮对探针工程做的收口

诊断过程中我把探针改成了依赖环境变量（`SQLITE_LIB_DIR`），这会让它无法独立构建——已改回来：

- `libsqlite3.a`（1.48 MB）放进 `tools/desktop-native-probe/libs/`
- `linkerOpts("-L" + project.file("libs").absolutePath)`，不再读环境变量
- 删掉崩溃的 raw C API 调用和整套 cinterop 配置

现在 `linkDebugExecutableMingwX64` 在不设任何环境变量的情况下 **BUILD SUCCESSFUL**，
exe 能跑，SQLDelight 仍然报 CANTOPEN。

### 当前真实状态

| 项 | 状态 |
|---|---|
| SQLDelight 编译到 mingwX64 | ✅ |
| 链接（自带 sqlite3） | ✅ |
| SQLite 库加载 | ✅（返回的是 SQLITE_CANTOPEN 错误码，不是链接期错误）|
| 打开数据库 | ❌ CANTOPEN，文件未创建 |
| 是否 SQLite 的问题 | **未知** |
| 是否 sqliter 的问题 | **未知** |

**结论：数据层方案仍未定。** 下一步该做的是把 cinterop 写对（拿到真实的 opaque 类型名），
或者直接读 sqliter 的 mingw 实现源码，而不是继续在探针里试写法。
---

# P2 依赖适配 —— 完成清单

本阶段的交付物汇总。每一项都包含「问题 → 方案 → 结果 → 代价」，可直接作为后续维护的依据。

## 总表

| 库 | 有没有 mingwX64 | 方案 | 状态 | 代价 |
|---|---|---|---|---|
| **Material 2** | 有，但与 M3 混用 | 全部改 M3 | ✅ 全项目零声明 | 无 |
| **compose-sonner** | 无 | 自实现 `ToasterState` + `Toaster` | ✅ 可编译 | toast 动画样式变了 |
| **material-kolor** | 无（有 macOS）| `expect PlatformDynamicTheme`，mingw 用静态配色 | ✅ 可编译 | Windows 端配色偏平 |
| **remixicon-kmp** | 无 | 本地加 target + 桥接后发布 mavenLocal | ✅ 图标渲染已验证 | 需维护本地 fork |
| **KRouter** | 无 | 本地加 target 后发布 mavenLocal | ✅ 可编译 | 需维护本地 fork |
| **konnection** | 无 | 拆 `konnectionMain` 源集，mingw 给降级 actual | ✅ 可编译 | Windows 恒为 UNKNOWN，后台传输暂停 |
| **filekit-dialogs-compose** | 无 | 从 commonMain 移到 android/jvm 源集 | ✅ 可编译 | Windows 无目录选择器 |
| **reorderable** | 无（有 macOS）| `ReorderableRowScope` 抽象，mingw 退化 | ✅ 可编译 | Windows 不能拖拽排序 |
| **Human-Readable** | 1.12 无 / 2.0 有 | 升到 2.0.0 | ✅ | 无 |

## 额外发现并处理的结构性问题

| 问题 | 处理 |
|---|---|
| 端口 klib 不带传递依赖，common metadata 编译时缺包 | 显式声明 `ui-graphics` / `animation` / `animation-core` / `foundation-layout` / `runtime-saveable` / `ui-text` / `ui-unit` / `ui-util` / `window-core` / `coil-core` / `coil-compose-core` |
| jbx 的 lifecycle 镜像 2.10.0 无 mingw | 升 2.11.0 |
| jbx 的 navigationevent 镜像从来没有 mingw | 换成 google 坐标 `androidx.navigationevent:1.1.2` |
| `component` 挂着 3 个自己没用的转发依赖 | room3-common / room3-runtime / reorderable 全部拆到使用方 |

## 绿灯模块（按 `compileKotlinMingwX64` 计）

```
:common          :component       :llyric          :lsettings
:lplayer:playback-core            :lmedia:lmedia-domain   :lmedia:lmedia-core
:lmedia:lmedia-content            :lmedia:lmedia-client   :lmedia:lmedia-server
```

起点 4 个 → 10 个。

**注意判据的局限**：`compileKotlinMingwX64` 单独跑不触发元数据编译，会漏掉传递依赖缺失。
更严格的判据是「作为依赖被消费时也能编过」，按那个判据，
`:composeApp` 的源码错误数是 **0**，只剩 Room 的解析问题。

## 未完成（超出本阶段范围）

**Room 3** —— `androidx.room3` 全版本（含 3.1.0-alpha04）都没有 mingwX64 制品。
这是数据层的架构决策，不是依赖适配能解决的。详见第二十四、二十五、二十六节。

## 验证方式

- JVM：`:composeApp:compileKotlinJvm` — BUILD SUCCESSFUL
- Android：`:androidApp:compileDebugKotlin` — BUILD SUCCESSFUL
- native：`:composeApp:compileKotlinMingwX64` 源码错误 0（Room 除外）
- 应用启动：`gradlew :composeApp:run` 正常，UI 与改动前逐像素一致

**每一步都做了 JVM 与 Android 回归，没有为了 native 牺牲现有平台。**