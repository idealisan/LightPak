# LightPak → Glasmio 迁移方案评估

> 调研时间：2026-12-02 17:14–17:21（CST）
> 调研方式：只读研究。Glasmio 源码克隆到 `TMP/glasmio-migration/Glasmio/`（depth=1，未污染项目根目录）；LightPak 侧仅做 grep / 读取，未修改任何源码。
> 统计快照：2026-12-02 17:19。注意统计时其他成员正在并行修改 7 个 UI 文件（未提交改动），行数/`@Composable` 数可能有 ±1~2 的漂移，量级结论不受影响。

---

## 0. 结论摘要（先看这里）

**推荐：当前迭代采用方案 C（不迁移），把 Glasmio 作为独立的"视觉升级项目"另行立项评估。**

三条硬约束使"直接迁移"在本迭代不可行：

1. **平台基线不兼容（最高优先级）**：Glasmio `minSdk = 31`（AGSL 折射需 API 33）/ JDK 21 / compileSdk 37.1 / AGP 9.4.1 / Gradle 9.6.0；LightPak 为 `minSdk = 24` / JDK 17 / compileSdk 36 / AGP 8.9.1 / Gradle 8.11.1。迁移会把 Android 7.0–11（API 24–30）设备全部挡在门外，并强制升级整条构建链。
2. **改动量巨大且不是 1:1 替换**：当前 UI 有 10 个文件、2397 行、13 个 composable、90 处 cupertino import（34 个唯一符号）、`CupertinoText(` **80 处调用点**（另有 9 处 import）、`section`/`link`/`switch` DSL 约 71 处调用。Glasmio 没有 `CupertinoText` 的 1:1 对应物，也没有 `section { link {} }` 的 DSL；`section {}` 需改写为 `GlasmioGroupedList` / `GlasmioListRow` 的状态提升 API；`CupertinoScaffold` 需拆成 `GlasmioBackdropHost(sampledContent/overlayContent)` + `GlasmioScaffold` / `GlasmioPinnedListPage`。有效改动点约 300+，UI 代码约 60–80% 需重写。
3. **版本锁定与并行改动冲突**：A/B 方案需同时修改 Kotlin、Compose BOM、AGP、Gradle、JDK、compileSdk 六项锁定版本，并引入 9 个新传递依赖；而当前团队正并行修复 7 个 UI 文件（未提交改动），此时切库会直接冲突。

**依赖可获取性已澄清（不是阻塞）**：Glasmio 0.1.4 六个模块的 AAR/POM 实际已发布到 Maven Central（直连 `repo1.maven.org/.../glasmio-ui-0.1.4.pom` 返回有效 POM，已核对 BOM 2026.09.00 / foundation 1.12.1 / material3 1.4.0 / kotlin-stdlib 2.4.21）；`search.maven.org` 搜索接口显示 0 结果是索引滞后，不代表构件缺失。GitHub Releases 仅有 demo APK，但发布产物在 Central，无需自行构建 AAR。

此外，AGENTS.md 明确规定 **"UI 组件一律使用 compose-cupertino"**。任何迁移都必须先由用户明确授权修改这条规则，否则属于违规改动。

---

## 1. 调研对象：Glasmio 是什么

| 项 | 内容 |
| --- | --- |
| 仓库 | https://github.com/NEORUAA/Glasmio.git（Apache-2.0） |
| 定位 | Jetpack Compose UI 框架，1:1 复刻 iOS 27 Liquid Glass 的材质、动画、控件与交互 |
| 当前版本 | `VERSION_NAME=0.1.4`（2026-11-21 发布；首个提交 2026-10-26，**项目仅约 5 周历史**） |
| Maven group | `io.github.neoruaa.glasmio` |
| 模块（6 个） | `glasmio-core`（主题/色板/字体/连续圆角）、`glasmio-glass`（摄取背景/模糊/折射/液态菜单，含 C++/CMake 原生 so）、`glasmio-ui`（按钮/开关/输入框/列表/菜单/对话框/Sheet/工具栏/导航）、`glasmio-scaffold`（insets/折叠标题/overscroll/下拉刷新/Sheet 状态）、`glasmio-preference`（偏好行/编辑器）、`glasmio-icons`（SFCompose 符号/SF Pro 字形度量/图标解析器） |
| 声明的依赖 | `io.github.neoruaa.glasmio:glasmio-scaffold:0.1.4` + `glasmio-preference:0.1.4`（UI/Core/Glass/Icons 传递暴露） |
| **实际可用性** | 六个模块 0.1.4 已发布到 Maven Central（直连 POM 已核验，`packaging=aar`）；`search.maven.org` 搜索索引暂显示 0（滞后）。GitHub Releases 只放 demo APK。README/MIGRATION.md 中"publication pending"的说法已过时 |
| 与 LightPak 目标的相关性 | 高：同为"Android 上还原 iOS 观感"。但 Glasmio 目标是 iOS 27 液态玻璃，当前 compose-cupertino 是经典 iOS 风格；**这是视觉语言的代际切换，不是等价库替换** |

