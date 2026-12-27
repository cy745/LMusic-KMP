# 测试指南

本项目的测试代码与生产代码一同入库，要求每个新功能/重构都附带测试。
本指南基于项目当前的测试基础设施，介绍分层、规范与模板。

侧边栏导航变更请对照[侧边栏导航规则](ui/sidebar-navigation.md)，同步维护规则标识、导航栈断言和界面交互用例。

---

## 1. 测试分层

| 层级 | 工具 | 适用 | 入口 |
|---|---|---|---|
| 纯逻辑 | `kotlin.test` | 无 Compose 依赖的纯函数/数据类 | `commonTest` |
| 协程 | `runTest` + `kotlinx-coroutines-test` | 含 Flow/StateFlow 的逻辑 | `commonTest` |
| Flow | `turbine` | 验证 `KVItem.flow()` 等流行为 | `commonTest` |
| Compose UI | `runComposeUiTest` + `compose.ui.test` | Composable 渲染、交互、tag 查询 | `commonTest`（JVM） |
| Koin 集成 | `startKoin { ... }` + `stopKoin()` | 验证 Koin 装载后的收集行为 | `commonTest` |

`commonTest` 是共享测试源码集。运行时需选择具体目标，例如 JVM 的 `jvmTest`。平台专属逻辑在对应平台的测试源码集中验证。

## 2. 测试工具一览

放在 `common` 模块的 `src/commonMain/kotlin/com/lalilu/common/` 下，
所有 KMP target 共享：

| 类 / 扩展                       | 路径                                     | 作用                                       |
|--------------------------------|------------------------------------------|------------------------------------------|
| `InMemoryKVSaver`              | `kv/testing/InMemoryKVSaver.kt`           | 纯内存 `KVSaver`，模拟持久化                   |
| `TestKVContext`                | `kv/testing/TestKVContext.kt`             | 跳过 Koin 注册的 `KVContext` 基类             |
| `testKoin { ... }`             | `testing/TestKoin.kt`                     | 创建并自动 close 一个临时 Koin 容器            |
| `FakeToaster`                  | `testing/FakeToaster.kt`                  | 记录 `info/warn/error` 的假 Toaster           |

> 之所以放在 `commonMain`：上述实现都无平台 / Compose 依赖，
> 放在 main 源码集既能被多模块复用，又能避免 KMP testFixtures 的样板。

## 3. 约定

1. **测试类名**：`<被测类>Test`，与被测类放同包路径
2. **测试方法名**：用反引号括起来的描述性句子，如 `` `group has correct key and order` ``
3. **断言**：仅使用 `kotlin.test.*`，不直接 import JUnit / AssertJ
4. **协程**：用 `runTest { ... }`，不在测试中调用 `runBlocking`
5. **Compose**：用 `runComposeUiTest { setContent { ... } }`
6. **tag**：所有可测试 Composable 必须带 `Modifier.testTag("...")`，
   命名约定 `preference_<type>_<key>` 与 `settings_group_*`
7. **依赖**：测试依赖在所属模块的 Gradle 配置中声明

---

## 4. 必测场景模板

### 4.1 新增 `Preference` 子类

每新增一种偏好类型，必须包含：

```
1. 构造测试：默认值 / 初始值正确
2. 行为测试：onValueChange 写入并通过 state 读回最新值
3. 渲染分发测试：DefaultPreferenceRegistryTest 增加对应分发断言
4. 至少 1 个 *Row 测试 (Click / Enable / Visible)
5. 文档：本指南更新映射表 + settings-guide.md 的 2.2 表格
```

### 4.2 新增 `SettingsGroup` 贡献

每个业务模块贡献一个 `SettingsGroup` 时，必须包含至少 3 个测试：

```kotlin
class XxxSettingsTest {
    @Test fun `group has correct key and order`() { ... }
    @Test fun `group contains all expected preferences`() { ... }
    @Test fun `preference writes through KVItem`() { ... }
    // 可选：
    @Test fun `click preference side effect works`() { ... }
    @Test fun `preference visible or enabled lambda is respected`() { ... }
}
```

参考 `lplayer/src/commonTest/.../LPlayerSettingsTest.kt`。

> **注意**：`LPlayerKV` 是 `object`，首次访问会触发 Koin 全局初始化（`KVConverter.findConverter`）。
> 测试时要么提前 `startKoin { modules(module { single { Json { ... } } })`，
> 要么在 `setup { ... }` 中用 `KVContext.registerSaver(saver)` 隔离。

### 4.3 新增 Composable Row

```kotlin
class XxxPreferenceRowTest {
    @Test fun `clicking the row invokes onValueChange`() = runComposeUiTest { ... }
    @Test fun `disabled row does not respond`() = runComposeUiTest { ... }
    // 可选：
    @Test fun `summary is rendered when provided`() = runComposeUiTest { ... }
    @Test fun `icon is rendered when provided`() = runComposeUiTest { ... }
}
```

### 4.4 新增 Dialog

```kotlin
class XxxDialogTest {
    @Test fun `dialog renders with correct tags`() = runComposeUiTest { ... }
    @Test fun `confirm button triggers onConfirm with current value`() = runComposeUiTest { ... }
    @Test fun `dismiss button triggers onDismiss`() = runComposeUiTest { ... }
}
```

