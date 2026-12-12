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
| `Taglib` | 最初为空实现，现已通过 Windows x64 C ABI 接入 |

Windows 版与 JVM 桌面版复用本地文件夹媒体源和选目录界面。Windows 使用宽字符路径读取标签、歌词和封面。共享头文件与 iOS、Windows 的平台产物分开存放，构建时把同一批次的三个 DLL 复制到可执行文件旁。二进制来源见 [Windows TagLib](../lmedia/lmedia-core/src/nativeInterop/taglib/mingwX64/README.md)。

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
| **material-kolor** | 4.0.4 由插件补 Windows 目标 | 从上游源码编译 material-kolor 和 material-color-utilities | Windows 实测从封面提取主色，生成亮、暗两套配色 | 升级时同步核对两个模块及 Poko 编译插件 |
| **remixicon-kmp** | 0.0.5 有 | 从 Maven Central 使用官方 Windows 变体及图标资源 | 已在 Windows 测试窗口绘制播放图标 | 随上游版本升级 |
| **KRouter** | 0.0.10 有 | 从 Maven Central 使用官方 Windows 变体 | 已接入 | 随上游版本升级 |
| **konnection** | 无 | 根项目应用 `com.lalilu.target-overrides`，`lmedia-core` 在 `commonMain` 声明原依赖 | Windows 实机识别为以太网并放行后台传输 | 每个库版本维护一份 Windows actual。Web 保留 UNKNOWN |
| **filekit-dialogs-compose** | 0.17.1 由插件补 Windows 目标 | 编译上游 Compose 封装，调用官方 Windows 对话框 | 已接入目录选择器 | 维护 Windows 对话框设置的 actual |
| **reorderable** | 3.0.0 由插件补 Windows 目标 | 在 Windows 编译上游拖动手势和排序实现 | Windows 实测拖过两行，松手后顺序正确 | 升级时核对上游依赖 |
| **Human-Readable** | 1.12 无 / 2.0 有 | 升到 2.0.0 | ✅ | 无 |

### 给已有依赖补一个 Native target

后续新增或升级适配时，请参照 [Target Overrides 使用指南](../target-overrides/README.md)，其中给出了验证 Windows 和 JVM 分别选中哪个实现的命令。

根 `settings.gradle.kts` 应用一次 `com.lalilu.target-overrides-discovery`。Gradle 同步时会把 `target-overrides/<Maven group>/<artifact>/<version>/` 下带 `build.gradle.kts` 或 `build.gradle` 的目录自动注册为子模块。每个库版本对应一个模块，可以包含多个 Native 目标。新增库或版本只需添加目录和文件。

适配模块使用标准 KMP 源码布局。例如 Konnection 的 Windows 实现放在 `src/mingwX64Main/kotlin/dev/tmapps/konnection/Konnection.windows.kt`，Win32 绑定放在 `src/nativeInterop/mingwX64/`。模块的构建脚本声明目标及其编译依赖。开启 `lalilu.enable.native.desktop` 时，根项目插件从对应版本的 Maven `sources.jar` 提取 `commonMain/` 和显式选用的上游共享源集，与本地实现一起编译。升级版本时需要重新核对上游源码和 API。

新增适配模块时，和 Konnection 一样用 `enableTargetOverrides` 控制模块内的 Kotlin 插件和目标。在 Android Studio 或 IntelliJ IDEA 中执行一次 Gradle 同步，即可编辑适配模块。同步会启用该模块的 Kotlin 目标，并把上游公共源码注册为 `commonMain` 的生成源码。应用本身的 Windows 构建仍由 `lalilu.enable.native.desktop` 控制。

业务模块仍然使用 `implementation(libs.konnection)`。直接或间接依赖这个库的 Windows 模块共用该实现。Android、JVM 和 iOS 解析上游变体。Konnection 1.4.4 没有 Wasm 变体，因此 `lmedia-core` 的 Web 网络门控保留原来的回退，调用 Konnection 的代码放在共享的 `nonWebMain`。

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
---

## 二十七、缩放拉伸的根因与修复路线（五路调研汇总）

### 根因（代码级证据，已推翻我们之前的猜测）

**不是「表面重建导致旧帧拉伸」，也不是「等下一轮才画」。**

`onResizedEvent()` 和 `renderFrame()` 在**同一次循环迭代**里（`ComposeWindow.kt:279` 派发事件，`:341` 渲染）。

真实的空窗是：**一次 present 到下一次 present 之间**。
- `SDL_SetWindowSize` 一调用，客户区立刻是新尺寸（`NativeWindowSdl.kt:69-70`）
- 但新帧要等一整轮 recompose/measure/draw **再加一次 vsync 阻塞的 swap**（`Sdl3Backend.kt:168` GL swap interval = 1）
- 这段里合成器只能把上一帧按新客户区拉伸

端口侧代码事实：
- 默认后端是 **OpenGL**（`PlatformGpu.kt:20`），不是 CPU
- resize **不重建**任何东西；重建发生在 `renderFrame()` 里（`WindowInstance.kt:701-702`）
- 没有用 `SDL_SetRenderLogicalPresentation` / `SDL_RenderSetLogicalSize`（零命中）
- 保留旧内容：零（`SkiaRenderBackend.kt:83` 每帧 `canvas.clear(深灰)`）

### 一个真实的代码级拉伸（只在 CPU 后端）

`SkiaSurfaceBridge.kt:80`：
```kotlin
SDL_RenderTexture(vRenderer, vTexture, null, null)  // dst=null = 铺满整个 target
```
稳态下 1:1 看不出来；尺寸一差就拉伸。**所以 CPU 后端比默认的 GL 后端更差**，不能作为退路。

### 修复候选（按性价比排序）

