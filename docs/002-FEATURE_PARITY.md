# LightPeak 功能对齐审计：sun-ray 桌面 GUI vs Android 客户端

- 审查日期：2026-12-01
- 桌面参考：`/Users/songcheng/Developer/sun-ray`（HEAD `cef95e2`，tag v0.20.22）
- Android 现状：`/Users/songcheng/Developer/LightPak`（`app/src/main/java/com/lightpeak/app/**`、`gobridge/**`）
- 审查方式：只读代码审查 + `git log --oneline` 提交历史回溯；唯一写入文件为本报告。

## 来源标记约定

| 标记 | 含义 |
| --- | --- |
| 业务实现 | sun-ray 自己编写的逻辑（通常在 `main.go` / `*_gui.go` / `*_shared.go`） |
| UI 库自带 | 来自内嵌的 `github.com/egoist/mygo/ui` 控件与交互（`Selection`、`SortOrder`、`CellMenu`、`Selectable()`、`Clipboard` 等），桌面用户实际可用但不在业务代码里 |
| 需自行实现 | Android 侧没有现成代码，必须新增（若 gobridge 已有纯逻辑，会特别注明） |

> 关键判断：桌面的**多选、表头排序、行右键菜单、文本可选中**均来自 UI 库；把选择集正确映射到"删除/复制/测速/更新"目标才是 sun-ray 的业务代码（`main.go:1840-1917`、`gui_speedtest.go:31-58`）。Android 的 compose-cupertino 3.3.1 **没有**对应的 EditButton / 选择模式组件，需自行实现状态机（见第六节）。

---

## 一、服务器列表

