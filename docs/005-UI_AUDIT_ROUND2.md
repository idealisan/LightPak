# LightPeak 第二轮 UI/UX 只读审查报告

审查人：ui-audit-2（LightPeak UX 团队）
日期：2026-12-01
范围：`app/src/main/java/com/lightpeak/app/ui/*`、`vm/MainViewModel.kt`、`vpn/*`、`MainActivity.kt`
依据：Apple HIG（Bars / Navigation / Menus / Lists / Materials / Motion）、compose-cupertino **3.3.1** 库字节码（`TMP/cupertino-inspect/cupertino/classes.jar`、`cupertino-core/classes.jar`，由项目内已提取的 AAR 反查 API 与默认值）、`docs/001-UX_GUIDELINES.md`。

> 说明：`TMP/*.png` 截图时间为 12-01 22:35–23:04，均早于当前未提交改动（顶栏 ellipsis 改造），**不能作为当前代码的证据**。本报告结论全部来自当前源码与库 API/默认值，不凭审美判断。

## 结论摘要

1. **枚举字段没有用文本输入**：协议/传输/安全/uTLS 指纹/策略类型/策略动作全部经 `labeledPicker` → `MenuPickerAction` 选择（`SectionRows.kt:110-159`、`EditScreens.kt:82,88,99,100,212,214`）。用户关心的这一点**已达标**。真正的问题在别处：选择器提供了当前表单无法配置的协议，属于 P0。
2. **底部 Tab Bar 就是库现成组件**，当前确实在用（`MainScreen.kt:173-197` 的 `CupertinoNavigationBar` + `CupertinoNavigationBarItem`），组件选型正确；观感差来自**参数偏离 demo 默认值**（固定 `glassColor`、两个 `false`、去掉 divider），不是组件本身。
3. **顶栏左右按钮位置别扭的根因是槽位用错**：ellipsis 被放进了 `navigationIcon`（该槽位专用于返回），加号放在 `actions`，形成左右不对称的两个孤立按钮；库把两个按钮都设计在 `actions` 这个 `RowScope` 里。`navigationIcon` 空着或只放 `CupertinoNavigateBackButton`。
4. **库 3.3.1 的 Android 模糊不是高斯模糊**：`HazeNode.draw()` 实测只有 `drawContent()` + `drawRect(tint)`，没有 RenderEffect/blur kernel；项目自身也没有加 CPU 模糊。**不存在自绘 CPU 模糊风险**，但所谓“Liquid Glass”在 Android 上实际只是半透明色块，这是“质感差”的技术根因。
5. 最严重的两个问题：**代理端口逐字符输入触发内核服务反复重启**（P0），**删除类操作无二次确认、列表删除还不带红色**（P0）。

---

## P0（不能接受，必须修）

### P0-1 代理端口输入：每敲一个合法字符就重启 VPN/代理服务，非法字符静默丢弃
- 位置：`GlobalScreen.kt:147` + `MainViewModel.kt:109-117,104-107,119-122`
- 事实：`labeledField("代理端口", global.listenPort) { vm.setListenPort(it) }` 把每次 `onValueChange` 直接接到 `setListenPort`；后者每次合法输入都执行 `updateGlobal(...)` **再** `applyServiceFlags()` → `startForegroundService(ACTION_RESTART)`。输入 `10808` 会重启 5 次 xray 服务；输入 `/`、字母或清空输入框时，`setListenPort` 只 `appendLog("端口必须是 1–65535 的数字")` 后 return，字段不更新——用户看不到任何界面反馈（日志在“日志” tab）。
- 危害：配置页打字即可打断正在运行的 VPN，且输入陷阱无法退格重输。
- 修复：该行改为本地草稿 state（初值 `global.listenPort`），`CupertinoTextField(keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))`；只在键盘 Done / 失焦时校验并调用一次 `setListenPort`；错误在字段下方就地显示（`isError = true`），不要只写日志。端口代理关闭时该行应 `enabled = false`。

