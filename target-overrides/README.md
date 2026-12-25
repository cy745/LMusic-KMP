# 为第三方 KMP 依赖补一个 Native 目标

当上游库有可复用的 Kotlin 公共源码，但缺少 LMusic 需要的 Kotlin/Native 变体时，可以在这里补上平台实现。业务模块继续在 `commonMain` 声明原 Maven 依赖。整个仓库共用一份适配，每个精确的 `group:artifact:version` 对应一个 Gradle 子模块。

以 `dev.tmapps:konnection:1.4.4` 为例，Windows 将 Maven 源码包中的 `expect` 声明和本地的 `actual class Konnection` 编译在一起。Android、JVM 和 iOS 继续解析上游变体。这个版本也缺少 Wasm 变体，因此 LMusic 在 `wasmJs` 配置中排除 Konnection，把调用放在 `nonWebMain`，Web 使用自己的网络状态实现。[Windows actual](dev.tmapps/konnection/1.4.4/src/mingwX64Main/kotlin/dev/tmapps/konnection/Konnection.windows.kt) · [业务模块的依赖声明](../lmedia/lmedia-core/build.gradle.kts)

## 新增或升级适配

1. **检查上游发布物。** 确认当前版本缺少所需的 Native 变体，并检查同坐标的 `sources.jar`。插件默认提取 `commonMain/**/*.kt`。如果所需实现已在同一个源码包的其他源集里，可用 `includeUpstreamSources(本地源集, "上游源集名")` 加入，并保留 `expect` 所在源集与 `actual` 所在源集的依赖关系。生成代码和资源需要单独检查。升级时若上游已支持该目标，可先让新版本直接走 Maven，再用下面的命令验证。
2. **按 Maven 坐标建目录。** 在根目录创建 `target-overrides/<group>/<artifact>/<version>/`，组名中的点保留，例如 `dev.tmapps/konnection/1.4.4/`。目录内放 `build.gradle.kts` 或 `build.gradle` 即可被 settings 自动发现。版本升级时，目录版本要与业务声明匹配，并按新版本的公共 API 核对本地实现。
3. **声明要补的目标和依赖。** 参照示例，在模块脚本中用 `apply false` 声明 KMP 插件，在 `if (enableTargetOverrides)` 内应用它并配置目标，如 `mingwX64`。适配模块自行声明公共源码与平台实现所需的依赖。Konnection 的 `commonMain` 使用协程，Windows 使用 Ktor WinHTTP，并通过 cinterop 调用 Win32。[Konnection 构建脚本](dev.tmapps/konnection/1.4.4/build.gradle.kts)
4. **添加平台代码。** 按 Kotlin 包路径将实现放在 `src/<target>Main/kotlin/` 下，与上游 `expect` 的包名和签名一致。同一版本可以补多个 Native 目标，每个目标都要有对应的源码目录和 KMP 目标声明。需要 C 绑定时，参考示例的 [cinterop 定义](dev.tmapps/konnection/1.4.4/src/nativeInterop/mingwX64/network.def)。各平台专用的头文件、C 实现和绑定定义分别放在 `src/nativeInterop/<target>/`；多个目标共用的 C 源码和头文件放在 `src/nativeInterop/common/`，由各目标的构建引用同一份源码，并分别编译对应的二进制。
5. **从消费方验证。** 业务模块使用原坐标，例如 `commonMain.dependencies { implementation(libs.konnection) }`。Gradle 同步后，编辑适配模块的 `src/` 即可，下一次相关构建会编译修改。上游公共代码位于模块的 `build/upstream-sources/commonMain/`，重新提取时会覆盖该目录。

FileKit 的 Compose 封装复用上游的 `nonWebMain`、`nonAndroidMain` 和 `jvmAndNativeMain`，由官方 `filekit-dialogs-mingwx64` 打开系统对话框。Windows 只需实现对话框设置的传递。给目录选择器指定起始目录时，请使用 Windows 路径（如 `C:\Music`）。0.17.1 的系统对话框会拒绝带正斜杠的起始路径。[FileKit 构建脚本](io.github.vinceglb/filekit-dialogs-compose/0.17.1/build.gradle.kts)

