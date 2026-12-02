# Glasmio 迁移可行性调研

> 调研对象：<https://github.com/NEORUAA/Glasmio.git>
> 本地只读克隆：`TMP/glasmio-research/repo/`（浅克隆，HEAD `b2122e0ae728010ad96241866a420e085bc0ca8e`，提交时间 2026-12-02）
> 调研日期：2026-12-02
> 性质：只读研究，本次不修改任何业务源码，不提交、不推送。

## 1. 结论先行

**Glasmio 在产品形态上比 compose-cupertino 更贴近本项目 AGENTS.md 的「严格复刻 iOS 风格」硬规则，但对当前 LightPak 不是可直接替换的 drop-in 依赖，不建议在当前 UI 修复批次中迁移。**

三条决定性理由：

1. **平台基线不兼容（硬阻塞）**：Glasmio 声明 `minSdk = 31`，AGSL 折射相关效果要求 API 33；LightPak 是 `minSdk = 24`。见 `build.gradle.kts:63-65`、`README.md:65`、`docs/backdrop.md:155`。
2. **工具链差距大**：Glasmio 0.1.4 用 AGP 9.4.1 / Kotlin 2.4.21 / Compose BOM 2026.09.00（foundation 1.12.1、material3 1.4.0）/ Gradle 9.6.0 / JDK 21；LightPak 是 AGP 8.9.1 / Kotlin 2.2.10 / BOM 2025.10.01 / Gradle 8.11.1 / JDK 17。该组合已由 Maven Central 上 `glasmio-ui-0.1.4.pom` 交叉验证。
3. **API 不是一一映射**：`section/link/switch` DSL 无对应物；`CupertinoScaffold` 被拆成显式 backdrop host + 页面/分页组件；`CupertinoNavigationBar` 需要额外滚动状态接线。现有 UI 包内至少有 27 处 `section(`、9 处 `link(`、8 处 `switch(`、80 处 `CupertinoText(` 调用点，属于结构性改写而非改名。

建议路径见第 7 节。

## 2. 库概览

### 2.1 定位

README 原文：`A Jetpack Compose UI framework bringing a faithful 1:1 recreation of iOS 27 Liquid Glass, animations, controls, and interactions to Android.`（`README.md:5`）

- 第三方独立实现，通过 iOS 运行时分析、UIKit/SwiftUI 检视、真机采集逆向还原 iOS 27 的玻璃材质、运动、手势与组件行为；不执行 Apple 的 Metal 二进制（`README.md:7-17`）。
- 明确边界：**库负责呈现与交互，宿主应用负责数据、导航、偏好存储与字体资源**（`README.md:7`、`docs/migration-dependencies.md:3-17`）。这对 VPN 客户端友好：配置 JSON、订阅、策略逻辑可完全保留。
- 库作者自身把它从音乐应用 MeiloX 中抽取出来，仓库自带 `MIGRATION.md` 记录那次真实迁移（含包名迁移、API 重命名表、backdrop 契约、性能基线）。

### 2.2 模块结构

| 模块 | 职责 |
| --- | --- |
| `glasmio-core` | 明暗主题、颜色、字体、连续圆角形状、间距、动效 |
| `glasmio-glass` | backdrop 录制、模糊、折射、高光、阴影、液体菜单形变（自带 C++/CMake 原生渲染） |
| `glasmio-ui` | 按钮、Switch、Slider、输入框、列表、菜单、Alert、Sheet、工具栏、导航 |
| `glasmio-scaffold` | insets、折叠大标题、懒加载页、overscroll、下拉刷新、Sheet 状态 |
| `glasmio-preference` | Preference 行、Switch/选择项、带校验的文本编辑 |
| `glasmio-icons` | SFCompose 符号、SF Pro 度量与别名、可替换图标解析器 |
| `sample` | 交互组件目录，含明暗/RTL/降低透明度模式 |

证据：`README.md:47-59`。UI 依赖会传递暴露下层模块，只需引入使用到的最高层模块（`README.md:59`）。

### 2.3 活跃度与成熟度