| 功能项 | 桌面实现位置（来源） | Android 现状 | 差距 | 建议实现方案 | 优先级 |
| --- | --- | --- | --- | --- | --- |
| 节点表格：当前/名称/协议/地址/端口/延迟/速度 7 列 | `main.go:1125-1284`（业务实现，表格渲染 `1187-1268`；表格/列布局 UI 库自带） | `ServerScreen.kt:56-84` 仅单列 `link`，标题 + 副标题显示协议/地址/端口 | 无多列视图，延迟/速度无处展示 | 用 `CupertinoSection` 的 link 保留 iOS 分组列表；副标题追加"延迟 xx ms / ↓xx"；不照搬桌面表格（违反 HIG） | P1 |
| 多选：单击选中、Shift 连选、Cmd/Ctrl 点选、拖拽框选 | `mygo/ui/selection.go:23`、`list.go:942-952`（**UI 库自带**）；`main.go:1137-1139` 把列表 Key/Selection/Selected 绑到服务器 ID（业务实现） | 完全缺失 | 选择状态、选择 UI、选择语义都没有 | 新增 `ServerUiState(selectedIds: Set<String>, editMode: Boolean)`；iOS 用 Edit 按钮进入选择模式（见第六节） | P0 |
| 批量删除（选中多行一次删除；右键菜单行若属选择集则删整个选择集） | `main.go:1876 deleteSelected`、`1882 deleteTargets`、`1892 deleteServers`（业务实现） | `MainViewModel.kt:132-139 removeServer(id)` 只删单个；UI 仅"删除当前节点"菜单项 `ServerScreen.kt:46` | 无批量删除、无右键删除 | `removeServers(ids: Set<String>)` 一次落盘；删除当前节点时自动改选，删除前后校验 activeId；破坏性操作用 `CupertinoActionSheet` 确认 | P0 |
| 批量复制节点（复制配置） | `main.go:1857 duplicateSelected`（业务实现）；提交 `35de632` | 无 `duplicate` 能力 | 无法复制节点做变体 | `duplicateServers(ids)`，新 ID、名称加" 副本" | P1 |
| 批量测速（选中则测选中，未选中则测**过滤后全列表**；过滤隐藏的不测） | `gui_speedtest.go:23-58 testTargets/testTargetsFor`、`62-110 runTestsFor`（业务实现）；提交 `30578b1` 专门修复"测速作用于过滤列表内的整个选择集" | `MainViewModel.kt:186-198 testLatency()` 只测当前节点且仅 TCP 延迟，结果只写日志 | 无批量、无过滤联动、无下载速度、无进度与失败态、结果不持久化 | 新增 `testServers(ids)`（串行，避免抢带宽），`testState[serverId]` 记录 running/failed；测速逻辑参考 `speedtest.go` 在 gobridge 内做临时内核 + SOCKS 测速 | P0 |
| 测速结果持久化并显示 | `main.go:98-105` 写入 `cfg.Results`，`1231-1257` 显示延迟/速度；`1dc4984` 引入（业务实现） | `Models.kt:16 results`、`99-103 ServerResult` 字段已存在但**无任何读写**；`testLatency` 只 appendLog | 数据模型已有，链路未接通 | 测速成功后写回 `AppConfig.results`；`ServerScreen` 显示；地址/端口/协议变更时删除旧结果（对齐 `main.go:1926-1928`） | P1 |
| 按列排序（名称/协议/地址/端口/延迟/速度，升序降序，无结果者恒排末尾） | 表头点击排序 UI `mygo/ui/table.go:49 SortOrder`（**UI 库自带**）；排序业务 `main.go:1936 applySort`、`1972 sortByResult`；提交 `7535d65` | 无排序 UI，列表按配置顺序 | 无法按延迟/速度挑节点 | 右上角菜单加"排序"子项（`CupertinoDropdownMenu` 或 `CupertinoActionSheet`），VM 提供 `sortServers(key, descending)`；按 results 排序时无结果排末尾 | P1 |
| 按订阅分组过滤（所有 / 未分类 / 每个订阅一项，重名自动编号） | `main.go:1289-1302 serverFilterOptions`、`1334-1357 filteredServerRows`；提交 `0276fbf`（业务实现；下拉控件 `ui.Select` 为 UI 库自带） | 无过滤；`ServerConfig.subscriptionId` 字段存在但未用于分组展示 | 节点多时无法按订阅查看，订阅分组不可见 | 列表顶部加 `CupertinoSearchTextField`（关键字）+ 分组筛选 `CupertinoSegmentedControl`/菜单；过滤后选择集与测速范围必须联动 | P0 |
| 设为当前节点 | `main.go:1165-1169` 工具栏、`1200-1201` 右键、`1278-1281` 回车（业务实现；快捷键/菜单 UI 库自带） | `MainViewModel.kt:149 setActive()` **存在但 UI 从未调用**；`ServerScreen.kt:28/40/62` 只读取 `activeId` 用于显示 ✓ 与"编辑/删除当前节点" | 用户无法切换当前节点（删除当前节点后靠 `ConfigRepository.normalize` 兜底选第一个） | 右上角 `MenuSection("节点")` 内插入 `MenuPickerAction(isSelected = active, onClick = { vm.setActive(server.id) })`——库自带勾选标记，无需改菜单整体结构；属功能性缺陷，优先修复 | P0 |
| 复制分享链接（选中则批量复制，每行一个 URL；右键行若属选择集则复制整个选择集） | `sharelink_gui.go:61-87 copyShareLinks/copySelectedURLs`；提交 `05b481d`（业务实现；剪贴板 `mygo.Clipboard` UI 库自带） | `ServerScreen.kt:43-46` 只复制**当前**节点（`MainViewModel.kt:200-202 shareServer`） | 无批量导出、无失败提示 | VM 新增 `shareServers(ids): Pair<String, List<String>>`；批量复制后 `appendLog("已复制 N 个节点分享链接")` 并逐条报告不支持的协议 | P1 |
| 从剪贴板导入分享链接/Base64 订阅内容 | `sharelink_gui.go:22-55 importShareText`、`91-98 importFromClipboard`；提交 `05b481d`（业务实现） | `ServerScreen.kt:35-39` 调用 `vm.importText`；`MainViewModel.kt:159-178` 已支持两种解析 | 基本对齐；Android 不报告"跳过行数"，导入后不切回"所有"过滤（Android 暂无过滤） | 沿用现有 `importText`；补返回 `added/skipped` 并提示；实现过滤后自动切回"所有" | P1 |
| 行右键菜单（设为当前/复制 URL/测试/删除，点击单元格任意位置可唤起） | `main.go:1198-1213`；提交 `6f82af5`、`1857057`（菜单 UI 库自带，菜单项为业务实现） | 无长按上下文菜单；操作集中在右上角 `…` 菜单 | 单节点操作路径长 | iOS 用 `CupertinoSwipeBox` 左滑"删除/测试"或长按弹 `CupertinoDropdownMenu`；选择模式下由底部批量栏承担 | P1 |
| 双击进入编辑 | `main.go:1260-1262`、`1275-1277`（双击检测 UI 库自带，打开编辑器业务实现） | `ServerScreen.kt:62` 点击 `link` 直接进编辑页 | 等价（iOS 点击即进入下一层，符合 HIG） | 保持现状，不要改成长按 | 已对齐 |

