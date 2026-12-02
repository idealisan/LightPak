# LightPeak 空实现 / 假实现只读审计

- 审查日期：2026-12-01 23:48（PST）
- 审查范围：仅 `/Users/songcheng/Developer/LightPak` 项目内文件；未访问用户主目录、未 scanning `~/.gradle`/`~/.android`/`~/Library`。
- 审查方式：逐文件只读代码审查 + 交叉引用 UI → ViewModel → Service → Go bridge 的完整调用链；对照 `docs/002-FEATURE_PARITY.md`，但该文档部分结论已过时，**本报告以当前工作区代码为准**。
- 唯一写入文件：本文档。未修改任何代码。

## 0. 结论摘要

用户报告的「状态栏速度通知只有开关、开启后无权限申请、无常驻网速通知」——**权限申请链路当前代码是存在的**（`GlobalScreen.kt:52-60`、`:81-93`），但**开关曾只写配置、不重启服务**，这是真实的假实现；该问题已在当前工作区被修复（`setSpeedNotification` + `applyServiceFlags`），**但尚未提交**。

全站审计发现的核心模式：**配置写入链路完整，但「写配置 → 让运行中的内核生效」这条链只接了 5 个开关**。其余路由、DNS、策略、当前节点等变更均只落盘不重启，用户看到设置已改但流量行为不变。此外存在 1 处会崩溃的分享链接调用、2 组「模型/逻辑存在但零消费」的死代码。

---

## 1. 重点项逐项结论

| 重点项 | 当前状态 | 结论 |
| --- | --- | --- |
| speedNotification（速度通知） | 权限申请 ✅；`setSpeedNotification` 重启服务 ✅（工作区未提交） | 原假实现已修复；仍有 2 个边界问题（#1、#2）|
| allowLAN / proxyEnabled | UI → `setAllowLan`/`setProxyEnabled` → `applyServiceFlags` → `reconcile` → Go `core.go:281/376` 全链路接通 | 已对齐，无空实现 |
| setListenPort | 已可编辑且接通重启，但绑定在 `CupertinoTextField` 的每次击键上 | 功能存在但实现方式错误（#3，P1）|
| testLatency | Go `latency_bridge.go:13-27` 是真实 TCP 拨号，不是假实现 | 测试结果只写日志，`AppConfig.results` 零读写（#4，P1）|
| 分享 / 复制 | `Gobridge.shareLink` 真实实现，但 Go error 会在 Kotlin 抛异常且调用处无捕获 | 可导致崩溃（#5，P1）；无批量复制（#13，P2）|
| DNS 预设 | 只暴露 3/6 种；Go 已实现 DoH/自定义但 UI 不可达；改预设不重启服务 | #6（P1）、#7（P2）|
| 域名策略 | 选项页与 caption 正确，但改策略不重启服务 | #6（P1）|
| 批量 / 删除 | 无多选批量；`setActive` 已接线但不重启服务；删除当前节点后 `activeId=""` | #8（P0）、#9（P2）|
| 编辑保存 | 顶栏「保存」回调已通过 `onRegisterSave` 接线，三个编辑页均可用 | 保存链路无空实现；协议专用字段无 UI（#14，P2）|
| 强制重启服务 | `ACTION_RESTART` 链路完整，但仅 5 个 setter 调用 `applyServiceFlags` | 其余配置变更不触发（#6，P1）|
| 速度通知运行时权限 | `POST_NOTIFICATIONS` 已在 Manifest 声明、UI 已申请、拒绝有日志 | 已对齐；启动时不复核授权状态（#2，P2）|

---

## 2. 问题清单

