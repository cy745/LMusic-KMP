# 添加设置项

## 在业务模块声明

按[字体设置](../lfont/src/commonMain/kotlin/com/lalilu/lfont/LFontSettings.kt)的方式，用 `@Factory` 和唯一的 `@Named` 注册 [SettingsGroup](../common/src/commonMain/kotlin/com/lalilu/common/settings/SettingsGroup.kt)。复用已有分组时，直接在组内添加设置项。

- 使用[设置 DSL](../common/src/commonMain/kotlin/com/lalilu/common/settings/SettingsDsl.kt)中已有的控件。给分组和设置项指定稳定的 `key`，显示名称可以随语言改变。
- [SettingsCollector](../common/src/commonMain/kotlin/com/lalilu/common/settings/SettingsCollector.kt) 从 Koin 收集所有分组，先按 `order` 升序，再按 `key` 排序。分组没有出现时，先检查所属模块是否已注册。
- 点击操作可使用 [PreferenceActionContext](../common/src/commonMain/kotlin/com/lalilu/common/settings/PreferenceActionContext.kt)。自定义行可参考 [PreferenceRowScope](../common/src/commonMain/kotlin/com/lalilu/common/settings/PreferenceRowScope.kt)。

## 检查展示与交互

[设置首页](../lsettings/src/commonMain/kotlin/com/lalilu/lsettings/SettingsScreenContent.kt)和[设置子页](../lsettings/src/commonMain/kotlin/com/lalilu/lsettings/SettingsSubpageContent.kt)负责页面布局。确实需要新控件时，同步检查 [Preference](../common/src/commonMain/kotlin/com/lalilu/common/settings/Preference.kt)、DSL 和[渲染器](../lsettings/src/commonMain/kotlin/com/lalilu/lsettings/component/PreferenceRenderers.kt)。

参考 [SettingsDslTest](../common/src/commonTest/kotlin/com/lalilu/common/settings/SettingsDslTest.kt) 和 [SettingsScreenContentTest](../lsettings/src/commonTest/kotlin/com/lalilu/lsettings/SettingsScreenContentTest.kt)，检查顺序、默认值、可见性和操作回调。持久化设置还要检查写入后重新进入页面能否正确读取。运行命令见[测试指南](testing-guide.md)。
