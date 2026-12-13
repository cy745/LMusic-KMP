# 侧边栏导航规则

固定区保存用户的快捷入口，临时区按从新到旧的顺序显示当前的返回路径。首页始终保留在栈底，临时区隐藏首页。本文从左到右写出栈底到栈顶，最右边是当前页面。

## 两个容易出现重复的操作

| 操作前 | 侧边栏操作 | 操作后 | 保留的页面 |
| --- | --- | --- | --- |
| 首页 → 歌曲 A → 春风十里 → 歌手详情 | 点击固定区「歌曲」 | 首页 → 歌曲 A | 原来的列表 A |
| 首页 → 歌曲 A → 春风十里 → 歌曲 B | 关闭临时区「春风十里」 | 首页 → 歌曲 B | 正在看的列表 B |

A 和 B 指同一个歌曲列表的两次访问。两种操作后按一次返回都会回到首页。修改的是实际导航栈，临时区按栈展示，不对显示结果单独去重。

## 决策表

[SidebarNavigation.kt](../../composeApp/src/commonMain/kotlin/com/lalilu/lmusic/screen/SidebarNavigation.kt) 是侧边栏修改导航栈的唯一入口。[NavSidebar.kt](../../composeApp/src/commonMain/kotlin/com/lalilu/lmusic/screen/NavSidebar.kt) 将固定区点击、临时区点击、关闭分别交给 `openPin`、`returnToVisit`、`closeVisit`。分组、拖动和取消固定只修改快捷入口。

每次操作返回一个 `SidebarRule`，日志与 [SidebarNavigationTest](../../composeApp/src/commonTest/kotlin/com/lalilu/lmusic/screen/SidebarNavigationTest.kt) 使用相同的标识。

| 规则 | 触发条件与结果 | 回归用例 |
| --- | --- | --- |
| `PIN_CURRENT` | 目标就是当前页，保留当前实例 | `pinnedDetailReturnsToNearestMatchingIdAndIgnoresPresentation` |
| `PIN_HOME` | 点击首页，回到栈底原始首页 | `duplicateHomeNeverReplacesTheOriginalRoot` |
| `PIN_RETURN` | 目标在栈中，从顶往下找到最近的一次，移除它上方的页面 | `pinnedListReturnsToOriginalFromOneOrMoreLevelsDeep` |
| `PIN_FROM_HOME` | 目标不在栈中且只有首页，在首页上方打开 | `newPinsProtectHomeAndOnlyReplaceTheTop` |
| `PIN_REPLACE` | 目标不在栈中且当前页在首页之上，仅替换栈顶 | `newPinsProtectHomeAndOnlyReplaceTheTop` |
| `PIN_UNRESOLVED` | 目标无法打开或栈尚未初始化，保持原栈 | `newPinsProtectHomeAndOnlyReplaceTheTop` |
| `VISIT_CURRENT` | 点击临时区当前页，保持原栈 | `temporaryClickTargetsTheExactVisitEvenWhenAnotherMatches` |
| `VISIT_RETURN` | 点击临时区较早的记录，精确返回到该次访问，移除上方页面 | `temporaryClickTargetsTheExactVisitEvenWhenAnotherMatches` |
| `VISIT_CLOSE` | 关闭指定访问，若前后页面不同、无法识别或缺一侧，仅删除该次访问 | `closingDoesNotMergeDifferentSongsOrUnknownDestinations` |
| `VISIT_MERGE` | 关闭后刚好相邻的两个页面相同，只保留较新的实例。涉及栈底时保留原始首页 | `closingBetweenIdenticalListsKeepsTheCurrentInstance`、`closingOnlyMergesTheNewNeighbors` |
| `VISIT_IGNORED` | 下标失效、实例已更换或尝试关闭栈底，忽略操作 | `staleVisitsAndRootCloseAreIgnored` |

## 页面和访问的区别