### #1 `applyServiceFlags` 的状态判断与开关可用状态不一致 —— P2
- **位置**：`app/src/main/java/com/lightpeak/app/vm/MainViewModel.kt:87-107`；`ui/GlobalScreen.kt:94`
- **用户可见现象**：导入配置若带 `speedNotification=true` 但 VPN/端口代理都关闭，开关显示为「开」且 permanently 灰掉不可关闭；此时 `applyServiceFlags` 在 `MainViewModel.kt:94-98` 直接 `return`，服务不启动，通知也不出现。用户无法从 UI 纠正该状态。
- **根因**：UI 的 `enabled = vpnConnected || proxyConnected || global.proxyEnabled` 与服务侧「speed-only 模式」（`LightPeakVpnService.kt:131` `useTrafficStats = !wantVpn && !wantProxy`）语义冲突：服务支持纯速度通知，UI 却禁止进入该模式；同时开关被禁用后没有关闭入口。
- **修复建议**：要么移除 `enabled` 限制并允许纯速度通知（服务已支持），要么在 `GlobalScreen` 检测到 `speedNotification && !anyConnection` 时主动 `setSpeedNotification(false)`；不要用 `VpnState.connected.value` 这种可能过期的进程内状态决定「是否启动服务」，改为比较配置值。

### #2 通知权限在运行期被撤销后不会重新校验 —— P2
- **位置**：`ui/GlobalScreen.kt:52-60`、`:81-93`；`LightPeakVpnService.kt:59-60`
- **用户可见现象**：用户在系统设置里关掉通知权限后，开关仍显示「开」，服务仍每秒 `notify()`，但通知栏无任何提示，且不会再次弹授权框。
- **根因**：权限只在开关 `onCheckedChange` 里检查一次；`reconcile()` 不检查 `POST_NOTIFICATIONS`，`speedNotification` 为真就无条件 `post(speedRunnable)`。
- **修复建议**：`reconcile()` 启动速度通知前用 `ContextCompat.checkSelfPermission` 复核；未授权时清除 `speedNotification` 配置或写日志提示用户去系统设置。

### #3 代理端口字段逐字符触发服务重启 —— P1
- **位置**：`ui/GlobalScreen.kt:150`；`ui/SectionRows.kt:50-78`（`onValueChange = onChange`，:68）；`vm/MainViewModel.kt:124-132`
- **用户可见现象**：把端口从 `10808` 改成 `10809`，输入过程中会依次把 `1`、`10`、`108`、`1080`、`10809` 当作合法端口落盘并各自触发一次 `ACTION_RESTART`；VPN 连接中会出现多次瞬断。想清空输入框重打时，第一个非法字符会被拒绝，文本立刻弹回旧值，无法编辑。
- **根因**：`labeledField` 的 `onChange` 绑在每次击键上，而 `setListenPort` 每次都验证 + 保存 + `applyServiceFlags()`；字段是受控组件，非法输入不更新 config 就会回弹。
- **修复建议**：编辑页/对话框使用本地 draft 状态，只在「保存/完成」时调用一次 `setListenPort`；或给字段加 `onDone` 提交，逐字符只更新 draft。

### #4 测速结果模型存在但零读写（结果只进日志）—— P1
- **位置**：`data/Models.kt:16`（`AppConfig.results`）、`:99-103`（`ServerResult`）；`vm/MainViewModel.kt:211-223`（`testLatency` 仅 `appendLog`）；`ui/ServerScreen.kt:54`（唯一入口）
- **用户可见现象**：点「测试当前节点延迟」只在日志页滚出一行文本；服务器列表不显示延迟/速度，重启后结果全丢；`results` 字段虽被序列化进配置文件但永远是空 map。
- **根因**：`testLatency` 未把 `result` 写回 `_config.value.results`；UI 无任何读取 `results` 的代码（全项目 grep 仅 `Models.kt` 定义处命中）。
- **修复建议**：测速成功后 `saveConfig(_config.value.copy(results = ... + (server.id to ServerResult(it, 0.0, now))))`；`ServerScreen` 的 caption 展示延迟；地址/端口变更时清除旧结果。

### #5 复制分享链接在无凭据节点上抛异常导致崩溃 —— P1
- **位置**：`vm/MainViewModel.kt:225-227`；`gobridge/subscription_bridge.go:52-58`；`gobridge/sharelink.go:96-100`（VLESS 缺 UUID 返回 error）；调用点 `ui/ServerScreen.kt:56`、`ui/EditScreens.kt:117`
- **用户可见现象**：新建一个 VLESS 节点，只填地址和端口、UUID 留空也能保存（保存校验只查地址+端口，`EditScreens.kt:63-67`）。随后点「复制分享链接」／「复制当前节点分享链接」，App 直接闪退。
- **根因**：Go `ShareLink` 返回 `(string, error)`，gomobile 会把非 nil error 转成 Kotlin 异常；Kotlin 侧 `shareServer` 和两处调用点都没有 `runCatching`/`try-catch`。
- **修复建议**：`shareServer` 内部 `runCatching` 转成可空返回或 `Result`，调用点按失败追加日志「该协议缺少必要字段，无法生成链接」；保存表单时也校验必填凭据。

