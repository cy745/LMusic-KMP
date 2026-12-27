# iOS TestFlight 自动分发

启用 iOS 分发后，[Snapshot CI](../.github/workflows/snapshot-test.yml) 会在归档并导出 IPA 后运行 `bundle exec fastlane ios beta`，自动上传、
关联现有的 **Beta 外部测试组**、提交 Beta 审核，并配置获批后自动通知测试者。
Ruby 和 Fastlane 的版本在 CI、`iosApp/Gemfile` 与 lockfile 中固定。

沿用 `ASC_ISSUER_ID`、`ASC_KEY_ID`、`ASC_PRIVATE_KEY` 三个 Secrets。
API key 需要 App Manager 或 Admin 权限。测试说明、审核联系信息和 Beta 组须已在
App Store Connect 配置。出口合规声明从实际 IPA 读取。

CI 摘要会区分“等待 Apple 审核”和“外部测试者可安装”。Apple 审核时间不计为上传失败。
同一版本同时只能有一个构建送审，若 Apple 拒绝提交，需要在当前审核结束后重试。
重跑 iOS 任务时会复用已上传的同一构建，无需重复上传。
也可手动运行 **Snapshot Build**，选择 `dev`，在 `testflight_source_run` 填写原
Snapshot 的 run ID（Actions URL 最后的数字）。此模式直接下载其 IPA 并重试分发，
跳过所有平台编译和重复上传，也不会取消正在运行的完整构建。

本地需 Ruby 3.3。检查命令为 `cd iosApp && bundle install && bundle exec ruby fastlane/test/beta_test.rb`。