---

## 二、订阅管理

| 功能项 | 桌面实现位置（来源） | Android 现状 | 差距 | 建议实现方案 | 优先级 |
| --- | --- | --- | --- | --- | --- |
| 订阅表格：名称/地址/节点数/更新时间/失败态 | `main.go:1361-1468`（列 `1392-1397`，单元格 `1417-1440`）；提交 `c271e1c`（业务实现） | `SubscriptionScreen.kt:49-64` 仅名称 + 脱敏地址 | 无节点数、更新时间、更新中、失败态 | `link.caption` 用两行信息：`N 个节点 · 更新于 HH:mm`；失败时显示红色 `lastError` 摘要 | P1 |
| 多选订阅 + 批量删除 | `main.go:1366`、`1551 selectedSubscriptionIDs`、`1585 deleteSelectedSubscriptions`、`1598-1627 deleteSubscriptions`（多选 UI 库自带，批量逻辑业务实现） | `SubscriptionScreen.kt:60` 每条订阅一个"删除"actionRow；`removeSubscription(id)` 单删 | 无批量选择/删除 | 复用第六节选择模式；`removeSubscriptions(ids)` 一次落盘，并删除这些订阅导入的节点、重置受影响的过滤 | P0 |
| 批量复制订阅（"副本"） | `main.go:1563-1583 duplicateSelectedSubscriptions`（业务实现） | 无 | 无法复制订阅配置 | `duplicateSubscriptions(ids)`：新 ID，清空 UpdatedAt/ServerCount/LastError，名称加" 副本" | P1 |
| 批量更新：选中则更新选中，**未选中则更新全部** | `subscription.go:12-57 updateSelectedSubscriptions/updateSubscriptions`；提交 `c271e1c`（业务实现） | `SubscriptionScreen.kt:30` 有"刷新全部"；`MainViewModel.kt:204-206 refreshAllSubscriptions` 并发启动多个协程 | 无"更新所选"，无串行节流，无更新中状态 | 新增 `updateSubscriptions(ids)`；选择模式底部栏出"更新所选"，否则菜单"更新全部"；串行执行并在 VM 维护 `updatingIds: Set<String>` | P0 |
| 更新中状态显示 | `main.go:1426-1435` 单元格显示"更新中…"/节点数/"失败"/"-"；`subscription.go:35-52` 状态维护（业务实现） | 无状态字段；`updateSubscription` 是并发协程，UI 无反馈 | 用户不知道是否在更新 | VM 暴露 `updatingIds` StateFlow；列表 caption 显示"更新中…" | P1 |
| 更新失败错误展示（含脱敏 URL） | `main.go:1431-1433` 列表显示"失败"；`subscription.go:45-46` 写 `LastError`（业务实现） | `SubscriptionConfig.lastError` 字段存在（`Models.kt:88`），`MainViewModel.kt:245-260` 写入，**UI 未展示** | 数据已写入但用户看不到 | `link.caption` 追加 `lastError` 首行；点按可展开详情（细节含脱敏 URL，已由 `sanitizeUrl` 处理） | P0 |
| 订阅编辑/删除 | `main.go:1478-1530 subscriptionEditorView/openSubscriptionEditor`、`1629-1645 updateSubscription`（业务实现） | `EditScreens.kt:71-102` 编辑名称/地址；`SubscriptionScreen.kt:55` 删除；`MainViewModel.kt:218-228` 保存 | 基本对齐 | 删除加 `CupertinoActionSheet` 确认；URL 变更时重置 updatedAt/count/error（对齐 `main.go:1636-1640`） | P1 |
| 订阅排序（名称/地址/节点数/更新时间） | `main.go:1647-1679 applySubscriptionSort`（排序 UI 库自带，业务 `sort.SliceStable`） | 无排序 | 订阅多时难找 | 菜单加排序项或底部栏排序按钮；VM 提供 `sortSubscriptions(key, descending)` | P2 |
| 节点按订阅去重合并 | `subscription_shared.go:33-85 applySubscriptionNodesTo`、`86 nodeKey`（业务实现） | `MainViewModel.kt:264-280` 直接 `kept + incoming`，无去重 | 重复更新可能产生重复节点 | 复用 gobridge 已有 `applySubscriptionNodesTo`（`gobridge/subscription_shared.go` 已复制该逻辑），改为导出供 Kotlin 调用 | P1 |
| 订阅节点分组（服务器页按订阅过滤） | `main.go:1289-1357`（业务实现） | 无 | 见"服务器列表：按订阅分组过滤" | 同一过滤状态由两个 tab 共享 | P0 |