### #6 路由/DNS/策略/当前节点等配置写入后不重启内核（系统性问题）—— P1（`setActive` 单列 P0，见 #8）
- **位置**：`ui/GlobalScreen.kt:108`、`:113`、`:173`、`:175`；`vm/MainViewModel.kt:139-151`（policies 增删改）、`:166-172`（updateServer）、`:185-203`（importText）；`ui/ServerScreen.kt:65-66`（订阅刷新/删除）
- **用户可见现象**：VPN 已连接时切换「绕过大陆」「屏蔽广告」「域名策略」「DNS 预设」、增删策略、编辑节点、设为当前节点——UI 立刻更新、开关/勾选状态正确，但流量走向完全不变；只有再切一次 VPN 或端口代理才生效。用户会误以为设置无效。
- **根因**：`updateGlobal`/`saveConfig` 只更新 `MutableStateFlow` 并落盘；`LightPeakVpnService.reconcile()` 只在 `onStartCommand(ACTION_START/RESTART)` 时读取配置（`LightPeakVpnService.kt:67-84`）。当前仅 `setVpnEnabled`/`setProxyEnabled`/`setSpeedNotification`/`setListenPort`/`setAllowLan` 五个 setter 调用了 `applyServiceFlags()`（`MainViewModel.kt:111/116/121/131/136`）。
- **修复建议**：把「需要重建内核的配置变更」统一收口：在 `MainViewModel` 增加 `updateEffectiveGlobal { ... }`（`updateGlobal` + `applyServiceFlags`），路由/DNS/策略/DomainStrategy 全部改用它；或让服务观察配置文件变化后自动 reconcile。注意 `setListenPort` 场景需防抖（见 #3）。

### #7 DNS 预设只暴露 3/6 种，DoH 与自定义 DNS 不可达 —— P2
- **位置**：`ui/GlobalScreen.kt:161`（选项仅 system/ali/cf）、`:126-132`（caption 把 `ali-doh`/`cf-doh` 也显示成「阿里」/「Cloudflare」）；`gobridge/dns.go:8-20`（已实现 system/ali/ali-doh/cf/cf-doh/custom）；`data/Models.kt:33`（`dnsCustom` 字段无 UI）
- **用户可见现象**：用户在选项页找不到「阿里加密 DNS」「Cloudflare 加密 DNS」「自定义」；导入含 `ali-doh` 的配置时 caption 显示「阿里」，点进去选「阿里」反而会把它降级成明文 DNS。
- **根因**：Go 侧 `dnsServersFor` 完整实现，`ChoicePage` 未同步选项；`dnsCustom` 无输入入口；caption 的 when 把 DoH 和明文折叠成同一标签。
- **修复建议**：选项页补齐 6 种；为 custom 增加 `dnsCustom` 输入；caption 区分 DoH（如「阿里 DoH」）。

### #8 「设为当前节点」已接线但切换不生效 —— P0
- **位置**：`ui/ServerScreen.kt:44-51`（`MenuPickerAction` → `vm.setActive(server.id)`）；`vm/MainViewModel.kt:174-176`（仅 `saveConfig`）；Go `core.go:193-201`（`activeServerOf` 只在 `BuildConfig` 时读取一次）
- **用户可见现象**：连接中在「设为当前节点」里勾选另一个节点，勾选标记立刻移动，但流量仍走旧节点；用户以为已切换，隐私/路由预期落空。重启 App 或切换 VPN 后才会真正切换。
- **根因**：与 #6 同源，但后果更严重——这是核心功能而非体验设置；`setActive` 是唯一一个「勾选态明确承诺已生效」却完全不通知内核的操作。
- **修复建议**：`setActive` 写入后调用 `applyServiceFlags()`（连接中重建内核切换出站，未连接则仅落盘）；或在 UI 上明确提示「下次连接生效」并禁止连接中切换。