补充：`MIGRATION.md` 是 Glasmio 从自家另一个 App（MeiloX / `Ios27Components`）迁移的范例文档，里面的 API rename 表可作为组件映射参考，但它描述的是他们自己的历史代码，不是 LightPak 的迁移脚本，不能直接套用。

---

## 2. 当前 LightPak UI 代码统计

目录：`app/src/main/java/com/lightpeak/app/ui/`（10 个 .kt 文件）

### 2.1 总体规模

| 指标 | 数值 | 说明 |
| --- | --- | --- |
| 文件数 | 10 | 含 1 个从库里复制出来的 `CupertinoOverscrollEffect.kt`（461 行，非业务代码） |
| 总行数 | 2397 | 其中业务 UI 约 1936 行 |
| `@Composable` 函数 | 13 | 不含局部 `@Composable` lambda（如 `MainScreen.MoreMenu`） |
| cupertino import 行 | 90 | 分布在 9 个文件；`CupertinoOverscrollEffect.kt` 为 0 |
| cupertino 唯一导入符号 | 34 | 含 Experimental API 标记与枚举值 |
| `CupertinoTheme.*` 出现 | 29 | 色板/字体贯穿所有页面，是迁移的全局耦合点 |
| `CupertinoText(` 调用点 | 80 | 另有 9 处 import（token 合计 89）。**无 1:1 替代**，Glasmio 需用 `Text(style = GlasmioTheme.textStyles.xxx)` / `GlasmioTextStyles` 逐处改写 |
| `CupertinoIcons` 引用 | 17 | SF Symbol 名称体系与 cupertino icons 不同，需重映射 |
| `section(` / `sectionTitle(` | 27 / 27 | cupertino 专属 DSL |
| `link(` / `switch(` | 9 / 8 | 同上 |
| 其他组件调用 | 约 30 | TopAppBar 2、NavigationBar 2、NavigationBarItem 2、Scaffold 2、Button 3、IconButton 5、AlertDialog 5、DropdownMenu 3、CheckBox 2、BorderedTextField 2 等 |

### 2.2 分文件分布

| 文件 | 行数 | @Composable | cupertino import | 迁移敏感度 |
| --- | ---: | ---: | ---: | --- |
| `MainScreen.kt` | 376 | 2 | 29 | **极高**：Scaffold + TopAppBar + NavigationBar + 菜单 + 对话框 + 导航路由 + haze 全在此 |
| `SectionRows.kt` | 265→311* | 1 | 12 | **极高**：共享行组件，`section`/`link`/`switch` DSL 与自定义文本样式集中地 |
| `GlobalScreen.kt` | 279 | 2 | 14 | 高：全局页 + 域名/DNS 子页 |
| `EditScreens.kt` | 425 | 3 | 6 | 高：三类编辑页，含 `CupertinoBorderedTextField` |
| `ServerScreen.kt` | 195 | 1 | 7 | 中高 |
| `SubscriptionScreen.kt` | 151 | 1 | 6 | 中高 |
| `PolicyScreen.kt` | 120 | 1 | 5 | 中高 |
| `LogScreen.kt` | 72 | 1 | 2 | 中 |
| `ChoicePage.kt` | 53 | 1 | 9 | 中 |
| `CupertinoOverscrollEffect.kt` | 461 | 1 | 0 | **可直接删除**：若迁移，Glasmio 有自己的 `GlasmioOverscrollHost` |