- **同一页面**由 [Screen.sidebarRoute()](../../composeApp/src/commonMain/kotlin/com/lalilu/lmusic/screen/SidebarLayout.kt) 判定。固定、选中和返回复用同一套比较逻辑。路径、可重放的字符串参数和有序字符串列表都要相等。不同的歌曲 ID、筛选关键词或歌曲顺序对应不同的页面。见 `filteredListsAndOrderedArgumentsRemainDistinct`。
- **展示信息**如 `sidebarTitle`、`sidebarArtist`、媒体对象、共享动画参数和跳转标志不参与比较。遇到缺少路由或不支持的参数时，无法可靠判断页面，一律不合并。
- **同一次访问**由栈下标和页面实例共同确定。临时区操作校验两者，防止菜单打开后栈发生变化导致误删。关闭只检查新相邻的那一对。页面内的正常跳转和返回沿用原有路由，允许有意义的重复访问，见 `ordinaryPushStillKeepsHistory`。
- 固定区和临时区同时显示当前页时，固定区使用主题色，临时区使用较弱的选中背景。临时区只选中栈顶那一次访问。

## 固定区与拖动

- 每个分组单独保存 `SidebarGroup.grid`。已有数据缺少该字段时使用列表。切换布局只改变显示方式，保留顺序、路由和折叠状态。
- 固定区至少留出四个普通行的高度（176 dp），与临时区共用滚动条。没有固定项时，点「添加首页」只恢复快捷入口，不跳转、不改导航栈。
- 鼠标按住拖动，触摸长按后拖动。两者共用侧边栏的命中判断和落点计算。鼠标右键或触摸长按后直接松开可打开菜单，网格项的菜单顶部显示完整标题和副标题。
- 鼠标悬停在网格项 400 ms 后，提示跟随指针，默认向右偏移 8 dp、向下偏移 16 dp。靠近窗口边缘时自动换边，拖动或打开菜单时隐藏。菜单四周统一留出 4 dp，鼠标操作行至少 32 dp，触摸操作行至少 48 dp。
- 每次右键都以当次点击位置为准，靠近窗口边缘时自动换边。切换时旧菜单在原位淡出（90 ms），新菜单同时在新位置淡入（120 ms）。只有最新的菜单响应操作，旧菜单的关闭回调不会关掉新菜单。
- 在列表中只显示插入线，线在悬浮项下方，标签靠右。进入网格时悬浮项变为方块，其他项按四列让位，满行则换行。悬停在折叠的网格标题上临时展开，取消时恢复原状。
- 松手才保存预览顺序。固定项移动，临时项复制，拖到侧边栏外松手不改变布局。分组展开或换行时，指针未移动就沿用最后可见的落点。

上述交互由 [SidebarGridTest](../../composeApp/src/jvmTest/kotlin/com/lalilu/lmusic/screen/SidebarGridTest.kt) 覆盖。鼠标与模拟触摸使用同一组拖动用例。

## 详情页封面

- 详情页通过 `ScreenInfoFactory.provideScreenCover()` 提供封面数据流。加载时显示进度圈，成功后显示居中的封面和右下角类型图标，无封面或加载失败时沿用页面图标。
- 封面是可选数据。详情页优先使用路由携带的媒体对象，缺失时由 `screenCoverFrom` 在收集时查询仓库。容器未启动或仓库未注册时返回空封面，侧边栏记录创建、查询异常并回退到图标，协程取消继续向上传播。页面本身的必需依赖仍由 Koin 严格解析。

[SidebarCoverTest](../../composeApp/src/jvmTest/kotlin/com/lalilu/lmusic/screen/SidebarCoverTest.kt) 覆盖仓库缺失、延迟解析、异常回退和协程取消。

## 追踪和验证

应用的「日志」页中查看本次运行的 `SidebarNavigation` 记录。每次侧边栏导航只记录规则、路由路径、操作前的目标下标和栈深变化，不记录歌曲名、搜索词或参数值。下标从首页的 0 开始，固定区未命中已有页面时为 -1。

```text
rule=PIN_RETURN path=/pages/songs index=1 depth=4->2
rule=VISIT_MERGE path=/song/detail index=2 depth=4->2
```

修改规则时，同步更新决策表和规则断言，校验栈顺序与保留的对象实例。触及点击或菜单时还要运行 [NavSidebarTest](../../composeApp/src/jvmTest/kotlin/com/lalilu/lmusic/screen/NavSidebarTest.kt) 中的 `songsPinAndClosingTheDetailLeaveOneSelectedSongsVisit`，覆盖上面两个操作及选中状态。

```powershell
.\gradlew.bat :composeApp:jvmTest --tests '*Sidebar*'
```