### #9 删除节点/订阅后 activeId 悬空，当前节点操作菜单消失 —— P2
- **位置**：`vm/MainViewModel.kt:157-164`（`removeServer` 把 `activeId` 置 `""`）、`:233-241`（`removeSubscription` 删除节点但不处理 `activeId`）；`ui/ServerScreen.kt:52-59`（当前节点操作只在 `firstOrNull { it.id == activeId }` 命中时注册）；`data/ConfigRepository.kt:58-62`（`normalize` 只在 `load()` 时兜底）
- **用户可见现象**：删除正在使用的节点（或删除包含当前节点的订阅）后，列表里没有任何节点带勾选标记，「编辑当前节点 / 测试当前节点 / 复制分享链接 / 删除当前节点」四个菜单项整体消失；直到重启 App 才自动选中第一个节点。
- **根因**：`activeId=""` 或指向已删除 ID 的状态只会在下次 `ConfigRepository.load()` 被 `normalize` 修正，运行中的 `_config` 不修正。
- **根因补充**：Go 侧 `activeServerOf` 会 fallback 到第一个节点，所以内核实际仍能工作，只是 UI 与状态不一致。
- **修复建议**：`removeServer`/`removeSubscription` 删除后立刻在内存状态里把 `activeId` 指向剩余节点第一个（或空列表时 `""`），不要依赖 `load()` 时归一化。

### #10 `lastError` / `updatedAt` / `serverCount` 写入但 UI 不消费 —— P1
- **位置**：`vm/MainViewModel.kt:270-286`（失败写 `lastError`）、`:295-303`（成功写 `updatedAt`/`serverCount`）；`data/Models.kt:86-88`；`ui/SubscriptionScreen.kt:60-66`（caption 只有 `redactSubscriptionUrl(sub.url)`）
- **用户可见现象**：订阅更新失败时日志里有一行错误，但订阅列表仍显示正常；用户看不到「失败」、节点数、更新时间，也不知道要重试。
- **根因**：三个字段完整落盘，但 `SubscriptionScreen` 完全没读取它们。属于典型的「状态写入但无读取/消费」。
- **修复建议**：caption 展示 `lastError` 首行（红色）或「N 个节点 · 更新于 HH:mm」；失败态提供重试入口。

### #11 规则测试逻辑完整存在但无导出、无 UI 入口 —— P1
- **位置**：`gobridge/policy_shared.go:21-47`（`policyMatch`）、`:32`（`matchPolicyFor`）、`:73-136`（域名/IP 匹配全流程）；全项目 grep 仅 `policy_shared.go` 内部定义处命中，无导出包装、无 Kotlin 调用、无 UI
- **用户可见现象**：策略页可以增删规则，但用户无法验证「某域名会命中哪条规则、走直连还是代理」；规则顺序敏感（第一条生效），配错只能靠猜。桌面端有对应测试窗口。
- **根因**：纯逻辑从 sun-ray 复制过来但未绑到 gomobile、也未接 UI；`matchPolicyFor` 是未导出函数，AAR 里不可见。
- **修复建议**：在 `subscription_bridge.go` 同 style 新增 `MatchPolicy(input string) (string, error)` 导出 JSON；策略页加「测试规则」入口展示 Source/Action/Note。

### #12 分享链接批量能力缺失 —— P2
- **位置**：`ui/ServerScreen.kt:55-57`（只复制当前节点）；`vm/MainViewModel.kt:225-227`（`shareServer` 单节点）；Go `sharelink.go:221-232`（`shareLinksForServers` 已实现批量，无 Kotlin 绑定）
- **用户可见现象**：无法一次导出多个节点；桌面端支持批量复制。
- **根因**：Go 侧批量函数存在但未导出为 JNI 可调用 API；Kotlin 侧无对应方法。
- **修复建议**：导出 `ShareLinks(serversJSON)`，VM 提供 `shareServers(ids)` 并返回失败列表以便提示。