- 最新提交 `b2122e0`（2026-12-02 00:48 +0800，`feat(scaffold): add draggable vertical scroll bars`）。
- 当前版本 `0.1.4`，六个库同版本、同 group `io.github.neoruaa.glasmio`（`README.md:37`、`gradle.properties`）。
- CHANGELOG 从 0.1.0 到 0.1.4 持续有渲染性能与交互修复（`CHANGELOG.md:3-51`）。
- Apache-2.0 许可（`LICENSE`、`README.md:178-180`）。
- 仍是 0.x 早期版本，API 在 0.1.x 内有重命名记录（`docs/api-renames.json`、`docs/scaffold-api-renames.json`），存在后续漂移风险。
- `docs/baseline.md:53-78` 给出真实迁移前后性能对比：同源构建、等编译条件下 P50 两模式均为 21 ms，P95 差 4 ms，P99 差 0–4 ms，PSS 暗色 −1.8% / 亮色 +2.9%；作者自述「尾延迟差异在早先一轮未能归因，需要稳定设备才能做 parity 声明」。即性能不是明显收益点，属于持平量级。

## 3. 平台与依赖兼容性

### 3.1 平台支持

- **仅 Android Compose，非 KMP**：`docs/migration-dependencies.md:21` 明确「All first-release modules target Android Compose」，渲染实现含 Android View/window/bitmap/canvas/RuntimeShader 代码。
- 最低系统：库 `minSdk = 31`（`build.gradle.kts:64`）；Demo 要求 API 31+（`README.md:43`）；API 31/32 使用简化玻璃，AGSL 折射等 shader 效果需 API 33（`README.md:65`、`docs/backdrop.md:155`）。
- `glasmio-glass` 含原生代码：`ndkVersion = "27.1.12297006"`、CMake 3.22.1（`glasmio-glass/build.gradle.kts` 末尾、`README.md:65`）。LightPak 当前 NDK 固定 29.0.14033849（AGENTS.md），虽不冲突，但引入第二套 NDK 要求会增加 CI/本地环境负担。

### 3.2 版本对照

| 项目 | LightPak 现状 | Glasmio 0.1.4 | 是否可共存 |
| --- | --- | --- | --- |
| minSdk | 24 | 31（AGSL 需 33） | **否**，必须抬升 minSdk |
| targetSdk / compileSdk | 36 / 36 | — / 37.1（release(37) minor 1） | 需升级 compileSdk |
| AGP | 8.9.1 | 9.4.1 | 需升级，Gradle 插件体系变化 |
| Kotlin | 2.2.10 | 2.4.21（POM 中 stdlib 2.4.21） | Compose 编译器插件需同步 |
| Compose BOM | 2025.10.01 | 2026.09.00 | 需升级 |
| Compose foundation | 1.9.4（BOM 解析） | 1.12.1（显式 api） | 需升级 |
| Material3 | 通过 BOM | 1.4.0（显式 api） | 需升级 |
| Gradle Wrapper | 8.11.1（AGENTS.md） | 9.6.0 | 需升级 |
| JDK | 17 | 21 | 需升级 |
| 图标依赖 | cupertino 内置 CupertinoIcons | `sfcompose 0.1.2`（strict）+ `material-icons-extended` | 可并存，但需处理资源/字体 |
| 其他传递依赖 | haze 2.0.0-alpha03 | capsule 2.1.3、shapes 1.2.1、navigation3 1.2.0、navigationevent-compose 1.1.2、miuix 0.9.3、reorderable 3.1.0 | 新增较多依赖面 |

证据：LightPak `app/build.gradle.kts:14-21,54-61`、`gradle/libs.versions.toml:1-13`；Glasmio `build.gradle.kts:7-11,63-68`、`gradle/wrapper/gradle-wrapper.properties`、`glasmio-*/build.gradle.kts`；Maven POM `https://repo1.maven.org/maven2/io/github/neoruaa/glasmio/glasmio-ui/0.1.4/glasmio-ui-0.1.4.pom`（已抓取核对：compose-bom 2026.09.00、foundation 1.12.1、material3 1.4.0、kotlin-stdlib 2.4.21）。