---

## 三、策略 / 路由

| 功能项 | 桌面实现位置（来源） | Android 现状 | 差距 | 建议实现方案 | 优先级 |
| --- | --- | --- | --- | --- | --- |
| 规则列表与顺序语义提示 | `main.go:833-927`（表格 UI 库自带，业务 `policyTab`）；提示"从上到下第一条匹配生效" `874` | `PolicyScreen.kt:33-47` 标题写"规则（按顺序匹配）" | 基本对齐 | 保留标题；空态给出说明文案（对齐 `878-885`） | 已对齐 |
| 规则编辑：类型/值/动作 | `main.go:931-979 policyCell` 行内编辑，类型/动作用 `ui.Select` 下拉（UI 库自带）；`policy.go:31-67` 标签映射（业务实现） | `EditScreens.kt:106-136` 三个**纯文本**字段，用户必须自己输入 `domain`/`full`/`ip`、`direct`/`proxy`/`block` | 易输错、无语义提示 | 编辑页改为 `CupertinoPicker`/`CupertinoSegmentedControl` 选择类型与动作；gobridge `policy.go` 已有 label/value 映射可直接复用 | P1 |
| 规则校验（IP/CIDR/域名格式、重复规则校验、错误就地显示） | `main.go:1035-1051 commitPolicyEdit`、`policy.go:69-140 normalizePolicy`（业务实现） | `EditScreens.kt:112-119` 只校验 value 非空 | 错误规则会进内核配置 | 保存前调用 gobridge `normalizePolicy` 导出函数；重复规则提示；错误就地显示 | P1 |
| 上移 / 下移（顺序敏感的关键操作） | `main.go:854-859` 工具栏按钮、`1087-1096 movePolicy`（业务实现） | 无 | **规则顺序无法调整**，而匹配是"第一条生效"，功能不完整 | 编辑页或列表用 iOS 风格的 `Edit` 模式 + 右侧 drag handle 重排（Compose `ReorderableList`；cupertino 无现成组件，需自行实现）；最简单先提供上移/下移 actionRow | P0 |
| 规则测试窗口（输入域名/IP，返回命中的规则、动作、来源与说明） | `policy_dialog.go:13-79`（业务实现）；匹配逻辑 `policy_shared.go:32-137`；提交 `a9f4dbf` | 无 | 用户无法验证规则是否生效 | gobridge 已有 `policy_shared.go`（`matchPolicyFor` 等）纯逻辑，新增导出 `MatchPolicy(input)`；Android 用 `CupertinoAlertDialog` 或导航页展示结果 | P1 |
| 规则右键菜单（新建/编辑/删除） | `main.go:899-910`（菜单 UI 库自带，业务实现） | 无；每条规则下方一个"删除第 N 条"actionRow | 操作分散 | 长按弹 `CupertinoDropdownMenu`；或选择模式下底部栏统一操作 | P1 |
| Esc 取消行内编辑 | `main.go:915-917`（快捷键 UI 库自带） | 编辑页用"取消"按钮 `EditScreens.kt:127` | 等价（移动平台无 Esc） | 保持现状；支持系统返回键等同取消 | 已对齐 |
| 规则批量操作 / 导入导出 | 桌面**也没有**批量选择、导入导出（策略页工具栏只有新增/编辑/删除/上移/下移/测试） | 同样没有 | 无差距（不需要为对齐桌面而新增） | 不列入本轮范围 | 无 |