### P0-2 破坏性操作没有二次确认；列表里的“删除”甚至没有标红
- 位置：`ServerScreen.kt:57`（菜单“删除当前节点”只标了 `destructive = true`）；`EditScreens.kt:119,171,224`（编辑页删除区）；`SubscriptionScreen.kt:64`（`actionRow("删除…")` 未 destructive）；`PolicyScreen.kt:47`（`actionRow("删除第 N 条规则")` 未 destructive）；`LogScreen.kt:34`（“清空日志”仅菜单标红）。
- 事实：库 3.3.1 提供 `CupertinoActionSheet`（`CupertinoDialogsKt.CupertinoActionSheet-JXYZ-CY` + `AlertDialogActionsScope.destructive{} / cancel{}`），项目一处都没用。`MenuAction(contentColor=...)` 和 `actionRow(destructive=true)` 只改颜色，不起确认作用；订阅/策略列表的删除连颜色都是普通色。
- 修复：所有删除/清空统一走 `CupertinoActionSheet { destructive { ... }; cancel {} }`；`SubscriptionScreen.kt:64`、`PolicyScreen.kt:47` 改 `actionRow(..., destructive = true)`；`SectionRows.kt:93` 和 `MainScreen.kt:132` 的硬编码 `Color(0xFFFF3B30)` 改为 `CupertinoColors.systemRed`（库 `theme.CupertinoColorsKt.systemRed`，跟随深浅色）。

### P0-3 协议选择器提供了当前表单无法配置的协议
- 位置：`EditScreens.kt:29-32`（`PROTOCOLS` 含 `wireguard/hysteria/masque/reality` 等）、`EditScreens.kt:82-102`（条件字段只有 WS/HTTPUpgrade 的 path/host、gRPC 的 service/authority）。
- 事实：选中 `wireguard` 后 `wgPreSharedKey/publicKey/shortId/wgKeepAlive/wgMtu/wgLocalAddr` 等必填项（`Models.kt:55,62-65,76-78`）没有任何输入入口；选中 `security=tls/reality` 后 `sni/alpn/publicKey/shortId`（`Models.kt:72,76-77`）也没有入口。用户能选出一个**保存后必然不可用**的配置。
- 修复：要么把 `PROTOCOLS`/`SECURITIES` 收窄到表单已支持的项，要么补齐对应条件字段组并做必填校验，二者选一；不要保留“可选但配不通”的项。

---

## P1（明显影响 iOS 质感/易用性）

### P1-1 顶栏槽位用错：ellipsis 占据 `navigationIcon`，加号孤零零在 `actions`
- 位置：`MainScreen.kt:94-170`。
- 库事实（`CupertinoTopBarsKt` 常量池）：
  - `CupertinoTopAppBar(title, modifier, navigationIcon, actions, windowInsets, isTransparent, isTranslucent, divider, colors)`；
  - 库另有专用 `CupertinoNavigateBackButton(onClick, modifier, enabled, size, shape, colors, border, contentPadding, interactionSource, icon, title)`，默认图标 `CupertinoIcons.Default.Outlined.ChevronBackward`，RTL 自动换 `ChevronForward`，并带**上一级标题**文字。`navigationIcon` 就是为它准备的槽位。
  - `navigationIcon` 与 `actionIcons` 槽位各只有 `TopAppBarHorizontalPadding = 4.dp` 外边距；按钮默认 `CupertinoButtonTokens.IconButtonSize = 44.dp`。所以按钮贴边是库的默认几何，不是 bug；**难看的原因是左右槽位语义错位**，不是距离数值。
  - `actions` 是 `RowScope`，库只提供 contentColor 和 4dp 右内边距，多个按钮要自己排（同 Row 内相邻，勿再加自定义边缘 padding）。