注意：Glasmio 模块用 `api` 暴露 Compose BOM 与 foundation/material3，宿主即使只引 `glasmio-ui` 也会参与这些版本解析；Gradle 取最高版本，实际会把 LightPak 整体拉到新 BOM，无法只局部使用旧版本。

## 4. API 风格对比

### 4.1 Glasmio 的通用风格

- **状态提升**：`GlasmioSwitch(checked, onCheckedChange)`、`GlasmioTextField(value, onValueChange)`、`GlasmioMenu(expanded, onExpandedChange, itemCount, anchor, content)`，值归调用方（`docs/components.md:3`、`IosMenus.kt:607`）。
- **主题**：`GlasmioTheme(isDark, colorScheme, typography, colors, appearance, dimensions, shapes, spacing, dynamicTypeSize, letterSpacing, content)`，通过 `GlasmioTheme.colors` / `.typography` / `.textStyles` 读取（`glasmio-core/.../GlasmioTheme.kt:96`）。
- **Glass 必须显式挂 backdrop host**：`GlasmioBackdropHost(sampledContent, overlayContent)` 提供两层；控件不可采样自身，否则形成反馈环（`docs/backdrop.md:3-8,35`）。这与 compose-cupertino + haze 的 `Modifier.hazeSource/hazeEffect` 模式心智模型不同。
- **列表/分组**：`GlasmioGroupedList(modifier, framed, content)` + `GlasmioListRow(title, subtitle, detail, systemName, leading, onClick, trailing, showTopSeparator, enabled, ...)` + `GlasmioSectionTitle(title)`，是声明式行 API，**没有 `section { link / switch }` DSL**（`IosLists.kt:116,181,315`）。
- **主题字体**：`GlasmioTheme.textStyles` 提供 11 个 Apple 语义角色，`IosDynamicTypeSize` 提供 12 档（`docs/components.md:556-570`），比项目当前 `CupertinoText` 用法更系统。
- **图标**：`SfIcon(symbol | systemName, contentDescription, modifier, tint, size, weight, ...)`，字符串 `systemName` 可在运行时传入，AAR 内置公共静态 SF Symbols 目录，不需要 App Gradle 插件；可选 `GlasmioIconProvider(symbolTypeface = ...)` 注入 SF Pro（`SfSymbol.kt:115,136`、`README.md:151-165`）。

### 4.2 compose-cupertino 现状（本项目）

- 入口：`CupertinoTheme` → `CupertinoScaffold` → `CupertinoTopAppBar` + `CupertinoNavigationBar`。
- 列表：`section(title = { CupertinoText("...".sectionTitle()) }) { link(...); switch(...) }` DSL（`GlobalScreen.kt:75-178`、`EditScreens.kt:132-259` 等）。
- 毛玻璃：`rememberHazeState()` / `Modifier.hazeSource(hazeState)` / `Modifier.hazeEffect(hazeState) {}`（`MainScreen.kt:30-32,156-160,282-283`）。
- 调用密度（`app/src/main/java/com/lightpeak/app/ui`）：`section(` 27、`link(` 9、`switch(` 8、`CupertinoText(` 80、`CupertinoTheme` 29、`CupertinoAlertDialog` 5、`CupertinoDropdownMenu` 4、`CupertinoNavigationBar` 4、`CupertinoTopAppBar` 4、`CupertinoScaffold` 2、`CupertinoIcons` 17。当前源码未使用 `CupertinoNavigationTitle` 与 `CupertinoActionSheet`（另有独立的 `ChoicePage.kt` 完成选择页）。

## 5. 组件对照表

