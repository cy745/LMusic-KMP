# LMusic 开发指引

## 第三方 KMP 依赖缺少 Native 目标

遇到 `No matching variant`、第三方库缺少 `mingwX64`，或准备因 Windows 编译失败而把依赖移出 `commonMain` 时，先核对上游发布的目标，再到根目录 `target-overrides/<group>/<artifact>/<version>/` 查找适配。升级已适配的依赖时也要检查这里，插件按版本精确匹配。

仓库已有 Gradle 插件复用 Maven 公共源码，为指定的 Kotlin/Native 目标编译本地实现。新增适配、导入 IDE 和验证各平台的步骤见 [Target Overrides 使用指南](target-overrides/README.md)，其中有 Konnection 的完整示例。