---

## 四、日志

| 功能项 | 桌面实现位置（来源） | Android 现状 | 差距 | 建议实现方案 | 优先级 |
| --- | --- | --- | --- | --- | --- |
| 版本信息 | `main.go:2011` 版本行；提交 `500bfc0`、`7535d65`（业务实现） | `LogScreen.kt:40-44` 版本信息区，含应用版本、包名、内核 | 已对齐（Android 更详细） | 保持 | 已对齐 |
| 一键复制全部日志 | `main.go:2012-2014`（业务实现；剪贴板 UI 库自带）；提交 `2e9fecc` | `LogScreen.kt:28-37` 右上角菜单"复制全部日志" | 已对齐 | 保持 | 已对齐 |
| 文本可选中（拖拽/双击/Ctrl+C） | `main.go:2017-2018 .Selectable()`（**UI 库自带**） | `LogScreen.kt:49-51 plainTextRow` 逐行文本，不可选 | 无法复制单条日志 | Compose 用 `SelectionContainer { Text(...) }` 包住日志区；属需自行实现（cupertino 无封装） | P1 |
| 日志区右键菜单（系统编辑项 + 清空日志） | `main.go:2019-2026 m.EditItems()`（菜单 UI 库自带，清空业务实现） | 清空日志在右上角菜单 `LogScreen.kt:34` | 基本对齐（移动端用长按或菜单） | 长按行弹 `CupertinoDropdownMenu`，含"复制此行/全选/清空" | P2 |
| 清空日志 | `main.go:2022-2025`（业务实现） | `MainViewModel.kt:296-298 clearLogs` + 菜单项 | 已对齐 | 清空加 `CupertinoActionSheet` 确认（与 ux-research 指南一致） | P1 |
| 日志级别可调（debug/info/warning/error）并影响 GUI handler | `main.go:735 renderChoice` + `core.go:451-473 severityForLogLevel`；提交 `13c5223`（业务实现） | `GlobalConfig.logLevel` 字段存在（`Models.kt:23`），**UI 未暴露** | 用户无法调日志级别，无法排查问题 | 全局页加 `link` 进入选项页（复用 `GlobalScreen.kt:150-184 ChoicePage` 模式），保存后重启内核时由 gobridge `guiHandlerForConfig`（`gobridge/core.go:472`）应用 | P1 |
| 日志上限（200 行） | `main.go:309-343 appendLogLine`（业务实现） | `MainViewModel.kt:153-157` 超过 200 行删首行 | 已对齐（Android 按行，桌面按字符/行双重，差异可接受） | 保持 | 已对齐 |

---

## 五、其他桌面有而 Android 缺的功能