| # | 方案 | 位置 | 效果 | 成本 |
|---|---|---|---|---|
| 1 | **拖拽期间临时关 vsync** | `:compose:ui:ui`（`Sdl3Backend.kt:168/193`）| 砍掉空窗里最大的一块（≤16.7ms） | 需编 `:ui`（vendor sync ~1400 文件）|
| 2 | 每批 resize 事件后立刻 present | `:desktop-native-window`（`ComposeWindow.kt` / `WindowInstance.kt`）| 缩短事件到 present 的距离 | 低（只需编 window，12 个文件）|
| 3 | CPU 路径 dstrect 不再传 null | `:ui`（`SkiaSurfaceBridge.kt:80`）| 修掉该路径的代码级拉伸 | 中 |
| 4 | 保留旧帧贴新表面 | `:ui` / `:desktop-native-window` | **无效**：合成器缩的是整个表面 | — |

### 关键发现：不必编整个端口

端口全编需要 SDL 源码（cmake + mingw g++）和 5 个上游仓库 vendor sync（数 GB）。但：

- **`desktop-native-window` 这个 module 零 vendor 依赖**（只有 12 个 .kt）
- 可以用一个**独立的最小 Gradle 工程**，把它的源码目录当源集，依赖直接用已发布的 `com.bitsycore.compose.ui:ui:1.13.0-2` 等 klib
- 产物用**同一个版本号** `1.13.0-2` 发布到 mavenLocal
- 主工程 `settings.gradle.kts` 里 **mavenLocal 排在 bitsycore 之前**（D 节已核），所以同坐标同版本会被我们的产物顶掉，**不用改主工程任何配置**，回滚只需删 mavenLocal 里那个目录

成本：冷 5~10 分钟，热 1~3 分钟。

想改 `:ui`（vsync 那条）则要 vendor sync，成本上一个量级（sync 10~30 分钟 + 编译 10~25 分钟）。

### 下一步

1. 先按「最小工程」把 `desktop-native-window` 编通，验证链路（改一行、发布、主工程吃到）
2. 在上面实现方案 2，实测
3. 若不够，再上 `:ui` 做方案 1（vsync 开关）
### 二十八、vsync 修复的 A/B 实测结果：无效

给端口加了 `[LMUSIC_LATENCY]` 统计：记录「resize 事件 → 该帧 present」的耗时，
每次缩放会话结束时打印 n / avg / max。

| 组 | 样本 | avg | max |
|---|---:|---:|---:|
| `vsyncFixEnabled = true`（关 vsync） | 15 | 15ms | 17ms |
| `vsyncFixEnabled = false`（原版） | 16 | 11ms | 24ms |

**关闭 vsync 没有降低延迟**，平均反而略高。结论：空窗里的大头不是 vsync 等待，
而是渲染管线本身（两次协程 yield → 快照应用 → 重组 → 布局 → 绘制 → present）。

代码里的 `vsyncFixEnabled` 已置 false，统计与开关保留（后续改动能直接量化对比）。

补丁：`docs/patches/desktop-native-window-latency.patch`

### 二十九、为什么「调时序」都无效，以及真正的解法

只要「窗口尺寸先变、内容后到」，合成器就会把上一帧拉伸到新客户区。
窗口 resize 是 OS 同步生效的，而内容呈现是异步的，两者之间必然有 gap。

我们试过并且都失败的：
- 限流写入（60Hz）→ 只降低频率，不消 gap
- 帧对齐（pending rect + 帧循环）→ 无效
- 拖动预览 + 松手提交 → 松手那一帧仍然拉伸
- 缩放期关 vsync → 延迟没降（本轮实测）

**唯一能真正消除的结构**：让「内容按新尺寸画好」发生在「窗口尺寸改变」之前。
即：
1. 先把下一帧按**目标尺寸**渲染到离屏表面
2. 再 `SDL_SetWindowSize(目标)`
3. 同一帧内把离屏结果 blit 到窗口并 present

这样 gap 只剩一次 blit（~1ms 量级），远小于一个刷新周期，肉眼不可见。

端口的 CPU 路径（`SkiaSurfaceBridge`）本来就是「Skia 画到离屏像素缓冲 → 上传纹理 → 呈现」，
天然支持这个结构，只是当前顺序是「先 resize 表面、再画」。

**代价**：`SkiaSurfaceBridge` / `SkiaRenderBackend` / `Sdl3Backend` 都在 `:compose:ui:ui`
（894 个 vendor 文件），需要走 vendor sync 才能编（10~30 分钟 sync + 10~25 分钟编译）。
比我们现在只编 `desktop-native-window`（12 个文件，3 秒）贵一个量级，但可行。

### 三十、当前状态

- 自编译链路：已验证可用（window 模块 3 秒发布）
- 量化手段：`[LMUSIC_LATENCY]` 日志，每次改动可对比 n/avg/max
- 已排除：vsync 假设、帧对齐、限流、松手提交
- 待做：离屏渲染 + 原子 resize/present（需要编 `:ui`）
### 三十一、:ui 编译链路已打通（关键解锁）

端口 `:compose:ui:ui` 现在可以本地编译并发布：**首次 1 分钟、发布 5 秒、主工程链接 2m36s**。

打通过程：
1. vendor sync 8 个 ui 模块（614 个文件）
   `ui=311 ui-graphics=118 ui-text=109 ui-skiko=36 ui-unit=17 ui-util=9 ui-geometry=8 ui-backhandler=6`
2. 绕开 SDL 源码编译：根 build 注入依赖替换
   `substitute(project(":sdl:sdl-core")).using(module("com.bitsycore.compose.sdl:sdl-core:1.13.0-2"))`
