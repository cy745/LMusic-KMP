# 播放与媒体架构

从一次选曲开始排查，先区分三个问题。用户想播放哪一项，媒体源能否提供有效内容，平台是否已开始输出声音。

| 问题 | 代码入口 | 责任 |
| --- | --- | --- |
| 队列、模式和播放意图 | [PlaybackCore](../../lplayer/playback-core/src/commonMain/kotlin/com/lalilu/playback/core/PlaybackCore.kt) | 决定当前项和后继，按选曲票据处理异步结果 |
| 媒体身份和读取 | [lmedia-content](../../lmedia/lmedia-content/README.md) | 区分来源、内容版本和访问地址，按需读取并校验缓存 |
| 平台播放和系统控制 | [lplayer](../../lplayer/README.md) | 将用户和系统命令交给核心，执行音频操作并回报实际状态 |

## 从命令到声音

1. 在 [PlaybackContract](../../lplayer/playback-core/src/commonMain/kotlin/com/lalilu/playback/core/PlaybackContract.kt) 中找到对应命令。选曲、希望播放和实际发声是三个不同状态。替换队列后要显式请求播放。
2. 解析和加载可以晚于下一次操作完成。回调携带当次 `LoadTicket`，定位还要核对 `seekId`。遇到快速切歌后进度回跳，先检查旧回调有没有覆盖新选择。
3. 在线资源按[内容访问与缓存规则](content-access-cache.md)读取。只有实际连续可播放的范围能用于缓冲显示。
4. Android 的 [MService](../../lplayer/src/androidMain/kotlin/com/lalilu/lplayer/service/MService.kt) 持有播放核心。[CoreSessionPlayer](../../lplayer/src/androidMain/kotlin/com/lalilu/lplayer/core/CoreSessionPlayer.kt) 向系统展示队列，[Media3CoreRuntime](../../lplayer/src/androidMain/kotlin/com/lalilu/lplayer/core/Media3CoreRuntime.kt) 执行[当前项与候选项的衔接](gapless-preloading.md)。
5. [原生桌面](../../lplayer/src/desktopNativeMain/kotlin/com/lalilu/lplayer/playback/NativeDesktopPlayback.kt) 和 [iOS](../../lplayer/src/iosMain/kotlin/com/lalilu/lplayer/playback/AVPlayerPlayback.kt) 通过 [CorePlayback](../../lplayer/src/commonMain/kotlin/com/lalilu/lplayer/core/CorePlayback.kt) 接入共享核心。检查解码、缓冲或设备中断时，分别验证目标平台的引擎。

## 验证

先看[播放行为约定](../player-requirements.md)和[核心模块测试](../../lplayer/playback-core/README.md)，再按[播放验收清单](../player-playback-acceptance.md)复测受影响的平台。