- 具体表现：根 tab 页左侧一个 `…`（`MainScreen.kt:105-142`）、右侧一个 `+`（`MainScreen.kt:156-167`），两个不同语义的按钮被拆到两端；子页面又把左侧换成手搓的 `CupertinoIconButton + ChevronBackward`（`MainScreen.kt:98-104`），没有上一级标题、无 RTL 镜像。
- **明确方案（完全使用库自带布局）**：
  1. 根 tab 页（`"全局"`）：`navigationIcon` 留空；`…` 与 `+` **都放进 `actions` 同一个 `RowScope`**，用 `Box` 给 `…` 锚定 `CupertinoDropdownMenu`；两按钮之间用库按钮自身尺寸自然相邻，不再给单个按钮加偏移。若同一页不需要两个动作就只留一个，不再出现“左 … 右 +”的对称错觉。
  2. 子页（编辑页 / 域名策略 / DNS 预设）：`navigationIcon = { CupertinoNavigateBackButton(onClick = back, title = { CupertinoText("上一级标题") }) }`；`actions` 只放“保存”（编辑页）。`CupertinoNavigateBackButton` 已内置标准 chevron、44pt 触控与 RTL。
  3. **不要把加号做成 `CupertinoNavigationBarItem`**：Tab item 的 API 是 `selected/onClick/icon/label/alwaysShowLabel/colors`，语义是切换页面，没有“动作按钮”槽位；HIG 也不允许在 tab bar 放创建动作。
  4. `CupertinoTopAppBar` 的 4dp 边距与 44dp 按钮保持库默认，不要为“离边远一点”给按钮套 `Modifier.padding`。

### P1-2 菜单是平铺大杂烩，重复项 + 破坏性项沉底
- 位置：`MainScreen.kt:75,113-140`；`ServerScreen.kt:35-60`（服务器页菜单有 8+ 项）。
- 事实：库支持 `MenuSection(title){}`、`MenuDivider`、`MenuTitle`（`CupertinoDropdownMenuKt`），项目全部不用，所有 `MenuActionSpec` 平铺；“新增服务器”同时出现在右上角 `+`（`MainScreen.kt:158`）和菜单第一项（`ServerScreen.kt:37`）；“删除当前节点”是无分组的最后一项。
- 修复：用 `MenuSection` 分成「节点 / 当前节点 / 危险操作」组，危险组前加 `MenuDivider`；移除与 `+` 重复的“新增服务器”菜单项，或反过来移除 `+` 只保留菜单（二选一，避免双入口）。

### P1-3 标题层级只有一行小标题，没有 Large Title
- 位置：`MainScreen.kt:96`（`title = { CupertinoText(title) }`），`CupertinoScaffold` 未设 `hasNavigationTitle`（`MainScreen.kt:91-93`）；五个根页无 `CupertinoNavigationTitle`。
- 库事实：`CupertinoTopBarsKt` 提供 `CupertinoNavigationTitle(modifier, maxFontScale, maxFontScaleDistance, paddingValues, content)`，随滚动折叠、支持 Dynamic Type；`CupertinoScaffold` 有 `hasNavigationTitle` 参数。
- 修复：根 tab 页在内容区放 `CupertinoNavigationTitle { CupertinoText(titles[tab]) }` 并让 scaffold 感知，子页保留 inline 标题。这是“iOS 质感”最直观的缺失之一。

### P1-4 表单控件全部手搓，没有用库的 section 行 DSL
- 位置：`SectionRows.kt:30-159` 自定义 `labeledRow / labeledField / labeledPicker / actionRow / plainTextRow`；`EditScreens.kt:80-115` 等。
- 库事实：3.3.1 已提供 `LazySectionScope.dropdownMenu(...)`、`LazySectionScope.textField(...)`、`LazySectionScope.switch(...)`、`LazySectionScope.link(...)`（`LazySectionScopeKt`），以及 `SectionScope.SectionDropdownMenu / SectionTextField / Picker`。项目用 `Row + heightIn(44.dp) + width(220.dp)` 自己拼，必然在对齐、内边距、Dynamic Type、错误态上与库不一致。
- 修复：`labeledPicker` 改成 `section { dropdownMenu(...) { MenuPickerAction(...) } }`；`labeledField` 改成 `section { textField(...) }` 并传 `keyboardOptions`；只读行用 `link(trailingIcon = {})` 或库原生行。保留 `MenuPickerAction` 作为枚举选择方式不变。

