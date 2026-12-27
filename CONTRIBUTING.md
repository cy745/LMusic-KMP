# 参与 LMusic

欢迎修复问题、改善交互、补充测试和纠正文档。参与讨论和评审时请遵守[行为准则](CODE_OF_CONDUCT.md)。

## 反馈问题

先搜索 [已有 Issues](https://github.com/cy745/LMusic-KMP/issues)。提交问题时注明系统、LMusic 版本、正式版或 Snapshot 提交号，写出最短复现步骤。播放或扫描问题请附上媒体源类型和文件格式。

日志、录屏和截图请先移除账号、令牌、服务器地址和私人路径。不要上传无权分享的音乐文件。漏洞请按[安全报告流程](SECURITY.md)私下联系。

## 提交改动

1. 从最新的 `dev` 创建分支，沿用 `feature/<issue-id>-<描述>`、`bugfix/<issue-id>-<描述>` 或 `hotfix/<issue-id>-<描述>` 的命名方式。涉及新功能或较大改动时，建议先在 Issue 对齐需求。
2. 查看[开发文档](docs/README.md)和[项目约定](AGENTS.md)。优先沿用所在模块的风格，保持变更聚焦。不要提交本地配置、签名材料或构建缓存。
3. 为修复补充能复现问题的回归测试，运行受影响模块的测试。界面变更请说明实测设备、系统及结果。
4. 按独立目的拆分提交，遵循 [Conventional Commits](https://www.conventionalcommits.org/zh-hans/v1.0.0/)，例如 `fix(player): 修复切歌后歌词位置错误`。
5. 向 `dev` 提交 PR，写清影响范围、验证结果与尚未验证的部分。日常改动由 Snapshot 验证，通过后再合入 `main` 发布。

## 更新日志

用户能感知的改动请在 [CHANGELOG.md](CHANGELOG.md) 的 `Unreleased` 下按“新功能 / 调整 / 问题修复”归类。只标实际影响的平台，按[发布规范](tools/release/README.md)描述用户看到的变化。示例仅供参考。

```md
- [Windows, Android] 返回歌单时保留滚动位置。
```

纯文档、测试不需要更新条目。涉及产品代码且没有用户可见变化时，在 PR 正文**单独一行**写 `Changelog-Not-Needed: 具体原因`，将占位文字替换为实际理由。不要改已发布记录、版本号或标签。

提交前检查工作区。检查已提交的分支时把 `HEAD` 换成与目标分支的合并基点。需要豁免时，本地将包含上述说明的 PR 正文传入 `PR_BODY`。

```sh
python -B -X utf8 tools/release/changelog.py --check --base HEAD
```

## 许可

请确保你有权提交改动。项目自有代码采用 [Apache-2.0](LICENSE)。引入第三方代码、字体或二进制时，请保留原始授权和署名，记录来源、版本和重建方式，并核对 [NOTICE](NOTICE)。