### #13 订阅新增/改址不会拉取节点 —— P2
- **位置**：`ui/SubscriptionScreen.kt:39-43`（「粘贴订阅地址」→ `addSubscription`）；`ui/EditScreens.kt:148-156`（保存订阅）；`vm/MainViewModel.kt:205-208`、`:244-253`
- **用户可见现象**：粘贴订阅地址后只多出一行「新订阅」，节点列表依旧为空，必须再手动点一次「刷新」；编辑订阅地址保存后，节点仍来自旧地址，元数据（`updatedAt`/`serverCount`）也不重置。
- **根因**：`addSubscription`/`updateSubscriptionInfo` 只做持久化，未调用 `updateSubscription(id)`。
- **修复建议**：新增成功后触发一次刷新；改址时清空 `updatedAt`/`serverCount`/`lastError` 并触发刷新。

### #14 协议专用字段无 UI，只能靠导入链接带入 —— P2
- **位置**：`data/Models.kt:52-78`（`method`/`user`/`pass`/`peerKey`/`flow`/`vlessEncrypt`/`vmessSecurity`/`vmessAlterId`/`freedomDomainStrategy`/`inboundTag`/wg* 字段）；`ui/EditScreens.kt:84-113`（编辑页只暴露名称/协议/地址/端口/secret/传输/WS/grpc/安全/指纹/allowInsecure）；`gobridge/protocols.go` 中 `fieldSpec`/`textField`/`selectField` 定义了这些字段的 UI 元信息但 gobridge 构建路径不消费
- **用户可见现象**：导入的 VMess 节点无法改 alterId/加密方式，VLESS 无法改 flow/encryption，WireGuard/MASQUE 的密钥类参数完全无处编辑；用户只能删掉重新导入。
- **根因**：sun-ray 桌面端用 `protocolRegistry[].fields` 动态渲染编辑器；Android 编辑页是手写的固定字段集，没有复用这份元数据，也没有 JNI 导出。
- **修复建议**：导出协议字段元数据（label/placeholder/当前值）并按协议动态生成 `labeledField`/`labeledPicker`；或至少补齐高频字段（VLESS flow、VMess security/alterId）。

### #15 纯速度通知首秒显示虚假巨量网速 —— P2
- **位置**：`vpn/LightPeakVpnService.kt:35-36`（`lastUp/lastDown=0`）、`:45-49`（`TrafficStats` 开机累计值）、`:143-144`（每次 reconcile 重置为 0）
- **用户可见现象**：在只有速度通知、没有 VPN/代理时开启通知，第一秒显示「↑ 5.0 GB/s ↓ …」之类的荒谬值，随后恢复正常。
- **根因**：`TrafficStats.getTotalTxBytes()` 返回自开机累计字节数，而基线 `lastUp` 被初始化为 0，首个差值就是整段累计量。
- **修复建议**：首次 tick 只记录基线、不计算差值；或 `useTrafficStats` 时用 `lastUp = TrafficStats.getTotalTxBytes()` 初始化。

### #16 VPN 开关显示态与动作判定依据不一致 —— P2
- **位置**：`ui/GlobalScreen.kt:75-77`（`checked = vm.vpnConnected.value`）；`ui/MainActivity.kt:44-57`（`toggleVpn` 依据 `vm.config.value.global.tunEnabled` 决定连接/断开）
- **用户可见现象**：VPN 权限被拒或 TUN 建立失败时，`VpnState.connected=false`（开关显示关闭），但配置里 `tunEnabled` 已是 true；此时点开关执行的是「关闭」而非重试，用户必须点两次才能重连。
- **根因**：显示态取自运行时状态，动作态取自持久化配置，二者在失败路径会分叉。
- **修复建议**：统一用配置态决定动作，或用运行时态决定动作并在失败时回滚 `tunEnabled`。