### P1-5 表单字段宽度写死 220.dp；数字/密码字段缺少键盘与显示切换
- 位置：`SectionRows.kt:66-76`。
- 事实：`Modifier.width(220.dp)` 在窄屏会挤压 label 或溢出；端口（`EditScreens.kt:84`、`GlobalScreen.kt:147`）没传 `KeyboardOptions(keyboardType = Number)`；UUID/密码用 `PasswordVisualTransformation()` 但 `CupertinoTextField` 支持 `trailingIcon`，可以放“显示/隐藏”切换，当前没有。
- 修复：字段用 `Modifier.weight(1f)`；端口字段传数字键盘；密码字段加 trailing 图标切换 `visualTransformation`。

### P1-6 条件字段与安全开关状态不匹配
- 位置：`EditScreens.kt:99-107`。
- 事实：`security = none` 时仍显示 `uTLS 指纹`选择器与 `允许不安全证书`开关（无意义且误导）；`security = tls/reality` 时缺少 SNI/ALPN/publicKey/shortId。
- 修复：`fingerprint` 与 `allowInsecure` 仅在 `security != "none"` 时显示；补齐 tls/reality 条件字段（与 P0-3 同批）。

### P1-7 五个 tab 共用一个 LazyListState，滚动位置串台
- 位置：`MainScreen.kt:74`（`rememberLazyListState()` 只有一个），传入所有页面 `MainScreen.kt:222-232`。
- 事实：在“日志”滚到底再切“服务器”，服务器列表会继承滚动偏移；`LogScreen.kt:24-26` 的自动滚底也依赖同一 state。
- 修复：每个 tab / 每个 route 各自 `rememberLazyListState()`（可用 `key(route.kind)` 或 map），不要跨页面复用。

### P1-8 返回按钮不是库的返回按钮
- 位置：`MainScreen.kt:98-104`。
- 事实：手搓 `CupertinoIconButton + CupertinoIcons.Outlined.ChevronBackward + "返回"`；库 `CupertinoNavigateBackButton` 可用且默认支持 RTL 与上一级标题。
- 修复：见 P1-1 第 2 条。同时把 `back` 的标题改为上一级页面名（如编辑服务器 → “服务器”），符合 HIG。

### P1-9 转场未处理 Reduce Motion / 无手势返回
- 位置：`MainScreen.kt:208-218`（固定 350ms `AnimatedContent`）。
- 事实：`docs/001-UX_GUIDELINES.md:31-37,72` 已记录库有 `cupertinoPredictiveBackAnimation` / `cupertinoStackAnimator`；当前实现既没有可中断手势，也没有 `Reduce Motion` 分支。
- 修复：最低成本是在 `LocalContext` 读 `AccessibilityManager.isReduceMotionEnabled`，开启时改 `fadeIn/fadeOut`；下一步再接库的 predictive back。

### P1-10 通知权限流程缺少理由说明与状态复核
- 位置：`GlobalScreen.kt:51-59,77-93`。
- 事实：开关直接触发系统权限弹窗，没有前置说明；拒绝后只写日志（`vm.appendLog`），用户看不到；权限后来被系统撤销时 `global.speedNotification` 仍为 `true`，开关显示开但通知不工作，且无重试入口。
- 修复：开启前用 `CupertinoAlertDialog` 说明用途；拒绝时在页面就地提示；在 `RESUMED` 复核 `POST_NOTIFICATIONS` 状态并同步开关。

---

## P2（打磨项）