| 当前用法 | Glasmio 对应物 | 替换方式 | 备注 / 证据 |
| --- | --- | --- | --- |
| `CupertinoTheme` | `GlasmioTheme` | 可替换，需重设 colorScheme/typography/colors | `GlasmioTheme.kt:96`；主题字段不同，需重写颜色映射 |
| `CupertinoScaffold` | `GlasmioBackdropHost` + `GlasmioScaffold` / `GlasmioPinnedListPage` / `GlasmioPageBody` | **重写** | 新增 sampled/overlay 两层；`GlassBackdrop.kt:91,114`、`GlasmioScaffold.kt:55`、`IosPinnedListPage.kt:238` |
| haze 毛玻璃 | 内置 glass 材质（`GlassSurface` / `GlasmioBackdropHost`） | 可移除 haze，改走 backdrop | `docs/backdrop.md:3-8,37`；但 Glass 控件依赖 host |
| `CupertinoTopAppBar` | `GlasmioTopBar` | 可替换，参数不同 | `IosToolbars.kt:189`：title 为 `String`，navigation/actions 为 slot，`collapseProgress` 需滚动状态 |
| 折叠大标题 | `GlasmioPinnedListPage` / `GlasmioPinnedPage` | 可替换（更好） | 自带断点折叠（24/56 dp）与 draggable 滚动条；`docs/components.md:269-273` |
| `CupertinoNavigationBar` + `CupertinoNavigationBarItem` | `GlasmioNavigationBar` + `GlasmioTabItem<T>` | **重写** | 签名需 `items, selectedKey, onSelected, onExpand, compactProgress: State<Float>, compactSize: Dp`；`GlassBottomBar.kt:288,307`，`GlasmioTabItem` 在 `GlassBottomBar.kt:106`；需 `rememberGlasmioNavigationScrollState` 接线 |
| `section { ... }` DSL | `GlasmioGroupedList` + `GlasmioSectionTitle` | **逐处重写** | 无 DSL；`IosLists.kt:116,315` |
| `link(...)` 行 | `GlasmioListRow(title, onClick, showDisclosure)` | 可映射，需改参数 | `IosLists.kt:181`；`leading/trailing` 为 slot |
| `switch(...)` 行 | `GlasmioSwitchPreference` 或 `GlasmioListRow(trailing = GlasmioSwitch)` | 可映射 | `Preference.kt:185`；`check` 状态仍由宿主持有 |
| `CupertinoSwitch`（独立控件） | `GlasmioSwitch(checked, onCheckedChange, enabled, backdrop, onTintColor)` | 可替换 | `GlassControls.kt:124` |
| `CupertinoButton` / `CupertinoIconButton` | `GlasmioButton` / `GlasmioIconButton` | 可替换，需调整 colors API | `GlassButtons.kt:117,184`；有 emphasis/size/destructive |
| `CupertinoText` | `Text(style = GlasmioTheme.textStyles.xxx)` 或 `GlasmioTextStyles` | 需批量替换 | 无同名 `CupertinoText` 等价物；`docs/components.md:9,556` |
| `CupertinoIcons` + 具体图标对象 | `SfIcon("symbolName", ...)` | 可替换，需建符号名映射 | `SfSymbol.kt:115,136`；AAR 内置目录 |
| `CupertinoDropdownMenu` | `GlasmioMenu` / `GlasmioPopUpButton` / `GlasmioCascadingMenu` | 需重写 | `IosMenus.kt:607`；`expanded` 由宿主持有，需 `itemCount` 与 anchor slot |
| `MenuAction` / `destructive` / `cancel` | `GlasmioMenuItem(..., destructive = true)`、`GlasmioAlertButtonSpec(role = Cancel)` | 可映射 | `docs/components.md:317-353,457-477` |
| `CupertinoAlertDialog` | `GlasmioAlertDialog(visible, title, message, onDismissRequest, buttons)` | 可替换，需改为 `visible` 驱动 | `IosAlerts.kt:105`；必须保持在组合中 |
| `CupertinoActionSheet` | `GlasmioActionSheet`（仅 surface/content）+ `GlasmioBottomSheet` | 需自行组合模态容器 | `IosOverlays.kt:204`、`IosSheets.kt:186`；`docs/components.md:504` 明确 ActionSheet 只是原语 |
| `CupertinoNavigationTitle` | `GlasmioPageTitle(entryKey)` / `GlasmioPinnedListPage(title)` | 可替换 | `docs/components.md:411-427`；标题归属每个页面 |
| `CupertinoBorderedTextField` | `GlasmioTextField` / `GlasmioEditableText` | 可替换 | `IosInputs.kt:49,81`；后者需 `GlasmioTextSelectionHost` |
| `CupertinoCheckBox` | 未见公开 `GlasmioCheckbox` 入口 | **需自绘或改造行组件** | API 目录（`docs/components.md:7-28`）无 Checkbox 条目 |
| `CupertinoSectionDefaults` 等样式令牌 | `GlasmioTheme` / `GlassColors` / `GlassDimensions` / `GlasmioShapes` | 需重做样式映射 | 无一一对应常量 |
| —（项目无对应） | `GlasmioPullToRefreshBox`、`GlasmioVerticalScrollBar`、`GlasmioReorderableGroup`、`GlasmioBottomSheet`、`SfIcon` 目录、iOS 弹簧导航转场 | 纯新增能力 | `docs/components.md:17-28`；可作为迁移收益 |