\* `SectionRows.kt` 统计期间被并行编辑，行数从 265 增至 311。

### 2.3 关键耦合点（不只是"换 import"）

- **MainScreen.kt:159** `CupertinoScaffold` 的 `containerColor` / `appBarsBlurAlpha` / `hasNavigationTitle` 参数与业务导航深度绑定；`MainScreen.kt:163-166` 的注释明确记录了为绕过库 bug 而关闭大标题，迁移后该 workaround 需重新验证。
- **MainScreen.kt:30-32, 156-160, 283** `dev.chrisbanes.haze` 2.0.0-alpha03 与 cupertino 脚手架深度耦合（`hazeSource` / `hazeEffect` / `glassColor`）。Glasmio 自带 backdrop 采样与 `GlassSurface`，二者视觉模型重叠，**haze 依赖必须一并移除**，否则重复模糊/半透明叠加（也违反 AGENTS.md "不要自己再套一层"）。
- **SectionRows.kt:63-120** 所有编辑行都是 `LazySectionScope.item { padding -> ... }` + `CupertinoText` + `BasicTextField` + `CupertinoTheme.typography` 手写组合。Glasmio 的 `GlasmioTextField` / `GlasmioListRow` 没有 `padding` lambda 契约，需要重写布局逻辑，而非替换函数名。
- **主题色板**：`CupertinoTheme.colorScheme.*`（`tertiarySystemBackground` / `secondaryLabel` / `accent` 等）在 9 个文件出现 29 次；Glasmio 的 `glasmioColorScheme()` / `GlassAppearance` 是另一套 token，需重建映射表并重新调色。

---

## 3. 依赖兼容性核查

### 3.1 版本对照（全部为精确版本，来自各自版本目录 / 构建脚本）

| 项 | LightPak（当前锁定） | Glasmio 0.1.4（要求） | 是否冲突 |
| --- | --- | --- | --- |
| Kotlin | 2.2.10 | 2.4.21（root `build.gradle.kts` 的 compose plugin） | **冲突**，需升级 |
| Compose BOM | 2025.10.01（→ Compose 1.9.4） | 2026.09.00（foundation 1.12.1 / material3 1.4.0） | **冲突**，需升级 |
| compose-cupertino | 3.3.1（POM：Kotlin 2.2.10 / JetBrains Compose 1.9.3 / material3 1.9.0-beta03） | 不依赖 | **无法与升级后的 Compose 共存**（见下） |
| AGP | 8.9.1 | 9.4.1 | **冲突** |
| Gradle Wrapper | 8.11.1 | 9.6.0 | **冲突** |
| compileSdk | 36 | 37（minor 1 / SDK 37.1） | **冲突** |
| targetSdk | 36 | — | 需同步评估 |
| **minSdk** | **24** | **31** | **硬冲突**：manifest merger 会失败，除非上调到 31 |
| JDK / Java | 17（`jvmTarget = "17"`） | 21（Java 21） | **冲突** |
| NDK | 29.0.14033849（AGENTS.md 固定） | 27.1.12297006（glasmio-glass 原生） | 不一致；glass 自带预编译 so，但版本策略冲突 |
| 新增传递依赖 | — | navigation3-runtime 1.2.0、navigationevent-compose 1.1.2、miuix-navigation3-ui-android 0.9.3、miuix-ui-android 0.9.3、sfcompose 0.1.2、capsule 2.1.3、shapes 1.2.1、reorderable 3.1.0、material-icons-extended | 9 个新依赖，全部需纳入精确版本锁定 |
| 原生产物 | xray AAR（arm64 / x86_64，预构建随仓库提交） | glasmio-glass 含 C++/CMake，需 NDK 27 + CMake 3.22.1 | 需新增预构建 AAR 提交流程 |

### 3.2 compose-cupertino 共存问题（关键）

compose-cupertino 3.3.1 的 POM 明确声明 **Kotlin 2.2.10 / org.jetbrains.compose.foundation 1.9.3 / material3 1.9.0-beta03**，与当前 `libs.versions.toml` 的注释一致。Glasmio 要求 Compose BOM 2026.09.00（androidx compose foundation 1.12.1 / material3 1.4.0）。