MaterialKolor 4.0.4 的配色和取色算法来自上游公共源码，Windows 源目录用 `.gitkeep` 标记目标。`material-color-utilities` 应用与上游一致的 Poko 插件，生成值比较方法。[MaterialKolor](com.materialkolor/material-kolor/4.0.4/build.gradle.kts) · [配色算法](com.materialkolor/material-color-utilities/4.0.4/build.gradle.kts)

Reorderable 3.0.0 的 Windows 目标编译上游公共源码中的拖动手势和排序逻辑，目标目录用 `.gitkeep` 标记。[Reorderable 构建脚本](sh.calvin.reorderable/reorderable/3.0.0/build.gradle.kts)

Room 3.0.0-alpha02 的 Windows 目标复用上游查询、分页和 KSP 生成的 DAO。运行时使用 Windows 自带的 `winsqlite3.dll`，构建时需要安装含 `winsqlite3.h` 和 x64 `winsqlite3.lib` 的 Windows SDK。可以用 `./gradlew.bat '-Plalilu.enable.native.desktop=true' :composeApp:mingwX64Test --tests '*WindowsRoomDatabaseTest*'` 验证磁盘读写。[SQLite 驱动](androidx.sqlite/sqlite-framework/2.7.0-alpha02/build.gradle.kts) · [Room 运行时](androidx.room3/room3-runtime/3.0.0-alpha02/build.gradle.kts)

## 用 Konnection 验证

在 Windows 仓库根目录使用 JDK 21 和 PowerShell 执行。先确认模块被发现，再分别检查 Windows 和 JVM 的依赖解析，最后运行真实消费方的网络测试。

```powershell
# 列表中应出现 :override-dev-tmapps-konnection-… 子模块
.\gradlew.bat projects

# 应显示 dev.tmapps:konnection:1.4.4 -> project :override-…
.\gradlew.bat '-Plalilu.enable.native.desktop=true' :lmedia:lmedia-core:dependencyInsight --configuration mingwX64CompileKlibraries --dependency dev.tmapps:konnection

# 开启同一开关，JVM 仍应解析上游 Konnection 变体
.\gradlew.bat '-Plalilu.enable.native.desktop=true' :lmedia:lmedia-core:dependencyInsight --configuration jvmCompileClasspath --dependency dev.tmapps:konnection

# 检查 Windows 当前连接类型与 LMusic 的网络状态是否一致
.\gradlew.bat '-Plalilu.enable.native.desktop=true' :lmedia:lmedia-core:mingwX64Test --tests '*WindowsNetworkGateTest*'
```

如果 IDE 中的 `actual` 或 `win32` 标红，先执行 Gradle Sync，检查同步是否成功。IDE 同步会启用适配模块的 KMP 目标，并由 `prepareKotlinIdeaImport` 准备公共源码。命令行构建 LMusic 的 Windows 目标需要显式打开 `lalilu.enable.native.desktop`。[开关定义](../build-logic/src/main/kotlin/com/lalilu/gradle/PropertiesHelper.kt)

## Gradle 如何选中本地实现

| 阶段 | 插件行为 |
| --- | --- |
| 发现模块 | 根 `settings.gradle.kts` 应用一次 `com.lalilu.target-overrides-discovery`，根据目录坐标自动 `include` 子模块。新增库、版本或消费模块都无需手写项目路径。[发现插件](../build-logic/settings-plugins/src/main/kotlin/com.lalilu.target-overrides-discovery.settings.gradle.kts) |
| 解析依赖 | 根项目启用 `com.lalilu.target-overrides` 后，从 `src/<target>Main/kotlin/` 识别目标。只有请求的组名、库名、版本和 Native 目标都匹配时，才将依赖替换为本地子模块。直接和传递依赖均按这条规则匹配。[替换规则](../build-logic/src/main/kotlin/com/lalilu/gradle/TargetOverridesPlugin.kt) |
| 编译 | `extractUpstreamCommonSources` 从同版本 Maven 源码包提取 `commonMain` 和显式选用的共享源集。Kotlin 在各自注册的源集里将这些文件与本地平台实现一起编译，业务模块直接使用项目产物。 |

如果 `projects` 列出了模块，Windows 却仍报 `No matching variant`，先用上面的 `dependencyInsight` 核对实际请求的版本和目标，再检查模块脚本与 `src/<target>Main/kotlin/` 是否对应。如果错误为 `No commonMain Kotlin sources`，应检查该版本 Maven 源码包内的路径。