## 6. 迁移收益与风险

### 6.1 收益

1. **风格还原度提升**：iOS 27 Liquid Glass 材质、折射、高光、连续圆角、弹簧导航/折叠/菜单形变都是库内建，当前 compose-cupertino + haze 只是近似模糊。
2. **消除 UI 补丁成本**：TMP 目录已积累多份 Cupertino 控件的反编译/修补副本（`CupertinoTopBars.kt`、`CupertinoNavigationBar.kt` 等），说明现有依赖需要大量打补丁才能满足 iOS 硬规则；迁移到有明确组件契约的库理论上可收敛这类维护。
3. **额外能力**：可拖拽滚动条、下拉刷新、reorderable、Sheet detent、可替换 SF 图标目录、11 档语义字体与 Dynamic Type。
4. **架构契合**：库不接管业务状态与导航栈，LightPak 的配置仓库、订阅解析、VPN 服务逻辑可原样保留。
5. **许可清晰**：Apache-2.0，且已在 Maven Central 正式发布 0.1.4，无需本地构建 AAR。

### 6.2 风险

1. **minSdk 24 → 31 的产品影响**：会放弃 API 24–30 设备，属于产品决策，不是纯技术升级。AGENTS.md 明确 AAR 以 `-androidapi 24` 生成，抬升 minSdk 与该约定冲突。
2. **工具链整体升级**：AGP 8→9、Gradle 8→9、Kotlin 2.2→2.4、Compose BOM 跨年升级、JDK 17→21，任一项都可能引发 xray-core AAR、序列化插件、CI workflow 的连锁适配；且 AGENTS.md 要求 Gradle 8.11.1、依赖精确版本锁定，升级需同步更新文档与 CI。
3. **引入原生渲染**：`glasmio-glass` 带 C++/CMake 与 NDK 27 要求，AGENTS.md 固定 NDK 29；同时 LightPak 已有 gomobile AAR，双原生链会增加构建复杂度和 APK 体积。
4. **0.x API 稳定性**：0.1.0–0.1.4 已有大量重命名；迁移后仍需跟进上游变更。
5. **UI 全量重写面**：80 处 `CupertinoText`、27 处 `section(`、9 处 `link(`、8 处 `switch(`，加上顶栏/底栏/菜单/Alert 的接线重写；当前还有多名成员在并行修 UI 问题，此时切换库会直接冲突。
6. **性能不一定更好**：上游基线显示 P50 持平、P95 略差，且作者自述尾延迟归因未完成；Glass 每帧录制/模糊成本在长列表上需要实测。
7. **图标迁移细节**：`CupertinoIcons` 的具名对象要换成 SF `systemName` 字符串，缺失名称虽会回退到通用图标（`docs/migration-dependencies.md:35`），但视觉一致性需逐屏验证。
8. **验证负担**：AGENTS.md 要求用 uiautomator dump 的 bounds 定位点击；换库后所有布局/点击验证脚本与截图基线都要重做。

## 7. 结论建议

**短期（当前批次）：不迁移。** 继续按团队分工修复 compose-cupertino 的现存问题；Glasmio 的收益不足以抵消 minSdk 抬升与工具链整体升级的风险，而且会与并行 UI 修改直接冲突。