3. 修仓库解析：`maven.bitsycore.com` 原本只对 `com.bitsycore.skiko` 开放，
   且 `includeGroup` 是精确匹配，`com.bitsycore.compose.sdl` 匹配不上
   `com.bitsycore.compose`。改用 `includeGroupByRegex("com\\.bitsycore\\.compose(\\..*)?")`。
4. 构建要 `--no-configuration-cache`（otherwise 配置缓存会复用旧的仓库解析结果）。

现在 `SkiaGLBridge` / `SkiaSurfaceBridge` / `Sdl3Backend` / `SkiaRenderBackend` 全部可改。

### 三十二、结构修复的详细设计（待实现）

**目标**：消除「SetWindowSize 之后、新帧 present 之前」的空窗。

**方案 A（GL 路径，首选）**：`SkiaGLBridge` 改为离屏渲染 + 原子呈现
1. `ensureSize(w,h)`：不包装窗口默认 FBO，改为创建/复用 `w×h` 的离屏表面
2. `canvas`：指向离屏表面
3. `present()`：
   - `flushAndSubmit()` → `makeImageSnapshot()`
   - `SDL_SetWindowSize(window, w, h)`      ← 窗口此刻才变
   - 在 fb 0 上建新 Surface，`drawImage(snapshot, 0, 0)` 1:1 贴
   - `flushAndSubmit()` → `SDL_GL_SwapWindow`
   
   全程只用 Skia 已有 API（`Surface.makeFromBackendRenderTarget` / `BackendRenderTarget.makeGL`
   在现 ensureSize 里就在用），**不需要额外 GL 函数**。

**方案 B（CPU 路径，更简单）**：`SkiaSurfaceBridge` 天然就是离屏（Skia 画到像素缓冲再上传纹理），
只要把 `ensureSize` 用的尺寸从「窗口当前尺寸」换成「目标尺寸」，并在 `present()` 里
`SDL_SetWindowSize` 之后再 `UpdateTexture` + `RenderPresent` 即可。
代价：CPU 光栅在 4K 下更慢，且该路径的 `SDL_RenderTexture(dst=null)` 要一并改成显式 rect。

**共同前置**：应用侧不再直接 `SDL_SetWindowSize`，而是把目标尺寸传给端口
（新增 `ComposeNativeWindow.requestSurfaceSize(w,h)`），由桥在 present 时统一施加。

此阶段的假设是把改尺寸和换帧尽量靠近就能消除变形。下两节记录了实现与桌面采样结果。

### 三十三、OpenGL 离屏渲染实验（2ff9e502）

**实现**（`SkiaGLBridge.kt`，`:ui`）：
```kotlin
// ensureSize：不再包窗口默认 FBO，改为离屏渲染目标
Surface.makeRenderTarget(context, false, ImageInfo(w, h, RGBA_8888, PREMUL))

// present：截图 → 改窗口尺寸 → 1:1 贴到 fb0 → swap
val img = surface.makeImageSnapshot()
if (mWidth != mAppliedWidth || mHeight != mAppliedHeight) {
    SDL_SetWindowSize(window, mWidth, mHeight)
    mAppliedWidth = mWidth; mAppliedHeight = mHeight
}
fbSurface.canvas.drawImage(img, 0f, 0f, null)
SDL_GL_SwapWindow(window)
```

**配套**：
- 新增 `SdlResizeRequest`（`:ui`）：应用侧只登记目标尺寸，不直接改窗口
- `WindowInstance.renderFrame`：有待决尺寸时按它渲染（窗口仍是旧尺寸 → 不拉伸）
- `NativeWindowSdl.applyWindowRectPx`：位置立刻改，尺寸走 `SdlResizeRequest`
- 外部尺寸变化（最大化/还原）优先：`onResizedEvent` 里与待决尺寸不一致时清空待决

**关键坑**：待决尺寸**不能**在 present 后清空。清空会让下一帧退回旧窗口尺寸，
和拖拽请求互相打架，表现为「拖 180px 只增长 72px」。改成待决尺寸一直有效，
直到被下一个请求替换，比例立刻变成 1:1。

**实测（真实鼠标事件，200% DPI）**：

| 操作 | 结果 |
|---|---|
| 向右拖 180px | 1280 → 1460（期望 1460）✅ |
| 向右拖 200px | 1280 → 1480（期望 1480）✅ |
| 向左拖 200px | 1460 → 1260（期望 1260）✅ |
| 双击标题栏最大化 | → 3866×2090 ✅ |
| 按住时截图 | 内容按新宽度重排，侧边栏 238px 不变，无拉伸 ✅ |

这些测量确认了松手后的尺寸，也捕获到了按新尺寸绘制的画面。后续对连续拖动的桌面采样仍发现短暂变形。

### 三十四、Windows 边缘缩放与像素同步提交

Windows 原生主窗口使用 SDL 3.4.22。提交 `8b9804b9` 改成由 Compose 接收拖动，按住鼠标时应用已经能持续重排和绘制。`2ff9e502` 先在离屏表面画好目标尺寸的内容，然后依次改变 HWND 大小、贴图和交换 OpenGL 缓冲。拖左边或上边时还会提前移动窗口。两次系统调用之间，桌面有机会把现有内容显示在新的窗口矩形里。这解释了为什么松手后的尺寸完全正确，拖动过程中文字和图标仍会一下变宽、一下恢复。桌面采样能确认短暂变形，单凭截图不能判定具体由驱动还是 DWM 执行了每一次缩放。

**CPU 光栅化对照实现。** 鼠标移动和抬起都提交目标矩形。每个窗口独立保存最新请求，渲染线程在一帧开始时取出它，按目标宽高执行 Compose 布局。Skia 直接画入一个自顶向下的 BGRA 位图。整帧就绪后，通过一次 `UpdateLayeredWindow(ULW_OPAQUE)` 提交桌面位置、宽高和像素。浮动窗口在整次拖动中保持这条路径。接口语义见 [Microsoft 文档](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-updatelayeredwindow)。