因此**方案 B 的"两套组件库长期共存"在技术上不成立**：Gradle 会做版本仲裁，compose-cupertino 会被拉到远高于其声明的 Compose 版本，其行为（尤其 `CupertinoScaffold` 的布局/模糊、`section` DSL）无法保证；Kotlin 2.2.10 → 2.4.21 的 compiler/plugin 升级也可能触发 cupertino 的 compose compiler 兼容性问题。"渐进式"只能是"分页面分批改写 + 一次性全量升级底层"，过渡期风险并不会比全量替换低。

### 3.3 发布可用性核查（2026-12-02 实测，已修正）

- `https://search.maven.org/solrsearch/select?q=g:"io.github.neoruaa.glasmio"` → `numFound: 0`；`?q=glasmio` → `numFound: 0`（**搜索索引滞后，不能据此判断构件是否存在**）
- 直连 `https://repo1.maven.org/maven2/io/github/neoruaa/glasmio/glasmio-ui/0.1.4/glasmio-ui-0.1.4.pom` → **返回有效 POM**：`packaging=aar`、`compose-bom 2026.09.00`、`foundation 1.12.1`、`material3 1.4.0`、`kotlin-stdlib 2.4.21`，并依赖 `glasmio-glass 0.1.4` / `activity-compose 1.13.0` / `reorderable 3.1.0`（本机 curl 触发 429 限流，经 WebFetch 从另一出口核验成功）
- GitHub Releases：v0.1.4 / v0.1.3 / v0.1.2 只放 `Glasmio-demo.apk`，但**发布产物在 Maven Central，不依赖 Releases**
- README / MIGRATION.md 中"Maven Central publication is pending"的措辞已过时（CHANGELOG 0.1.0 即写"automated Central publication"）

**结论**：依赖可通过常规 `implementation("io.github.neoruaa.glasmio:glasmio-scaffold:0.1.4")` 解析，**无需 source composite 或本地发布**。真正的问题不是"拿不到构件"，而是"拿到构件后整条工具链与 minSdk 必须跟着升级"。注意 Glasmio 模块用 `api` 暴露 Compose BOM / foundation / material3，宿主即使只引一个模块也会被仲裁到 2026.09.00 BOM（Gradle 取最高版本），无法只局部使用旧版 Compose。

---

## 4. 三方案对比

### 4.1 总览表

| 维度 | A 全量替换 | B 渐进式（主题/脚手架先行，再逐页） | C 不迁移（保留现状） |
| --- | --- | --- | --- |
| 改动文件数 | 9–10（几乎全部 UI 文件）+ 5 个构建/配置文件 | 分 3 批：批1 2–3 文件；批2 4–5 文件；批3 2–3 文件 + 5 构建文件 | **0**（UI bug 修复由其他成员在现有库中完成） |
| 有效改动点 | 约 300+（import 90、`CupertinoText(` 调用 80、DSL 71、Theme 29、Icons 17、其余约 30、构建 5） | 同 A 总量，但拆成多次 PR；额外需要兼容层 | 0 |
| UI 代码改写比例 | 约 60–80%（2397 行中约 1400–1900 行） | 同左，且过渡期需维护双主题 | 0 |
| 构建链升级 | **必须**：Kotlin 2.4.21 / Compose BOM 2026.09.00 / AGP 9.4.1 / Gradle 9.6.0 / JDK 21 / compileSdk 37 | 同 A（第一步就要升级，无法真正渐进） | 无 |
| minSdk | **24 → 31**（丢失 API 24–30 设备） | 同 A | 保持 24 |
| 依赖变动 | +9 个新依赖 + 1 个含 native so 的 AAR；移除 haze、cupertino | 同 A，且过渡期 cupertino + Glasmio + haze 三者并存 | 无 |
| 功能回退风险 | **高**：4 个 tab + 编辑页 + 选择页 + 日志页 + 菜单/对话框/保存草稿等路由状态需全部重建；`MainScreen` 的 workaround 需重验 | **高且更长**：过渡期两套导航/主题状态同步易出错 | 无 |
| 视觉一致性风险 | **高**：需重建色板/字体 token 与全部图标名；iOS 经典风格 → iOS 27 液态玻璃是代际切换 | **极高**：两套视觉语言并存，用户可见不一致 | 无 |
| 依赖冲突风险 | **高**：cupertino POM 与 Glasmio 的 Compose 版本不兼容（见 3.2） | **最高**：长期版本仲裁冲突 | 无 |
| 合规风险 | **违规**：违反 AGENTS.md "UI 组件一律使用 compose-cupertino" 硬规则，需用户明确授权 | 同 A，且违规期更长 | 无 |
| 收益 | 获得 iOS 27 Liquid Glass 材质/动画/交互；长期可能有更活跃的 iOS 还原度 | 同 A，且可分批验收 | 保持当前已验证的构建与视觉；本迭代可专注修复具体问题 |
| 可回滚性 | 差（需回退 6 项版本 + 9 个依赖 + 全部 UI） | 中（按批次回退，但底层升级不可回退） | 好 |