**中期（独立技术验证）：做一次隔离 spike，不碰主分支。** 建议步骤：

1. 在 `TMP/glasmio-research/` 之外的独立分支/工作树里升级工具链（AGP 9.x / Gradle 9.x / Kotlin 2.4.x / JDK 21 / Compose BOM 2026.09.00），先验证 xray-core AAR 与 CI 能否通过。
2. 单独验证 `minSdk` 抬升到 31 是否可接受；若必须保留 24，则 Glasmio 路线直接否决，除非上游降基线或自行 fork 降级渲染（后者成本极高，不推荐）。
3. 用一屏（建议「全局」页，含 section/link/switch、顶栏按钮、下拉菜单、Alert）做组件对照验证，确认 backdrop host 接线、SfIcon 映射与视觉基线。
4. 在同一 AVD 上按 AGENTS.md 的 uiautomator 定位方式跑交互回归，并对比帧率/内存；参考上游 `docs/baseline.md` 的等编译条件方法，避免被预热差异误导。
5. 只有当 spike 全绿且产品接受 minSdk 31 时，才进入全量迁移；迁移顺序建议：主题/图标 → backdrop host 与分页 → 列表行 DSL → 导航/顶栏 → 菜单/Alert/Sheet → 移除 cupertino 与 haze 依赖。

**若产品不能接受 minSdk 31**：放弃整体迁移，改为选择性借鉴——例如参考 Glasmio 的断点折叠标题与动态字体语义，在现有 compose-cupertino 体系内局部实现。

## 8. 证据索引

| 内容 | 位置 |
| --- | --- |
| 库定位、模块、版本、demo API 要求 | `README.md:5-7,37,43,47-65,95-112` |
| 组件目录与 API 名称 | `docs/components.md:7-28` |
| backdrop host 契约与 API 33 限制 | `docs/backdrop.md:3-8,35,99-131,155` |
| 主题签名 | `glasmio-core/src/main/java/io/github/neoruaa/glasmio/core/GlasmioTheme.kt:96` |
| 列表/行/标题签名 | `glasmio-ui/src/main/java/io/github/neoruaa/glasmio/ui/IosLists.kt:116,181,315` |
| Switch / Button / IconButton | `glasmio-ui/.../GlassControls.kt:124`、`GlassButtons.kt:117,184` |
| 顶栏 / 菜单 / Alert / Sheet | `glasmio-ui/.../IosToolbars.kt:189`、`IosMenus.kt:607`、`IosAlerts.kt:105`、`IosSheets.kt:186`、`IosOverlays.kt:204` |
| 底部导航与 TabItem | `glasmio-ui/.../GlassBottomBar.kt:106,288,307` |
| 图标 API | `glasmio-icons/.../SfSymbol.kt:115,136` |
| 页面骨架与分页 | `glasmio-scaffold/.../GlasmioScaffold.kt:55,76`、`GlasmioNavigationScaffold.kt:520,546,573`、`IosPinnedListPage.kt:238` |
| 平台边界与第三方依赖 | `docs/migration-dependencies.md:19-25` |
| 版本与 minSdk | `build.gradle.kts:7-11,63-68`、`gradle.properties`、`glasmio-glass/build.gradle.kts`、`gradle/wrapper/gradle-wrapper.properties` |
| 发布 POM 交叉验证 | `https://repo1.maven.org/maven2/io/github/neoruaa/glasmio/glasmio-ui/0.1.4/glasmio-ui-0.1.4.pom` |
| 性能基线 | `docs/baseline.md:53-78` |
| 上游真实迁移经验 | `MIGRATION.md:40-92`、`CHANGELOG.md:3-51` |
| 本项目现状 | `app/build.gradle.kts:14-21,54-61,93-95`、`gradle/libs.versions.toml:1-13`、`app/src/main/java/com/lightpeak/app/ui/*.kt` |

本地克隆副本位于 `TMP/glasmio-research/repo/`（已 gitignore，仅用于本次核对，不入库）。