提交后同步通知 SDL 窗口过程更新输入范围。下一次拖动从 HWND 实际客户区取起点，避免 SDL 旧尺寸导致底边无法再次命中，或从左侧按下时右边界跳回原处。最大化时，Windows 外框可以伸出工作区。布局和点击统一使用客户区坐标，位图提交时补上系统外框的偏移。

**显示结果。** 同一台 Windows 11 机器，3840 × 2160，系统缩放 200%，以 1280 × 800 的 LMusic 窗口为起点。脚本向前和反向移动系统鼠标三轮，同时使用 `BitBlt` 抽样桌面最终可见的像素。以静止时侧栏宽度 240 px、标题栏高度 36 px 为基准，任一尺寸变化或无法识别都算异常。下表是同一份脚本在两个可执行文件上的一轮结果，分母为桌面采样次数，可能包含重复显示的同一帧。

| 操作 | `2ff9e502` 异常 / 总采样 | Windows 位图提交路径异常 / 总采样 |
| --- | ---: | ---: |
| 右边缘连续放大、缩小 | 33 / 338 | 0 / 311 |
| 左上角同时改变宽高 | 12 / 211 | 0 / 211 |

将鼠标位置更新间隔从 21 ms 缩短至 6 ms 并增加为六轮往返后，右边缘的 214 次、左上角的 140 次采样也都保持了 240 × 36 的基准读数。

另在同一窗口依次拖动四边和四角，每个方向都收到 7 种不同的中间矩形。八个方向的固定边偏移均为 0 px，松手坐标与期望完全一致。最大化、还原、最小化后还原以及标题栏按钮悬停重绘均已验证。这组数据来自全程 CPU 光栅化，覆盖窗口交互。4K 下复杂动画的帧耗时还需要独立测量。

**从干净的端口源码构建。** 在 Windows 上，从 LMusic 项目根目录打开 PowerShell，使用 JDK 21、Git 和 Python 3。下例在相邻的新目录检出上游标签，补丁独立应用于该标签。端口的两个定制组件通过 Maven Local 提供。窗口与 UI 模块均使用 `1.13.0-2.12-lmusic`。普通窗口在 WGL 子窗口上请求垂直同步，成功交换的帧复用上游的垂直同步限帧逻辑。边缘拖动继续使用原子提交，驱动无法开启同步时也沿用原来的剩余时间等待。

```powershell
$lmusic = (Get-Location).Path
$port = Join-Path (Split-Path $lmusic) 'compose-desktop-native-lmusic'
$patch = Join-Path $lmusic 'docs/patches/desktop-native-window-atomic-resize.patch'
git clone --branch v1.13.0-2 https://github.com/bitsycore/compose-desktop-native.git $port
git -C $port apply --check $patch
git -C $port apply $patch

Push-Location $port
python -X utf8 scripts/compose-fork/sync.py
$env:PUBLISH_VERSION = '1.13.0-2'
$publishTasks = @(
    ':compose:ui:ui:publishKotlinMultiplatformPublicationToMavenLocal'
    ':compose:ui:ui:publishMingwX64PublicationToMavenLocal'
    ':compose:desktop:native:desktop-native-window:publishKotlinMultiplatformPublicationToMavenLocal'
    ':compose:desktop:native:desktop-native-window:publishMingwX64PublicationToMavenLocal'
)
.\gradlew.bat --no-configuration-cache @publishTasks
Pop-Location

.\gradlew.bat '-Plalilu.enable.native.desktop=true' --no-configuration-cache :composeApp:linkDebugExecutableMingwX64
```

**重复测量。** 在主屏幕至少 1600 × 900 物理像素的 Windows 桌面运行，使用默认展开的 LMusic 侧栏。脚本会启动一个测试窗口、移动鼠标并在退出时恢复指针。输出依次给出侧栏宽、标题栏高和最右侧可辨认按钮图标到窗口右边缘的像素组合、各组合出现的次数、窗口实际经历的矩形数量、固定边最大偏移和松手坐标。脚本还会在六次按下和松手时对整窗像素采样。退出码 0 表示这些检查全部通过。

```powershell
python -m pip install numpy pywin32
python scripts/verify-native-window-resize.py composeApp/build/bin/mingwX64/debugExecutable/composeApp.exe
```

在 Windows 把窗口最小化时，SDL 仍可能收到任务栏占位窗口的尺寸和位置。窗口循环会检查 SDL 当前的隐藏、最小化标记，暂停该窗口的绘制并保留最后的可见尺寸。普通失焦窗口仍可重绘。给上面的脚本加上 `--restore`，可检查两次最小化和还原期间的 GPU 画布尺寸、还原后的消息响应，以及再次调整窗口大小能否显示新帧。

### 三十五、保留 GPU 加速的 Windows 边缘缩放

Windows 原生端默认用 Skia 的 OpenGL 后端绘制。SDL 主窗口接收输入，一个带独立 DC 的子 HWND 交换 GPU 缓冲区。子窗口把命中测试交回主窗口。正常播放、悬停和动画使用 GPU 到 GPU 的贴图及交换，窗口尺寸稳定时无需每帧把像素读回内存。

按住边缘时，默认仍由 GPU 按当前目标宽高绘制 Compose 内容。每个完成的拖动帧读回一张 BGRA 位图，再用一次 `UpdateLayeredWindow` 提交位图和桌面矩形。初始化或外部改变窗口尺寸时，也会用一帧完整图像填充分层窗口。另一种模式在拖动期间让 Skia 直接画入这张位图，保留原来的 GPU 上下文。收到释放或手势取消后，两种模式都会恢复 GPU 交换。