---

## 5. 运行测试

在仓库根目录使用 JDK 21。Windows PowerShell 下将 `./gradlew` 换成 `.\gradlew.bat`。按改动范围选择命令。

```sh
./gradlew :common:jvmTest :lsettings:jvmTest :lplayer:jvmTest "-Plalilu.disable.ios.targets=true"
./gradlew :lplayer:playback-core:jvmTest :lmedia:lmedia-content:jvmTest :lmedia:lmedia-client:jvmTest "-Plalilu.disable.ios.targets=true"
```

检查各模块 `build/reports/tests/` 下的报告，核对实际执行和跳过的用例。JVM 测试无法替代[原生桌面验证](desktop-native-migration.md)和[播放验收](player-playback-acceptance.md)。

### 5.1 可选的集成测试

- `lplayer` 的 VLC 音频夹具测试需要 `LMUSIC_NATIVE_RESOURCES` 指向包含 `vlc/` 的目录，`LMUSIC_NATIVE_AUDIO_FIXTURE` 指向时长超过 12 秒的本地音频文件。缺少资源时相关用例会跳过。准备方式见[原生二进制说明](native-binaries.md)。
- macOS 的 [RococoaTest](../lplayer/src/jvmTest/kotlin/com/lalilu/test/RococoaTest.kt) 需要 `libwrapper.dylib` 和 `librococoa.dylib`。可以将 `LMUSIC_NATIVE_RESOURCES` 指向仓库内的 [macOS 资源目录](../lplayer/src/jvmMain/assets/macos)。同时运行 VLC 测试时，请使用同时包含这两个库和 `vlc/` 的目录。桥接库缺失时测试会失败。
- [WebDAV 真实服务测试](../lmedia/lmedia-client/src/jvmTest/kotlin/com/lalilu/lmedia/source/webdav/WebDavLiveServerTest.kt)读取 `LMUSIC_WEBDAV_URL`、`LMUSIC_WEBDAV_USERNAME`、`LMUSIC_WEBDAV_PASSWORD` 和 `LMUSIC_WEBDAV_ROOT`。使用独立测试账户，在本机设置环境变量，避免把凭据写进仓库或测试报告。

### 5.2 Android 设备测试

`./gradlew :lmedia:lmedia-client:assembleAndroidDeviceTest "-Plalilu.disable.ios.targets=true"` 仅生成测试 APK。连接设备或启动模拟器后，在 Android Studio 中运行 [WebDavSourceDeviceTest](../lmedia/lmedia-client/src/androidDeviceTest/kotlin/com/lalilu/lmedia/source/webdav/WebDavSourceDeviceTest.kt)。报告显示 0 个测试时不能算通过。播放核心的设备验证见[播放核心指南](../lplayer/playback-core/README.md)。

## 6. 反模式

| 反模式                                              | 正确做法                                  |
|---------------------------------------------------|--------------------------------------|
| 直接 `KoinPlatform.getKoin()`                       | 用 `testKoin { ... }` 或 `startKoin { modules(...) }` |
| 在 `runBlocking` 中跑协程逻辑                        | 用 `runTest { ... }`                   |
| 在 UI 测试中用真 Toaster                            | 注入 `FakeToaster` 或 `NoOpToaster`   |
| `Thread.sleep(...)` 等待异步                       | 用 `turbine.test { awaitItem() }`      |
| 跳过断言仅"打印结果"                                  | 每个 `runTest` / `runComposeUiTest` 至少 1 个断言 |
| 期望 `KoinApplication has not been started` 错误 | 在 `@BeforeTest` 中 `startKoin { ... }` 并 `@AfterTest` 中 `stopKoin()` |

---

## 7. 平台专属用例的跳过约定

桌面端同一份 `jvmTest` 会在 Windows / macOS / Linux 上执行，而部分被测代码本身是平台专属的。
这类用例必须在**用例体第一行**显式声明所需平台，不匹配时**跳过而不是失败**：

```kotlin
@Test
fun onlyMeaningfulOnMac() {
    assumeDesktopOs(DesktopOs.MACOS)   // Windows / Linux 上计为 skipped
    ...
}
```

`assumeDesktopOs` 与 `DesktopOs` 定义在 `lplayer/src/jvmTest/kotlin/com/lalilu/test/DesktopOsAssumptions.kt`，
底层是 JUnit4 的 `Assume.assumeTrue`（本模块的测试运行在 JUnit4 runner 上），
Gradle 会正确计成 `skipped` 并带上原因。反向同理：只在 Windows 上成立的用例写
`assumeDesktopOs(DesktopOs.WINDOWS)`。

两点注意：

- 若类里用 `init { ... }` 初始化平台专属资源，必须改成 `lazy`：`init` 在**构造阶段**执行，
  会早于守卫，导致非目标平台仍然报错（参见 `RococoaTest` 中的延迟初始化）。
- **不要用它掩盖真实缺陷**：环境缺失（原生库未就绪、夹具未提供）用环境守卫处理；
  跨平台的路径分隔符、编码、大小写等问题属于 bug，必须修而不能跳过。
