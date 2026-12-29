# 封面主题、SmartBar 与播放进度条

本页用于实现和评审。下表列出已有入口，后文给出应满足的验收条件。通过某一项颜色单测不能代替整页验收。

## 颜色从哪里取

| 场景 | 入口 | 使用规则 |
| --- | --- | --- |
| 正在播放的封面 | `coverPalette` 的 `feature`、`LocalSeedColor` | 全局跟随正在播放的曲目。浏览其他专辑时，详情封面只影响局部。异步加载完成后先核对歌曲和请求，过期结果不得回写。 |
| 普通页面、列表和弹层 | [coverColorScheme](../../component/src/commonMain/kotlin/com/lalilu/PlatformDynamicTheme.kt) | 直接读 `MaterialTheme.colorScheme`。表面与文字按角色配对，如 `surface` 与 `onSurface`、选中态的 `primaryContainer` 与 `onPrimaryContainer`。 |
| 宽屏播放卡片 | [coverThemeColors](../../component/src/commonMain/kotlin/com/lalilu/CoverThemeColors.kt) | 从同一个封面特征色生成 `paper`、`title`、`accent`。卡片强调色和全局 `primary` 保持一致。 |
| SmartBar 操作 | [SmartBarColors](../../component/src/commonMain/kotlin/com/lalilu/navigation/smartbar/SmartBarColors.kt) 与 `animateActionColor` | 排序、选择、搜索、定位等保留独立色相。相同操作跨页面共用同一角色。破坏性操作用 `error`。新增角色时同步补对比度测试。 |
| 移动端播放进度条 | `rememberPlaybackColors(feature)` 与 [SeekbarLayout](../../lplayer/src/commonMain/kotlin/com/lalilu/lplayer/components/SeekbarLayout.kt) | 从原始特征色一次生成填充和时间文字。不要把已调亮或压暗的 `primary` 再当作封面输入。 |
| 沉浸式播放页、桌面托盘 | `coverHighlight`、`trayPalette` | 复用封面特征色，按各自实际底色配前景。托盘独立取图时也复用同一提取算法。 |

无彩封面保持中性。现有阈值为归一化 RGB 最大通道与最小通道之差小于 `12 / 255`。低饱和封面逐步减弱着色。业务页面不另设取色算法。固定色限于有明确用途的内容，例如原始封面、语义功能色和灰色轨道，集中在相应组件或调色函数中。

## 过渡与可读性

- 同一深浅模式下切歌，先生成目标色，再在消费处使用 `animateThemeColor`，统一为 500 ms。纯背景优先用 `Modifier.themeBackground`。避免逐帧重建整套 `ColorScheme`，同一颜色只做一次过渡。
- 连续切歌从当前显示色接续。切换深浅模式时同步重置前景和底色的动画，避免亮暗交叉时文字和背景同灰。
- 悬停、按压和选中态需要淡入时固定色相，只改变透明度。浅白高亮从透明白开始，移出时反向。交互反馈和切歌过渡分别控制。
- 普通文字按最终合成色检查，项目验收目标为至少 **4.5∶1**。先把半透明底栏叠到页面，再叠按钮底色，最后叠文字及父层透明度。用合成后的文字和它下方的底色计算 `(L亮 + 0.05) / (L暗 + 0.05)`，L 取相对亮度。主标题、副标题、长按提示分别检查。不要只测不透明前景。
- 背景包含封面、模糊层或透明蒙版时，额外检查亮区和暗区。检查动画的起点、中间帧和终点。需要柔化文字时先调整色调，保留字号和字重。

## 两种进度条

**移动端播放页**沿用已选配色。浅色模式用浅填充、深文字，深色模式反转。下表为 `playbackColors` 的目标相对亮度，数值不代表透明度。

| 模式 | 已播放填充 | 时间文字 |
| --- | ---: | ---: |
| 浅色 | 0.535 | 0.068 |
| 深色 | 0.073 | 0.695 |

时间保留 16 sp 等宽粗体，无阴影。灰色轨道保留 `0x33646464`，缓冲层使用进度色的 35% 不透明度。分别检查时间落在已播放、缓冲、未播放区域以及填充分界穿过数字时的可读性。拖动、取消和松手后都要检查。

**宽屏底栏**使用 [PlayingInfoCard](../../composeApp/src/commonMain/kotlin/com/lalilu/lmusic/component/PlayingInfoCard.kt) 和 [CardSeekArea](../../composeApp/src/commonMain/kotlin/com/lalilu/lmusic/component/CardSeekArea.kt)。

- 封面左侧四分之一保留原图，其后按平滑曲线渐入卡片底色。SmartBar 显隐不改变卡片边界。歌名和歌手独立判断溢出，仅溢出时开启跑马灯和双侧渐隐。静止时首字完整。
- 播放或暂停、下一首始终可见。文字区按按钮实际占宽留白，触屏每个按钮至少 48 × 48 dp。文字、按钮和底线的点击区域互不抢占。预览气泡按实测卡片宽度和文字宽度定位，两端都要能看全。
- 底线常态 3 dp，预览时 5 dp，底边 12 dp 可点按定位。按下允许预览，过拖动阈值后先判方向。横拖调进度，竖拖交给外层播放页，包括从底边起手。普通区域轻点展开播放页。
- 仅有效单指点按或横拖结束时提交一次。第二指介入、父级接管、切歌或取消时，清除预览并放弃提交。无有效时长时禁用定位。鼠标离开后在外部松手，指示器应自行消失。

## 评审与回归

| 检查项 | 最少覆盖 |
| --- | --- |
| 封面与动画 | 黑白、近灰、冷暖色、高饱和及无封面，深浅模式各跑一轮。连续切歌、旧请求晚到、过渡中切换模式。 |
| 整页配色 | 主背景、侧栏选中、列表悬停、排序弹层、SmartBar 展开和收起。检查搜索副标题和长按提示的最终对比度。 |
| 播放与手势 | 移动端进度条 0%、中段、末尾及缓冲。宽屏分别用鼠标和触摸检查底边点按、横拖、竖滑、双指、取消、常驻按钮及空队列。 |
| 尺寸 | 窄卡片、低窗口、大字体、超过一小时的音频、长短歌名和歌手名互换。检查文字、渐隐、热区与气泡边界。 |

在仓库根目录运行核心回归。涉及业务页面时加上对应模块的 `jvmTest`。涉及平台专属行为时记录实际设备、模式和未验证项。

```powershell
.\gradlew.bat :component:jvmTest :composeApp:jvmTest :lplayer:jvmTest :lmedia:lmedia-ui:jvmTest "-Plalilu.disable.ios.targets=true"
```

颜色与动画测试放在 [CoverColorSchemeTest](../../component/src/jvmTest/kotlin/com/lalilu/CoverColorSchemeTest.kt)，卡片渲染与手势测试放在 [PlayingInfoCardTest](../../composeApp/src/jvmTest/kotlin/com/lalilu/lmusic/component/PlayingInfoCardTest.kt)。每个回归用例应断言用户可见结果，例如最终对比度、提交次数和外层是否收到竖拖。