### 4.2 各方案要点

**方案 A — 全量替换**
- 步骤：`libs.versions.toml` 全量改版本并新增 Glasmio 精确坐标 → 重建主题/色板/图标映射 → 以 `MainScreen` 为起点重写脚手架与导航 → 逐页重写 9 个业务 composable → 移除 cupertino 与 haze → 全量 UI 回归。
- 成本：约 300+ 改动点，2397 行 UI 的 60–80% 重写；构建链 6 项升级 + 9 个新依赖 + 原生 AAR 流程。
- 风险：功能回退（路由/草稿/菜单状态）、视觉不一致、版本仲裁冲突、minSdk 设备覆盖缩减。
- 适用：仅在用户明确要求"升级到 iOS 27 液态玻璃视觉"且接受构建链整体升级时。

**方案 B — 渐进式**
- 步骤：批 1 升级构建链 + 引入 Glasmio 主题 + `GlasmioBackdropHost` + `MainScreen` 脚手架（2–3 文件）；批 2 换 4 个 tab 列表页；批 3 换编辑/选择/日志页 + 删 cupertino/haze。
- **关键判断**：由于 3.2 的版本冲突，"渐进"只是 UI 分批，底层必须一次性升级；过渡期 cupertino 与 Glasmio 同时挂在同一个 Compose 2 年跨度版本上，属于最不稳定的中间态。
- 适用：必须在 A 已被批准的前提下，作为 A 的执行节奏（而非独立方案）。

**方案 C — 不迁移**
- 步骤：保持 compose-cupertino 3.3.1 与全部锁定版本不变；本迭代 UI 问题按具体 bug 逐项修复（团队其他成员正在进行）。
- 成本：0 迁移成本；风险 0；收益是保住已验证可构建的稳定和视觉基线。
- 适用：当前迭代（推荐）。Glasmio 记录为"未来视觉升级候选"，待 0.1.x 成熟、Maven Central 可解析、minSdk 可接受后再单独立项。

---

## 5. 推荐方案与理由

**推荐方案 C（本迭代不迁移）**，理由按权重排序：

1. **平台基线硬阻塞**：minSdk 24 → 31（AGSL 折射需 33）会放弃 Android 7.0–11 设备，这是产品覆盖决策；同时整条工具链（Kotlin/Compose/AGP/Gradle/JDK/compileSdk）必须一起升级。构件本身可从 Maven Central 正常解析，不构成阻塞。
2. **收益与当前任务不匹配**：团队当前目标是修复 UI 具体问题（导航、行组件、列表页、编辑页/日志页），这些问题在现有 cupertino 体系内可局部修复；换库会引入 300+ 新改动点，把"修 bug"变成"重做 UI"。
3. **版本锁定约定**：AGENTS.md 要求精确版本锁定且明确固定了 Kotlin 2.2.10 / Compose BOM 2025.10.01 / Gradle 8.11.1 / NDK 29.0.14033849。A/B 需要同时改 6 项核心版本并引入 9 个新依赖，属于需要用户单独批准的架构决策。
4. **库成熟度**：Glasmio 0.1.4 发布仅约 10 天、仓库历史约 5 周；其 `MIGRATION.md` 仍在用 0.1.0 坐标、README 仍写"Central publication pending"。作为 VPN 客户端的核心 UI 依赖，风险窗口过大。
5. **若未来决定迁移**：以方案 A 为目标、方案 B 为执行节奏，但必须先完成一次技术验证（spike）：在 `TMP/` 中用 source composite 编译一个最小宿主，验证 Kotlin 2.4.21 + Compose 2026.09.00 下现有 xray AAR / gomobile 集成、cupertino 移除后的 haze 替代、minSdk 31 决策，再决定是否动主仓库。