- **P2-1 当前节点行失去 chevron**：`ServerScreen.kt:85-94` 当前节点显示 checkmark 替代 `LabelChevron()`，但该行仍可点击进入编辑，用户看不出可导航。建议同时显示 checkmark + chevron，或把选中态改到 leading 位置。
- **P2-2 选项页用 `link` 语义**：`GlobalScreen.kt:167-184` 在选择项上用 `link` + checkmark（视觉已去 chevron），但语义是“导航”；HIG 选项行应使用选择/picker 行。用户要求“选完不返回”可以保留，但建议换成库的选择行而非 `link`。
- **P2-3 空状态是假行**：`ServerScreen.kt:71`、`SubscriptionScreen.kt:55`、`PolicyScreen.kt:39`、`LogScreen.kt:47` 用 `labeledRow("列表", "还没有…")`，label“列表”没有信息量。改为居中空状态文案 + 创建入口。
- **P2-4 Tab 图标风格不统一**：`MainScreen.kt:66-72` 前三项 `Filled`、后两项 `Outlined`，且 selected 状态只靠颜色（`MainScreen.kt:181`）。库图标集中有 Bell/House/PersonCropSquare 的 filled 版，但没有 WrenchAndScrewdriver/ListBullet 的 filled 版；至少要统一为“选中 filled / 未选中 outlined”，无 filled 版的图标可统一用 outlined + 颜色区分。
- **P2-5 日志正文可读性**：`LogScreen.kt:49-51` 用 `plainTextRow`（`CupertinoText` 默认样式）逐行渲染内核输出，建议等宽字体 + 自动换行 + 行距。
- **P2-6 错误行位置**：`EditScreens.kt:108,164,215` 把校验错误放在 section 末尾的只读“错误”行，离出错字段很远；建议就地显示在对应字段下或用 `CupertinoAlertDialog`。
- **P2-7 分享链接脱敏显示**：`SubscriptionScreen.kt:61` 已做 `redactSubscriptionUrl`，但 `GlobalScreen.kt:147` 端口代理关闭时仍可编辑，与“共享给局域网”禁用态不一致（见 P0-1）。

---

## 专题 A：底部 Tab Bar 与半透明/模糊的结论

### A1 是否应直接用库现成组件？——是，而且当前已经在用
- `CupertinoNavigationBar` 就是库提供的**完整底部 Tab Bar** 组件，签名 `CupertinoNavigationBar(modifier, containerColor, windowInsets, isTransparent, isTranslucent, divider, content)`；内容槽用 `CupertinoNavigationBarItem(selected, onClick, icon, modifier, enabled, label, alwaysShowLabel, ...)`。
- 当前 `MainScreen.kt:173-197` 正是这样用的。**组件选型正确，无需自绘，也不应在其中加动作按钮**（见 P1-1 第 3 条）。

### A2 参数偏离 demo 默认值导致观感差
| 参数 | 库默认 / demo 写法 | 当前代码 | 后果 |
|---|---|---|---|
| `containerColor` | `CupertinoNavigationBarDefaults.containerColor` = `ColorScheme.tertiarySystemBackground`（不透明） | `glassColor` = 同色 `@0.72`（`MainScreen.kt:89,177`） | 常驻半透明色板，内容滚动时只是“透出一点”，不是动态材质 |
| `isTranslucent` / `isTransparent` | demo 用 `isNavigationBarTransparent(scrollState)` / `isTopBarTransparent(scrollState)` 驱动 | 两个都恒 `false`（`MainScreen.kt:144-145,174-175`） | 滚动到顶/底没有材质过渡，永远同一张“板” |
| `divider` | `CupertinoNavigationBarDefaults.divider`（顶部 1px 发丝线） | `divider = {}` 移除（`MainScreen.kt:146,176`） | 内容滚到栏下时没有分隔，边界糊 |
| `appBarsBlurAlpha` | 默认 `CupertinoScaffoldDefaults.appBarsBlurAlpha` | 显式 `0.3f`（`MainScreen.kt:93`） | 见 A3：实际只降低 tint 强度，不产生真模糊 |
| `CupertinoScaffold.containerColor` | 默认 `systemBackground` | `secondarySystemBackground`（`MainScreen.kt:92`） | 与 `section` 自带的 `systemGroupedBackground`/`secondarySystemGroupedBackground` 叠加，深浅色对比需截图复核 |