如果按下、移动和抬起在一次事件轮询中到达，先在原位置显示一帧完整的分层内容，再应用最后的目标矩形。松手时，分层窗口继续显示最后一帧。GPU 子窗口在隐藏状态调整缓冲区尺寸，绘制并交换首帧，在交接时等待桌面合成，再显示。正常交换路径不执行这次额外的合成等待。

单独做过一个无 SDL 的 OpenGL 对照实验。子窗口的 GPU 缓冲区保持固定宽度，外层 HWND 的边缘逐步移动。桌面采样的 824 次里，左侧标尺一直是 240 px，但右侧有 36 次露出 12 px 填充区，另有 8 次完全裁掉边缘标记。固定画布可以避免整幅画面拉伸，裁剪区与缓冲区仍有机会分属两次更新。

在项目根目录的 PowerShell 中可以切换同一个可执行文件。直接启动是默认的 `gpu` 模式。

```powershell
$exe = '.\composeApp\build\bin\mingwX64\debugExecutable\composeApp.exe'
$env:LMUSIC_NATIVE_RENDERER = 'hybrid'
& $exe
```

`LMUSIC_NATIVE_RENDERER=cpu` 可用于对照全程 CPU 光栅化。`LMUSIC_TRACE_PRESENT=1` 输出 GPU 名称以及分层显示和 GPU 交换之间的切换。需要确认实机成功启用 GPU 时，用 `python scripts/verify-native-window-resize.py $exe --require-gpu` 运行回归检查。该选项同时检查按下后 GPU 子窗口已隐藏、松手后又恢复可见。