---

## 6. 需要的决策点（须用户明确授权）

1. **AGENTS.md 硬规则变更（最高优先级）**
   - 现有条款："UI 组件一律使用 compose-cupertino（io.github.robinpcrd:cupertino），不要自绘控件，也不要用 Material 3 默认组件外观。"
   - 任何迁移（A 或 B）都必须由用户明确授权修改这条规则，并定义新规则（例如"UI 组件一律使用 Glasmio"或"允许双库并存"）。未经授权改动属于违规。
2. **视觉目标确认**：Glasmio 复刻 iOS 27 Liquid Glass；当前 UI 是经典 iOS 风格。需确认用户要的是"换库修 bug"还是"升级视觉代际"。
3. **版本锁定变更授权**：是否允许升级 Kotlin 2.2.10→2.4.21、Compose BOM 2025.10.01→2026.09.00、AGP 8.9.1→9.4.1、Gradle 8.11.1→9.6.0、JDK 17→21、compileSdk 36→37。这会同步使 AGENTS.md"依赖版本锁定"段失效。
4. **minSdk 决策**：是否接受 24→31（放弃 Android 7.0–11 设备）。这是产品覆盖面决策，不是纯技术决策。
5. **依赖与传递依赖**：0.1.4 六个模块已发布到 Maven Central，无需自托管 AAR 或 source composite。需评估的是是否接受新增 9 个传递依赖（navigation3 1.2.0、navigationevent-compose 1.1.2、miuix-navigation3-ui-android 0.9.3、miuix-ui-android 0.9.3、sfcompose 0.1.2、capsule 2.1.3、shapes 1.2.1、reorderable 3.1.0、material-icons-extended）并全部纳入 `libs.versions.toml` 精确锁定；以及是否接受 `api` 暴露的 BOM 把整个项目仲裁到 Compose 2026.09.00。
6. **信息架构约束**：AGENTS.md 已明确"日志"入口在全局页二级入口、底部为 4 个 tab（全局/服务器/订阅/策略），且这是用户明确要求、不是遗漏。任何迁移必须保留该 IA，不得"顺手"加回第 5 个 tab。
7. **清理动作**：若决定迁移，`CupertinoOverscrollEffect.kt`（461 行复制代码）与 haze 依赖的删除需按 AGENTS.md 要求，在任务结束时整理成清单交用户确认，不在过程中执行删除。

---

## 7. 组件映射参考（A/B 方案的技术底稿）