**结论**：观感差来自“固定色 + 关 scrim/divider + 不跟随滚动”，不是 Tab Bar 组件本身。修法：恢复库默认 `containerColor`/`divider`，用共享滚动状态驱动 `isTransparent`/`isTranslucent`（与 `isTopBarTransparent` / `isNavigationBarTransparent` 配套）。

### A3 是否还有 CPU 模糊风险？是否有更合适的原生/GPU 方案？——只给结论
- **没有自绘 CPU 模糊**。库 3.3.1 的模糊链路是 `CupertinoScaffold` → `HazePlatformKt.haze(...)` → `HazeNode`；但 `HazeNode.draw()` 字节码只有 `drawContent()` + 对每个 area `drawRect(tint)`，**没有 RenderEffect、没有 blur kernel、没有 Bitmap 采样**。所谓模糊实际是一次 tint 覆盖。
- 因此 `appBarsBlurAlpha = 0.3f` 只改变整体 alpha，不会带来 CPU 逐像素模糊开销；也没有必要为“性能”关掉它。
- 若要真正接近 Liquid Glass：结论是**不要自绘 CPU 模糊**。可选路径只有两条：①继续用库的 Haze/tint，把精力放在恢复滚动驱动的透明度和发丝线（成本最低、最像 demo）；②在 API 31+ 用 Android 原生 `RenderEffect.createBlurEffect` 经 `Modifier.graphicsLayer { renderEffect = ... }` 做 GPU 模糊，API < 31 回退到库的 tint。项目 `minSdk = 24`，必须保留回退分支。

---

## 修复优先级建议

1. **P0-1** 端口输入草稿化 + 单次提交（同时修掉服务重启与静默失败）。
2. **P0-2** 全站删除/清空接 `CupertinoActionSheet`，列表删除标红并用主题红。
3. **P0-3** 收窄协议/安全选项或补齐条件字段。
4. **P1-1 / P1-8** 顶栏槽位重排：`navigationIcon` 只放 `CupertinoNavigateBackButton`，`actions` 放 `+`/`…`；Tab Bar 不放动作按钮。
5. **A2 + P1-3** 恢复库默认 Bar 参数 + 滚动驱动透明 + Large Title。
6. **P1-2 / P1-4 / P1-5 / P1-6 / P1-7** 菜单分组、库 section DSL、键盘/密码、条件字段、独立滚动状态。
7. **P1-9 / P1-10 / P2-*** 动效可访问性、权限流程与打磨项。

## 附：关键证据索引

- `MainScreen.kt:89-93,94-170,173-197,208-218` — 顶栏/底栏参数与转场
- `EditScreens.kt:29-39,80-124,161-230` — 枚举选项与表单字段
- `SectionRows.kt:30-159` — 自定义行与 `labeledPicker`/`labeledTextPicker`
- `GlobalScreen.kt:51-59,61-149,154-188` — 连接/共享分组、端口字段、权限、选项页
- `ServerScreen.kt:35-60,69-97`；`SubscriptionScreen.kt:28-45,53-67`；`PolicyScreen.kt:25-29,37-49`；`LogScreen.kt:28-37,39-54` — 菜单与删除项
- `MainViewModel.kt:104-117` — `applyServiceFlags()` 与端口校验
- 库 3.3.1：`CupertinoTopBarsKt`（`CupertinoTopAppBar` / `CupertinoNavigateBackButton` / `CupertinoNavigationTitle`）、`CupertinoNavigationBarKt`、`CupertinoDropdownMenuKt`（`MenuSection`/`MenuDivider`/`MenuPickerAction`）、`CupertinoDialogsKt`（`CupertinoActionSheet`）、`LazySectionScopeKt`/`SectionScopeKt`（原生行 DSL）、`CupertinoScaffoldKt` + `HazeNode`（tint-only 模糊）。