SDL 3.4.22 在默认的无边框窗口上仍设置 `WS_CAPTION` 来启用系统最小化动画。在本机，`GetWindowRgn` 读到一个随窗口宽高重建的非矩形区域。拖动时检查提交给 Windows 的位图，关闭按钮始终在正确位置，桌面采样却拍到了按钮被裁掉的帧。单独清除区域、扩大区域、禁用系统圆角、改用逐像素 Alpha 或每帧等待 DWM 都仍有裁切。保留 `WS_THICKFRAME`、仅移除 `WS_CAPTION` 时，同样的右边缘和左上角拖动分别有 220 和 206 个桌面样本通过，区域也未重建。最终实现创建窗口前通过 `SDL_BORDERLESS_WINDOWED_STYLE=0` 选择 SDL 的无系统标题栏样式，标题栏和三个按钮由 LMusic 绘制。[SDL 3.4.22 的 Win32 窗口样式实现](https://github.com/libsdl-org/SDL/blob/release-3.4.22/src/video/windows/SDL_windowswindow.c)

在旧版 `2ff9e502` 上单独启用这个样式，仍拍到了侧栏宽度在 231 到 249 px 之间变化的帧。这解释了两个不同的现象。像素和窗口矩形分开提交会导致整幅内容短暂变形，系统标题栏的裁剪区域还能单独截掉已按正确大小绘制的右边缘。

在同一台 RTX 4090 D 的 Windows 11 桌面、3840 × 2160、200% 缩放下，使用最终构建的 LMusic 调整真实窗口。下表的右边缘和左上角两列取自 DXGI Desktop Duplication，8 ms 移动鼠标一次，九轮往返。每张桌面图像均同时检测左侧栏宽 240 px、标题栏高 36 px、关闭图标距右边缘 19 px。按下和松手两列来自每种模式各八次真实交接，在动作后的 240 ms 内对整窗按 4 px 网格逐帧比对，任一通道差值超过 24 的采样点多于 1% 就记为闪帧。

| 模式 | 右边缘异常 / 采样 | 左上角异常 / 采样 | 按下闪帧 / 采样 | 松手闪帧 / 采样 |
| --- | ---: | ---: | ---: | ---: |
| `gpu` | 0 / 211 | 0 / 195 | 0 / 249 | 0 / 268 |
| `hybrid` | 0 / 224 | 0 / 214 | 0 / 271 | 0 / 263 |

松手阶段每次都确认 GPU 子窗口重新可见。两个模式松手时最大的像素变化面积分别为 0.0000% 和 0.0031%。DXGI 报告按下时分别合并了 5、13 次桌面更新，松手时分别合并了 9、10 次。早期混合版曾捕获到一次侧栏从 240 px 变为 247 px，交接顺序已据此调整。最终版另对两种模式各做了 32 次左上角最后一次移动后约 1 ms 就松手的测试，分别取到 658、658 个侧栏及标题栏样本，两处尺寸和松手位置均正确。

在同一窗口验证了四边、四角，固定边最大偏移为 0 px。还验证了最大化、还原、最小化后还原和标题栏按钮悬停。以上采样覆盖本机静态页面，未测量不同显示驱动或 4K 复杂动画下读回像素的帧耗时。

### 三十六、连续拖动时的显示帧率

在 160 Hz 屏幕上，每个刷新周期只有 6.25 ms。旧版在每次非垂直同步的渲染结束后，再等待约一个刷新周期。调试构建在 1280 × 800 的首页水平拖动时，端口计时还测到平均约 12 ms 的 Compose 布局和约 7 ms 的提交阶段，后者包含 GPU 读回、Win32 位图提交和窗口状态同步。

现在，拖动期间的主循环按窗口所在显示器的刷新周期扣除本轮已经用掉的时间。布局和绘制超出预算时，下一轮可以立即处理最新输入。窗口按 128 像素粒度复用离屏 GPU 表面和位图，布局、绘制裁剪和提交给 Windows 的区域仍取本帧的实际宽高。GPU 表面与目标位图使用相同的行方向。播放器完全收起时保留其组合状态和面板锚点尺寸，拖动期间跳过不可见播放器内容的测量，展开或松手时恢复正常测量。

从项目根目录打开 PowerShell。先按第三十四节发布定制端口，再构建开启 Kotlin/Native 优化的可执行文件。测量时让测试进程控制鼠标，测试会自动复原指针位置。

```powershell
.\gradlew.bat '-Plalilu.enable.native.desktop=true' --no-configuration-cache :composeApp:linkReleaseExecutableMingwX64
$exe = '.\composeApp\build\bin\mingwX64\releaseExecutable\composeApp.exe'
python -m pip install numpy pywin32 'dxcam>=0.3.0'
$env:LMUSIC_NATIVE_RENDERER = 'gpu'
python scripts/verify-native-window-resize.py $exe --fps
python scripts/verify-native-window-resize.py $exe --fps 2560x1440
$env:LMUSIC_NATIVE_RENDERER = 'hybrid'
python scripts/verify-native-window-resize.py $exe --fps
python scripts/verify-native-window-resize.py $exe --require-gpu
```

`--fps` 在主屏幕上沿右边缘往返拖动两轮，每轮 6 秒，速度约 850 物理像素/秒。脚本从 DXGI 采集最终桌面，用标题栏的实际右边界识别每次可见的宽度变化，再用桌面呈现时间戳计算 FPS 和帧间隔。连续相同的宽度只计一次。采集器可能合并桌面更新，所以结果是此次观测到的更新率。[DXGI Desktop Duplication 时间戳和累积帧数](https://learn.microsoft.com/en-us/windows/win32/api/dxgi1_2/ns-dxgi1_2-dxgi_outdupl_frame_info)

单独用 Win32 做了提交耗时对照。在同一台机器上，给一个分层窗口准备好 32 位位图，固定高度，让宽度在起始值和起始值加 390 px 之间往返变化。用性能计数器只包围 `UpdateLayeredWindow(ULW_OPAQUE)` 调用，预热 20 次，再统计 160 次。起始 1280 × 800 时，中位耗时 2.38 ms，P95 为 3.00 ms。起始 2560 × 1440 时，中位耗时 6.74 ms，P95 为 7.95 ms。后者仅提交就用完了 160 Hz 的单帧预算，减少 Compose 重排或切到 CPU 绘制都不能消掉这部分时间。

同一台 RTX 4090 D 的 3840 × 2160、160 Hz 桌面，Windows 缩放 200%。以下结果取自两次相同轨迹的右边缘往返，首页曲库为空。构建类型和起始窗口大小都会影响体验。

| 起始窗口（物理像素） | 绘制模式 | 旧 Release FPS（两轮） | 新 Release FPS（两轮） | 新 Release 帧间隔中位数 / P95 |
| --- | --- | ---: | ---: | ---: |
| 1280 × 800 | GPU | 53.9 / 54.5 | 144.0 / 138.5 | 6.3 / 13.3 ms |
| 2560 × 1440 | GPU | 30.2 / 30.6 | 78.0 / 78.8 | 12.3 / 16.0–16.2 ms |
| 1280 × 800 | 拖动期间 CPU | 67.5 / 68.0 | 141.0 / 140.5 | 6.3 / 13.2–13.3 ms |
| 2560 × 1440 | 拖动期间 CPU | 40.6 / 40.5 | 74.2 / 74.9 | 12.6–12.7 / 19.7–20.2 ms |

在新版 1280 × 800 的 GPU Release 中，展开播放器再拖动，两轮分别为 128.1 和 130.3 FPS。拖动后能正常打开播放器，播放器展开状态下，抵达新尺寸并保持鼠标按下时的整窗截图与松手后的截图一致。相同尺寸、播放器收起时，旧 Debug 的两轮为 32.1 和 32.9 FPS，新 Debug 为 66.4 和 66.6 FPS。

沿右边缘、左上角快速往返时，新 Release 的 GPU 和混合模式各取得 279 和 283 个桌面样本，侧栏、标题栏及最右按钮均维持 240、36、19 px，固定边偏移 0 px。每种模式另做八次按下和松手。GPU 在按下时取得 303 个样本，松手时取得 285 个。混合模式分别取得 300 和 296 个。均未检出超过上一节阈值的闪帧，松手后均恢复 GPU 子窗口。采集器在这四组里分别合并了 7、1、8、0 次桌面更新。

### 三十七、Windows 原生标题栏交互

SDL 的无边框窗口由 Compose 绘制标题和按钮。保留最大化框、最小化框，给窗口加回 `WS_CAPTION` 和 `WS_SYSMENU`，然后向窗口发送 `WM_SYSCOMMAND`，Windows 就能按系统动画设置执行最大化、最小化和还原。边缘拖动仍由 Compose 处理。原子缩放提交暂时移除 `WS_CAPTION` 并清除旧的裁切区域，回到普通 GPU 呈现时恢复窗口样式。

四边和四角使用与缩放手势相同的命中范围。Win32 在这些位置设置系统的水平、垂直或对角光标。指针首次从窗口外进入时，SDL 和 Compose 还会依次应用自己的光标，因此缩放热区收到 Compose 悬停事件后会再按当前鼠标位置确认一次光标。最大化时关闭边缘缩放热区。

最大化按钮的命中区随 Compose 的按钮宽高和密度更新，Win32 消息 `WM_NCHITTEST` 在这里返回 `HTMAXBUTTON`。鼠标悬停会打开 Windows 11 的贴靠布局。立即按住按钮时，LMusic 在系统双击等待时间后释放鼠标捕获，通过系统的 Win+Z 快捷键打开同一菜单。这个操作只对仍在前台、鼠标仍按在按钮上的窗口生效。短按执行最大化或还原。菜单布局和贴靠区域由 Windows 提供。[Microsoft 的 Snap Layouts 接入说明](https://learn.microsoft.com/en-us/windows/apps/desktop/modernize/ui/apply-snap-layout-menu)

窗口内容和透明标题栏叠放在同一个 `Box`。参照 JVM 入口，通过 `LocalPlatformWindowInsets` 将标题栏的 36 dp 高度换算成物理像素并提供给 `statusBars.top`。侧栏和页面背景可以延伸到窗口顶部，已有的 `statusBarsPadding()` 和 `WindowInsets.statusBars` 负责内容避让。

在已开启贴靠布局的 Windows 11 桌面可运行以下检查。第一项实测八个方向的系统光标、按钮行为和 Shell 弹窗。第二项采样侧栏、标题图标、关闭按钮以及 GPU 切换时的桌面图像。

```powershell
python scripts/verify-native-window-resize.py $exe --chrome
python scripts/verify-native-window-resize.py $exe --require-gpu
```

在本机 Windows 11 的 160 Hz 桌面上，用鼠标点击标题按钮并采样桌面中的窗口轮廓。旧版最大化、还原、最小化、从任务栏还原分别取到 3、2、2、2 个不同矩形，新 Release 分别取到 20、20、15、16 个。长按最大化后松手，贴靠菜单仍可选择。点击左半屏布局，工作区中的窗口实际变为 1920 × 2064。

同一时段交替测试新旧 GPU Release，从 1280 × 800 开始沿右边缘往返拖动。旧版两轮为 121.2、120.8 FPS，新版为 116.4、118.1 FPS。从 2560 × 1440 起步，旧版为 68.7、69.0 FPS，新版为 67.1、67.0 FPS。两版的实际显示帧率都低于第三十六节那次测量，测试依然以最终显示的尺寸变化计数。

在右边缘和左上角往返拖动时，全程 GPU 和拖动期间 CPU 分别取得 390、395 个桌面样本。侧栏宽度、标题图标的上边距及高度、关闭图标的右边距均保持 240、9、18、19 px，固定边偏移为 0 px。两种模式各测试了六次按下和松手，均未检出超过 1% 窗口面积的闪帧，松手后 GPU 子窗口均恢复可见。

### 三十八、系统窗框、拖动贴靠和每显示器 DPI

Windows 入口使用 `undecorated = false`。SDL 创建带标题、系统菜单和可调整大小边框的普通窗口。通过 `WM_NCCALCSIZE` 将客户区延伸到标题区域，最大化时取当前显示器工作区。标题栏空白处返回 `HTCAPTION`，由系统执行移动、贴靠和双击最大化。最大化按钮保留 `HTMAXBUTTON` 命中。顶边和四角优先命中已有的缩放手势。DWM 接管窗口四角和外阴影，失焦时 Compose 降低悬浮标题及按钮的不透明度。[Microsoft 自定义窗口框架](https://learn.microsoft.com/en-us/windows/win32/dwm/customframe)

Windows 上，SDL 窗口坐标和帧缓冲像素的比例在高 DPI 下仍可能是 1。进程在创建窗口前启用每显示器 DPI 感知，窗口以 `GetDpiForWindow / 96` 设置 Compose 密度，通过 `WM_DPICHANGED` 更新。针对 `WM_GETDPISCALEDSIZE` 请求系统按比例换算完整窗口，避免 SDL 再计入已延伸为客户区的标准标题栏。[Microsoft 的 DPI 尺寸换算说明](https://learn.microsoft.com/en-us/windows/win32/hidpi/wm-getdpiscaledsize)

初始客户区以 1280 × 800 dp 为目标，受工作区大小限制。36 dp 标题栏 inset、按钮、鼠标命中区和布局共用该密度。窗口的逻辑宽高也按该密度导出给自适应布局。渲染表面及拖边时的窗口矩形使用物理像素。[SDL 的高 DPI 坐标说明](https://wiki.libsdl.org/SDL3/README-highdpi)

端口补丁允许 LMusic 为带系统边框的窗口安装同一个 `RasterWindowTarget`。普通绘制使用 GPU 子窗口，边缘拖动仍将新位置、尺寸和完整画面一起提交。提交拖动帧时暂时移除标题样式，避免 Windows 用上一尺寸裁切新帧，交接完成后恢复。测试命令沿用上一节，`--chrome` 还从标题栏实际拖到左侧及顶部，检查贴靠后的矩形和最大化状态。

本机 Windows 11 桌面为 3840 × 2160，缩放 200%，可用工作区为 3840 × 2064。实测拖到左右边缘分别贴靠半屏，拖到顶部松手后最大化。继续按住鼠标移入顶部贴靠栏的左半屏格子并松手，客户区变为 1920 × 2064。普通状态下双击标题栏可以最大化，再次双击还原。

初始 1280 × 800 dp 的客户区实际为 2560 × 1600 px，18 dp 标题图标实测为 36 px。窗口宽度在 740、560、740 dp 之间切换时，侧栏依次展开、收起、展开。浮动窗口四角均由 DWM 裁切，白色背景上能测到窗外阴影，失焦时标题图标的亮度下降。另在使用相同 SDL 静态库和窗口子类的测试窗口中依次发送 125%、150%、200%、100%、200% 的 DPI 消息，回调值和系统建议的窗口矩形均匹配。实际跨显示器拖动仍需在混合 DPI 的双屏环境验证。

Release 的四边和四角分别向外拖动 24 px，八次都到达预期位置。沿右边缘和左上角往返拖动时，默认 GPU 模式与拖动期间 CPU 模式分别取得 216、206 个桌面样本，标题图标及侧栏的测量尺寸稳定，固定边偏移均为 0 px。两种模式各做六次按下和松手，总共 120 个交接样本中均未检出覆盖客户区 1% 以上的闪帧，松手后 GPU 子窗口每次都恢复可见。点击最大化、还原、最小化、从最小化状态还原时，桌面采样分别得到 33、35、26、25 个不同窗口轮廓。

同一台 160 Hz 显示器上，窗口从 2560 × 1440 物理像素起步连续拖动右边缘。默认 GPU 模式下，本版两轮实际显示 78.4、78.6 FPS，帧间隔 P95 为 16.3、16.6 ms。此前的无边框 Release 在同一时段为 77.1、77.5 FPS。

### 三十九、160 Hz 显示器上的拖边呈现开销

在同一台 RTX 4090 D、3840 × 2160、系统缩放 200% 的 Windows 11 机器上，给上一版 Release 开启 `CDN_PROFILE`。从 2560 × 1440 物理像素起步拖动，稳定阶段每帧平均布局约 1.4 ms，发出绘制指令约 0.7 ms，呈现约 9.8–10.1 ms。呈现计时包括等待 GPU、读回像素并把新矩形和位图一起交给 Windows。第三十六节的独立 Win32 测试里，同尺寸的位图已准备好时，单次整窗提交中位数仍要 6.74 ms。160 Hz 每次刷新相隔 6.25 ms。[UpdateLayeredWindow](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-updatelayeredwindow)

默认 GPU 模式在每次按下边缘时，以起始客户区的物理像素面积选定拖动期间的呈现方式。在本机，小窗口继续用 Skia GPU 绘制并读回位图更快。起始面积达到 1920 × 1080 个像素时，驱动若支持 `WGL_NV_DX_interop2`，Skia 就把画面复制到与 D3D11 共享的 GPU 纹理，使用纹理的设备上下文提交客户区。此路径省去应用逐帧执行的 `readPixels`。共享失败时，同一帧可用原来的位图路径提交。系统在一次调用中收到新位置、尺寸和对应画面，松手后恢复常规 GPU 交换。若一帧提前完成，拖动循环用 `SDL_DelayPrecise` 等待本次显示周期剩余的时间。[WGL_NV_DX_interop2](https://registry.khronos.org/OpenGL/extensions/NV/WGL_NV_DX_interop2.txt) · [SDL_DelayPrecise](https://wiki.libsdl.org/SDL3/SDL_DelayPrecise)

另在完整播放器上测过 DirectComposition 方案，2560 × 1440 两轮为 104.6、107.9 FPS。快速拖动左上角时，桌面采集到两帧关闭按钮右边距从 35 px 缩到 18 px。窗口边缘和内容的更新时间存在偏差，最终构建保留两者一起提交的实现。

下表用第三十六节的 `--fps` 脚本测量 Release 首页右边缘的实际显示更新，每个尺寸拖动两轮。尺寸为手势开始时的客户区，拖动时宽度最多再增加 390 px。

| 起始尺寸（物理像素） | 原版 FPS | 本版 FPS | 本版帧间隔中位数 | 本版 P95 |
| --- | ---: | ---: | ---: | ---: |
| 1280 × 800 | 140.9 / 137.0 | 140.9 / 140.5 | 6.3 / 6.3 ms | 13.6 / 13.3 ms |
| 2560 × 1440 | 76.2 / 77.2 | 85.6 / 81.3 | 11.4 / 11.7 ms | 14.3 / 16.3 ms |
| 2560 × 1600 | 67.8 / 68.6 | 79.3 / 77.4 | 12.3 / 12.4 ms | 15.4 / 17.3 ms |

在其余测试结束后连续比较同尺寸的两个构建，2560 × 1440 旧版为 77.5 / 79.1 FPS，中位帧间隔 12.4 / 12.3 ms。本版为 84.1 / 84.4 FPS，中位帧间隔 11.5 / 11.3 ms。呈现日志在两个大窗口尺寸下均记录到共享纹理帧，1280 × 800 使用原有 GPU 读回路径。

在最终 Release 上设置 `CDN_PROFILE=1`，用同一条 2560 × 1440 轨迹取得四个持续拖动的两秒统计区间。各区间的平均布局为 1.36–1.41 ms，发出绘制指令为 0.66–0.68 ms，呈现为 8.62–8.87 ms。仅呈现阶段仍长于一次显示刷新。分段记录写入可执行文件工作目录的 `cdn_profile.log`。

快速往返拖动右边、左边和两个上角，共取得 4,091 个桌面样本。侧栏宽度、标题图标尺寸及关闭图标右边距均与各自手势开始时一致。另测八次最后一步移动后立即松手，窗口每次都到达预期矩形并恢复 GPU 子窗口。分别在 1280 × 800、2560 × 1440 做八组按下和松手的桌面采集，取得 603、504 个样本，均未检出超过客户区 1% 的闪帧。采集器分别合并了 8、83 次更新。八个系统缩放光标、最大化、还原、最小化、贴靠菜单、拖到左半屏和拖到顶部最大化均通过实机验证。

### Windows 曲库与扫描目录的持久化

Windows 原生端通过 Room 3 和系统 WinSQLite 保存歌曲、歌单与历史。Room 在数据库旁创建同名的 `.lck`，所以所在目录必须允许当前进程写入。扫描目录由 Settings 保存在当前用户的注册表中。两者都按 Windows 进程令牌的完整性级别选择位置。

| 启动进程 | 曲库目录 | Settings 注册表项 |
| --- | --- | --- |
| 普通桌面进程 | Roaming AppData 下的 `LMusic\db\native` | `HKCU\Software\LMusic\Native` |
| 低完整性进程 | LocalLow 下的 `LMusic\db\native` | `HKCU\Software\AppDataLow\LMusic\Native` |

构建目录带低完整性标签时，在资源管理器里双击 exe 也会使用第二行。两个级别的曲库和设置各自独立。