| 功能项 | 桌面实现位置（来源 / 关键提交） | Android 现状 | 建议实现方案 | 优先级 |
| --- | --- | --- | --- | --- |
| 系统代理模式 关闭/手动/PAC + 清空系统代理 | `main.go:767-794`、`gui_proxy.go:12-148`；`500bfc0`、`1d88d31`（业务实现） | 无（Android 用 VPN 模式，语义不同） | 不照搬；Android 保留 VPN 开关，可标注"VPN 接管全部流量" | 不适用 |
| 监听端口可编辑 | `main.go:719-721`（业务实现） | `GlobalScreen.kt:126` 只读显示 `listenPort` | 端口代理用户需要改端口时只能改配置文件；加可编辑字段 | P2 |
| 启动后自动运行（autoStart） | `main.go:723`；`1d88d31` | 字段存在 `Models.kt:25`，UI 无 | Android 语义不同（自启动需系统权限），暂不实现 | 不适用 |
| 环境变量代理 + 一键复制设置命令 | `main.go:725-730`、`envproxy_unix.go`；`91182e7`、`e8429e7` | 无 | Android 不适用（无 shell 环境）；桌面用户实际可用，仅记录不对齐 | 不适用 |
| 软件渲染开关 | `main.go:731`；`086b34a` | 字段存在 `Models.kt:27`，UI 无 | 桌面为省内存，Android 无意义 | 不适用 |
| TUN 参数（接口名/MTU/网关/权限告警） | `main.go:737-760`；`60b92fa`、`e034150` | 字段存在 `Models.kt:34-37`，UI 无（由 VPN Service 固定处理） | Android 用系统 VpnService，不需暴露 | 不适用 |
| DNS 预设 + 自定义 DNS | `main.go:815-824`；`d440973`（业务实现） | `GlobalScreen.kt:99-111` 有 DNS 预设选项页；`dnsCustom` 字段存在但 UI 无 | 加"自定义"选项与输入框，复用 `ChoicePage` 模式 | P2 |
| 代理模式切换时自动恢复系统代理 | `gui_proxy.go:69-148`；`e122cc1`、`092d0dd` | 不适用（Android 走 VpnService 生命周期） | 保持 Android 现有 VPN 启停链路 | 不适用 |
| 托盘图标/菜单、关机退出、单实例 | `main.go:2147-2224`；`0167f8c`、`1907541` | 无（Android 后台服务 + 通知栏，语义不同） | 不对齐 | 不适用 |
| Touch Bar 实时网速 | `touchbar_darwin.go`；`57ac232`、`5ef5b82` | Android 有"状态栏速度通知" `GlobalScreen.kt:127-143`，语义等价 | 视为已对齐（平台等价实现） | 已对齐 |
| 服务器/订阅/策略编辑器为独立窗口 | `main.go:1510-1530`、`1756-1799`（业务实现） | `MainScreen.kt:153-155` 用 `AnimatedContent` 导航页 | 平台等价实现，符合 iOS push 导航 | 已对齐 |
| 配置加载失败不覆盖原文件 + 保存失败告警 | `dialogs.go:24-70`、`persistence.go`；`981490e` | `ConfigRepository.kt:24-85 persistBlocked` + `GlobalScreen.kt:75-79` 错误区 | 已对齐（且 Android 更安全） | 已对齐 |

---

## 六、多选批量操作如何以 compose-cupertino 的 iOS 风格落地（重点）

### 6.1 桌面交互与 iOS 交互的映射

| 桌面（mygo） | iOS 对应做法 | 库支持情况 |
| --- | --- | --- |
| Cmd/Ctrl 点选、Shift 连选、拖拽框选 | **不存在**触摸手势等价物；改用 NavigationBar 左侧 `Edit` 按钮进入选择模式，点按行切换勾选 | 选择模式状态机需**自行实现**（cupertino 3.3.1 无 `EditButton`） |
| 工具栏常驻"新增/编辑/复制/导入/删除/测试" | 常态：右上角 `…` 菜单承载次要动作；选择模式：底部操作栏承载批量动作 | `CupertinoDropdownMenu`/`MenuAction`、`CupertinoBottomAppBar`、`CupertinoButton` 均为库自带 |
| 右键菜单作用于"行或整个选择集" | 选择模式下点行 = 切换勾选；长按 = `CupertinoDropdownMenu`（复制 URL/测试） | `CupertinoSwipeBox` 可承担单行左滑删除/测试 |
| 表头点击排序 + 下拉筛选 | 顶栏菜单"排序/筛选"，或搜索框 + 分段控件 | `CupertinoSearchTextField`、`CupertinoSegmentedControl` 库自带 |

**核心原则**：不要让用户在移动端复刻 Shift/Ctrl 语义；"Edit → 勾选 → 底部栏操作 → Done"才是 iOS 用户心智（参考 iOS 邮件/提醒事项）。

### 6.2 状态设计（ViewModel）