| 当前（compose-cupertino 3.3.1） | Glasmio 对应 | 迁移难度 | 说明 |
| --- | --- | --- | --- |
| `CupertinoTheme` + `colorScheme` / `typography` | `GlasmioTheme` + `glasmioColorScheme` / `glasmioTypography` / `GlassAppearance` | 高 | token 模型完全不同，29 处引用需重映射 |
| `CupertinoScaffold` | `GlasmioBackdropHost(sampledContent/overlayContent)` + `GlasmioScaffold` / `GlasmioNavigationScaffold` / `GlasmioPinnedListPage` | 高 | 一个组件被拆成显式 backdrop host + 页面组件；`PaddingValues` 契约不同 |
| `CupertinoTopAppBar` | `GlasmioTopBar` / `GlasmioToolbarActionGroup` | 中高 | 参数模型不同（含大标题折叠状态） |
| `CupertinoNavigationBar` / `Item` | `GlasmioNavigationBar` / `GlasmioTabItem` + `rememberGlasmioNavigationScrollState` | 中高 | 需接线 `compactProgress` / `compactSize` / `onExpand`，新增 scroll state 概念 |
| `CupertinoText(`（80 处调用 + 9 处 import） | 无 1:1；`Text(style = GlasmioTheme.textStyles.xxx)` + `GlasmioTextStyles` / `IosTextStyle` | **最高** | 80 处逐点改写，且样式 API 不同 |
| `section {}` / `sectionTitle {}` / `link {}` / `switch {}`（约 71 处） | `GlasmioGroupedList` / `GlasmioListRow` / `GlasmioSectionTitle` / `GlasmioSwitch` | **最高** | 非 DSL、状态提升 API；`SectionRows.kt` 的 `item { padding -> }` 布局需重写 |
| `CupertinoButton` / `ButtonDefaults` | `GlasmioButton` / `GlasmioButtonDefaults` | 中 | emphasis/size 语义不同 |
| `CupertinoIconButton` | `GlasmioIconButton` | 低中 | — |
| `CupertinoIcons.*`（17 处） | `SfIcon` / `SfSymbol` / `GlasmioIcon` + resolver | 高 | 需建立 cupertino icon → SF Symbol 名称映射 |
| `CupertinoDropdownMenu` / `MenuAction` / `MenuPickerAction` | `GlasmioMenu` / `GlasmioMenuItem` / `GlasmioPopUpButton` | 中高 | 选择器语义需重新表达 |
| `CupertinoAlertDialog` / `destructive` / `cancel` | `GlasmioAlertDialog` + `GlasmioAlertButtonSpec` / `GlasmioAlertButtonRole` | 中 | role 模型不同 |
| `CupertinoCheckBox` | 无直接对应物（只能用 `GlasmioSwitch` 近似） | 高 | 复选框语义缺失，需自定义或改交互 |
| `CupertinoBorderedTextField` + `BasicTextField` | `GlasmioTextField` | 中高 | 编辑页需重写输入样式 |
| `CupertinoActionSheet`（当前未使用，选择页由 `ChoicePage.kt` 实现） | `GlasmioActionSheet` | 高 | 只是 surface 原语，需自行套 `GlasmioBottomSheet` |
| `CupertinoOverscrollEffect.kt`（本地复制） | `GlasmioOverscrollHost` | 低 | 可直接移除本地副本 |
| `dev.chrisbanes.haze` 2.0.0-alpha03 | `GlasmioBackdropHost` / `GlassSurface` | 高 | 与 cupertino 脚手架深度耦合，需整体替换 |

---

## 8. 数据来源与复核方式

- 项目统计：`grep` / `wc -l` 直接对 `app/src/main/java/com/lightpeak/app/ui/*.kt` 统计（2026-12-02 17:19 快照）。
- 当前依赖版本：`gradle/libs.versions.toml`、`app/build.gradle.kts`、`gradle/wrapper/gradle-wrapper.properties`。
- compose-cupertino POM：`~/.gradle/caches/modules-2/files-2.1/io.github.robinpcrd/cupertino/3.3.1/8943fd8900f71607d29afeca5092ca0a8802a15b/cupertino-3.3.1.pom`。
- Glasmio 信息：`TMP/glasmio-migration/Glasmio/` 下的 `README.md`、`CHANGELOG.md`、`MIGRATION.md`、`build.gradle.kts`、`gradle.properties`、各 `glasmio-*/build.gradle.kts`、`docs/components.md`、`docs/migration-dependencies.md`、`.github/workflows/release.yml`。
- Maven Central 可用性：`search.maven.org` Solr API（2026-12-02 两次查询 `numFound: 0`，系索引滞后）；直连 POM `repo1.maven.org/maven2/io/github/neoruaa/glasmio/glasmio-ui/0.1.4/glasmio-ui-0.1.4.pom` 核验为有效 AAR POM（本机 curl 429，WebFetch 成功）。
- 队友互补调研：`docs/010-GLASMIO_RESEARCH.md`（库能力、组件对照表、分阶段 spike 建议、证据索引）。
- 项目规则：`C:\Users\songcheng1\developer\pp\LightPak\AGENTS.md`、`C:\Users\songcheng1\developer\AGENTS.md`。
