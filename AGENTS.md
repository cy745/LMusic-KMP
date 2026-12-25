# LMusic 开发指引

## 分支与发布

日常改动合入 `dev` 并由 Snapshot 验证。正式发布前将已验收代码合入 `main`，仅在 `main` 已包含的提交上打版本标签。两种渠道共用 `.github/workflows/packages.yml`，不要单独维护平台打包命令。

## 每次修改必须检查更新日志

1. 开工先看 [CHANGELOG.md](CHANGELOG.md) 和 [发布规范](tools/release/README.md)。凡是用户能感知的新增、调整或修复，必须在同一改动中更新 `## [Unreleased]`，按 `### 新功能`、`### 调整`、`### 问题修复` 归类。每条写清影响的平台和用户看到的变化，例如 `- [Windows, Android] 返回歌单时保留滚动位置。`。不要凭源码所在目录推断影响所有平台。
2. 不得改写已归档版本、填写未完成的功能或用无关条目通过检查。未明确要求发布时，不得归档、升版本号或打标签。纯文档、测试和内部重构无需编造日志。涉及产品代码但无用户可见变化时，必须在 PR 正文单独写一行 `Changelog-Not-Needed: 具体原因`，说明为什么没有影响，供审阅者核对。
3. 结束前必须运行 `python -B -X utf8 tools/release/changelog.py --check --base HEAD`。已提交的改动用分支合并基点替换 HEAD。检查失败要处理，交付时报告条目及平台或豁免理由，并说明检查结果。

## 第三方 KMP 依赖缺少 Native 目标

遇到 `No matching variant`、第三方库缺少 `mingwX64`，或准备因 Windows 编译失败而把依赖移出 `commonMain` 时，先核对上游发布的目标，再到根目录 `target-overrides/<group>/<artifact>/<version>/` 查找适配。升级已适配的依赖时也要检查这里，插件按版本精确匹配。

仓库已有 Gradle 插件复用 Maven 公共源码，为指定的 Kotlin/Native 目标编译本地实现。新增适配、导入 IDE 和验证各平台的步骤见 [Target Overrides 使用指南](target-overrides/README.md)，其中有 Konnection 的完整示例。