```kotlin
data class ListSelectionState(
    val editMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
) {
    val count: Int get() = selectedIds.size
    val allSelected: Boolean get() = selectedIds.isNotEmpty() && selectedIds.size == visibleIds.size
}
```

- `MainViewModel` 为服务器页、订阅页各持一个 `MutableStateFlow<ListSelectionState>`（策略页暂不需要多选，顺序操作用 drag handle）。
- `enterEditMode()` / `exitEditMode()`（退出时清空 `selectedIds`）、`toggleSelected(id)`、`selectAllVisible()`。
- **过滤联动**：`selectAll` 与批量测速/删除都只作用于**当前过滤后的可见集合**，对应桌面 `testTargets()` 的语义（`gui_speedtest.go:31-48`）。过滤条件变化时必须清理已不可见的选择项。
- 批量操作完成后退出选择模式（对齐桌面 `deleteServers` 中 `chosen.Clear()`）。

### 6.3 UI 结构与组件映射

```
CupertinoScaffold(
  topBar = {
    CupertinoTopAppBar(
      navigationIcon = { if (editMode) "取消" else 返回按钮 },
      title = { if (editMode) "选择 N 项" else 页面标题 },
      actions = {
        if (!editMode) {
          CupertinoIconButton(…Ellipsis…) { CupertinoDropdownMenu { …新增/导入/排序/筛选… } }
        } else {
          "全选"按钮  // 次要动作，文案按钮
        }
      }
    )
  },
  bottomBar = {
    if (editMode) {
      CupertinoBottomAppBar {   // 库自带
        Row {
          CupertinoButton("测试") { vm.testServers(selectedIds) }      // 服务器页
          CupertinoButton("复制链接") { vm.shareServers(selectedIds) }
          CupertinoButton("删除", contentColor = systemRed) { showDeleteSheet = true }
        }
      }
    } else {
      CupertinoNavigationBar(...)  // 现有五个 tab
    }
  }
) { padding ->
  LazyColumn {
    section {
      servers.forEach { server ->
        if (editMode) {
          CupertinoSwipeBox(...) { link(   // link 去 chevron：trailingIcon = {}
            onClick = { vm.toggleSelected(server.id) },
            title = ..., trailingIcon = { if (selected) Checkmark }
          )}
        } else { 现有 link(...) }
      }
    }
  }
}
if (showDeleteSheet) CupertinoActionSheet(
  title = "删除 N 个节点？",
  destructive = { "删除" to { vm.removeServers(selectedIds); vm.exitEditMode() } },
  cancel = {},
)
```

- `CupertinoBottomAppBar`、`CupertinoButton`、`CupertinoIconButton`、`CupertinoDropdownMenu`、`CupertinoActionSheet`、`CupertinoSwipeBox`、`CupertinoSearchTextField`、`MenuPickerAction` 均为 compose-cupertino 3.3.1 **库自带**；`editMode`/`selectedIds`/全选/批量分发为**需自行实现**。
- `MenuPickerAction(isSelected, onClick, ...)` 自带勾选标记，适合"设为当前节点"这类单选动作（见第一节），不要自绘 ✓。
- 选择模式的 `link` 必须去掉 chevron（`trailingIcon = {}`），用勾选标记表示选择态；这与 ux-research 的"导航型 link 与选项型勾选不可混用"一致。
- 触控目标 ≥44pt；删除用 `CupertinoColors.systemRed` 并二次确认。
- 与现有右上角菜单的关系：选择模式激活时隐藏 `…` 菜单和 tab bar，避免两套操作语义并存；退出后恢复。**必须用一个 `selectionMode` state 统一驱动顶栏、底栏与列表行的分支**，不要在各处分别记 `menuExpanded` 等局部状态，否则 `Box` 锚点随菜单一起移除后可能残留状态。
- 页面转场与半透明栏沿用 `docs/001-UX_GUIDELINES.md` 的 P0/P1 结论，不重复造轮子。

### 6.4 批量操作的目标选择语义（必须对齐桌面）

桌面把"右键所在行是否在选中集内"作为是否批量处理的判据（`main.go:1882-1889 deleteTargets`、`gui_speedtest.go:53-58 testTargetsFor`）。iOS 选择模式下没有'右键所在行'概念，直接约定：