### #17 Go 侧存在未被 Android 使用的死代码 —— P2
- **位置**：`gobridge/core.go:483-602`（`xrayCore` 类型及 `Running`/`Start`/`Stop`/`Traffic`）、`:472-480`（`guiHandlerForConfig`）；`gobridge/dns.go:17-29`（`dnsPresetValues`/`dnsPresetLabels`）；`gobridge/subscription_shared.go:32`（`applySubscriptionNodesTo`）；`gobridge/protocols.go` 的 `fields` 元数据（见 #14）
- **用户可见现象**：不直接可见，但造成两个实际差距：① 订阅刷新在 Kotlin 侧用 `kept + incoming` 直接拼接（`MainViewModel.kt:291-295`），没有复用 Go 已有的去重合并（`applySubscriptionNodesTo`），重复更新会产生重复节点；② `xrayCore` 与 `guiHandlerForConfig` 是 sun-ray 桌面路径的遗留，Android 实际走 `bridge.go:Engine`，日志级别过滤逻辑虽在 `core.go:457-470` 定义但 Android 用的是 `logHandler`（`bridge.go:34-42`），不过 `logLevel` 仍通过 xray JSON 生效。
- **根因**：复制 sun-ray 纯逻辑时保留了桌面专用实现，未做 Android 侧接线。
- **修复建议**：导出 `ApplySubscriptionNodesTo` 给 Kotlin 用于去重；清理/标注确实不用的 `xrayCore`、`dnsPresetLabels` 以免误维护。

---

## 3. 明确不是空实现的项（澄清误报）

| 项 | 证据 |
| --- | --- |
| 通知权限申请 | `GlobalScreen.kt:52-60` 用 `rememberLauncherForActivityResult(RequestPermission)`，`:82-92` 在 Android 13+ 且未授权时 launch；Manifest `AndroidManifest.xml:8` 已声明 |
| `setListenPort` / `setAllowLan` / `setProxyEnabled` | 均调用 `applyServiceFlags()`（`MainViewModel.kt:131/136/116`），服务 `reconcile()` 与 Go `core.go:276-282/376-382` 真实消费 |
| `testLatency` | `gobridge/latency_bridge.go:13-27` 是真实 `net.DialTimeout` TCP 握手计时，非 mock |
| `shareServer` | `gobridge/sharelink.go` 完整实现标准协议与 sunray:// 格式；问题在错误路径未捕获（#5），不是空实现 |
| DNS 预设（ali/cf） | `gobridge/dns.go:33-48` + `LightPeakVpnService.kt:116-125` 真实写入上游 DNS |
| 域名策略 | `GlobalScreen.kt:159-176` 选项与 Go `core.go:392` / `xrayDomainStrategy` 对齐；问题只在未重启（#6） |
| 编辑保存 | `MainScreen.kt:161-167` 顶栏保存按钮 + 三个编辑页 `LaunchedEffect { onRegisterSave { save() } }`（`EditScreens.kt:74/158/211`）链路完整 |
| 强制重启服务 | `MainViewModel.kt:87-107` → `LightPeakVpnService.kt:67-84` → `reconcile()` 完整；问题只在调用点覆盖不全（#6/#8）|
| 速度通知运行时 | `LightPeakVpnService.kt:40-62` 每秒 `notify()` 更新同一个 ongoing 前台通知 ID；`reconcile():142-145` 按配置启停 |

---

## 4. 与现有 `docs/002-FEATURE_PARITY.md` 的差异（供 team-lead 核对）

该文档写于 earlier snapshot，以下结论**已过时**，请勿据此重复派单：

- 文档第 32 行称「`setActive()` 存在但 UI 从未调用」——当前 `ServerScreen.kt:44-51` 已通过 `MenuPickerAction` 接入；剩余问题是**切换不生效**（本报告 #8）。
- 文档第 91 行称「监听端口只读显示」——当前 `GlobalScreen.kt:150` 已改为可编辑 `labeledField`；剩余问题是**逐字符重启**（本报告 #3）。
- 文档第 99 行称速度通知「已对齐」——当时只看了开关存在；实际当时 `vm.updateGlobal` 不重启服务，属假实现，已在当前工作区修复但未提交。

## 5. 修复优先级建议

1. **P0**：#8 当前节点切换不生效（静默走错节点）。
2. **P1**：#5 分享链接崩溃；#6 配置变更不生效（含路由/DNS/策略）；#3 端口逐字符重启；#4 测速结果零消费；#10 订阅失败态不可见；#11 规则测试逻辑未接线。
3. **P2**：#1/#2 速度通知边界、#7 DoH 选项、#9 activeId 悬空、#12/#13/#14 批量与字段覆盖、#15 首秒假网速、#16 开关态分叉、#17 死代码与去重。

> 注：#1 中修复后的 `setSpeedNotification` 与 `applyServiceFlags` 为**未提交的工作区改动**。若需让修复进入正式构建，请先确认这些改动并再跑一次构建验证。