1. 选择模式下所有批量动作作用于 `selectedIds ∩ visibleIds`；
2. 非选择模式下的单行动作（长按菜单/左滑）只作用于该单行；
3. "测速"在未选中任何行时作用于整个**过滤后列表**（对齐 `testTargets()` 的 fallback 行为）。

---

## 七、优先级汇总

**P0（功能性缺失，建议立即补）**
1. 服务器"设为当前"未接到 UI（`MainViewModel.kt:149` 已有方法）——用户无法切换节点。
2. 服务器多选 + 批量删除/复制/测速/复制链接；过滤与选择集联动。
3. 订阅多选 + 批量删除/复制/更新；`lastError` 在列表可见。
4. 策略上移/下移（顺序决定匹配结果）。
5. 真实测速（延迟 + 下载速度）与结果持久化，接通已有 `AppConfig.results`。

**P1（体验与可维护性）**
6. 服务器/订阅排序；搜索与按订阅分组过滤。
7. 策略编辑用类型/动作选择器 + 格式与重复校验 + 规则测试窗口（gobridge 已有 `policy_shared.go`）。
8. 日志文本可选中、日志级别可达、清空二次确认。
9. 订阅更新中状态、节点去重合并（复用 gobridge）。
10. 破坏性操作统一 `CupertinoActionSheet` 确认。

**P2（补齐长尾）**
11. 自定义 DNS、监听端口编辑、订阅排序、日志右键菜单。

**明确不对齐**（平台语义不同，无需实现）：系统代理模式/PAC、TUN 参数、环境变量代理命令、软件渲染、autoStart、托盘菜单、Touch Bar（Android 以状态栏速度通知等价替代）。

---

## 附：提交历史中刻意实现的功能点（供追溯）

| 提交 | 引入/修复的能力 | 主要来源 |
| --- | --- | --- |
| `35de632` | 多服务器列表 + 独立编辑器 | 业务实现 |
| `9dcb316` / `1dc4984` | 延迟与下载测速 / 结果持久化 | 业务实现 |
| `6f82af5` / `1857057` | 日志与服务器列表右键菜单 / 单元格任意位置可唤起 | UI 库菜单 + 业务项 |
| `2e9fecc` | 日志文本可选中 + 复制全部 | UI 库 `Selectable()` + 业务按钮 |
| `0276fbf` | 服务器过滤 + 列表动作修复 | 业务实现 + `ui.Select` |
| `c271e1c` / `5558753` | 订阅列表管理 / 从订阅导入节点 | 业务实现 |
| `30578b1` | 测速作用于"过滤列表内整个选择集" | 业务实现（多选来自 UI 库） |
| `7535d65` | 按延迟/速度排序 + 日志页版本 | 排序 UI 库自带 + 业务排序逻辑 |
| `05b481d` | 复制节点为分享 URL + 剪贴板导入 | 业务实现 + `mygo.Clipboard` |
| `a9f4dbf` | 用户路由策略 + 规则测试窗口 | 业务实现 |
| `13c5223` | 日志级别应用到 GUI handler + 200 行上限 | 业务实现 |
| `500bfc0` / `1d88d31` / `d440973` | 版本行与代理模式 / PAC 与自启动 / DNS 预设 | 业务实现 |
| `e8429e7` / `91182e7` / `086b34a` | 复制环境变量命令 / 环境代理 / 软件渲染 | 业务实现 |
| `60b92fa` / `e034150` | TUN 模式与提权辅助进程 | 业务实现 |
| `0167f8c` / `1907541` | 单实例 / 系统退出时驻留状态栏 | 业务实现 |
| `57ac232` / `5ef5b82` | Touch Bar 实时网速 / 3 秒平滑 | 业务实现 |

> 结论：桌面"看起来很完整"的列表能力中，**多选、排序交互、右键菜单、文本选择是 mygo UI 库给的**；sun-ray 的业务代码负责把它们与删除/复制/测速/更新/过滤连接起来。Android 侧既要补业务逻辑，也要用 compose-cupertino 组件自行搭出 iOS 风格的选择模式外壳。
