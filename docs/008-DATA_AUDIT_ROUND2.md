# 数据层 / 桌面功能对齐第二轮审查

审查方式：只读。审查快照 2026-12-01 23:53（审查期间仓库有多个文件被并行修改，行号以该时刻读取内容为准）。
参照：sun-ray v0.20.22（`/Users/songcheng/Developer/sun-ray`）与 gobridge 纯逻辑。

## 一、审查期间已确认修复的项（不再列为问题）

- 配置变更重启传播：`MainViewModel.updateGlobal()` 现在统一调用 `applyServiceFlags()`，`setActive()` 也会重启内核（`MainViewModel.kt:84-87,171-174`），已对齐桌面 `watchConfig`（sun-ray `main.go:247-264`）。
- 代理端口改为草稿 + “应用端口”按钮，不再逐字符重启（`GlobalScreen.kt:54,154-155`）。
- DNS 预设补齐 `ali-doh`/`cf-doh`（`GlobalScreen.kt:164-173`），与 `gobridge/dns.go:8-29` 部分对齐。
- `AppConfig.results` 已写入（`MainViewModel.kt:213-219`），`SubscriptionConfig.lastError`/`serverCount` 已在订阅行显示（`SubscriptionScreen.kt:63-68`），节点延迟已在列表显示（`ServerScreen.kt:86-90`）。
- 日志页有版本 caption 与“复制全部日志”（`LogScreen.kt:30-47`）。
- 枚举字段均使用 Cupertino picker/dropdown（`EditScreens.kt:86,92,103,104,222,224`；`SectionRows.kt:108-152`），符合要求。
- 端口代理 / LAN 共享：`proxyEnabled` 控制 mixed inbound、`allowLan` 控制监听地址（`gobridge/core.go:280-283,376-382`），UI 联动禁用（`GlobalScreen.kt:148-153`），已接通。

## 二、剩余问题

### 高

**H1 订阅 `updatedAt` 时间单位与桌面/Golang 不一致**
- 位置：`MainViewModel.kt:304` 使用 `System.currentTimeMillis()`（毫秒）。
- 对照：桌面写入 `time.Now().Unix()`（sun-ray `subscription_shared.go:82`、`core.go:110-113`），显示按 `time.Unix(ts,0)`（sun-ray `main.go:1470-1475`）。
- 影响：Android 写出的 `sunray.json` 被桌面读取时更新时间显示/排序完全错乱（约公元 5 万年）；反之桌面配置在 Android 侧也无法正确显示。违反“配置 JSON 与 sunray.json 兼容”的项目约定。
- 建议：改为 `System.currentTimeMillis() / 1000`，或统一使用 `Instant.now().epochSecond`。

**H2 订阅刷新丢失节点稳定 ID，且不修复 `activeId`**
- 位置：`MainViewModel.kt:270-277,295-311`；`gobridge/subscription_bridge.go:24-35,60-72`。
- 对照：桌面 `applySubscriptionNodesTo()` 用 `nodeKey` 保留已有节点 ID、清理失效 results、修复失效 `activeId`（sun-ray `subscription_shared.go:32-79`）。Android 的 `FetchSubscription` 每次给节点分配全新随机 ID，Kotlin 侧直接 `kept + incoming` 全量替换。
- 影响：刷新订阅后，若当前节点来自订阅，`activeId` 变成悬空 ID，内核静默回退到第一个节点（`gobridge/core.go:193-201`）；节点测速结果、用户选择全部失效；同一订阅在双端刷新后 ID 无法对应。
- 建议：把 `nodeKey` 合并逻辑暴露到 gobridge 供 Kotlin 调用，或在 Kotlin 侧按同一字段组合保留旧 ID，并在替换后校验/修复 `activeId` 与清理 `results`。

### 中

**M1 编辑订阅修改地址后未重置缓存字段**
- 位置：`MainViewModel.kt:251-261`（`updateSubscriptionInfo` 仅覆盖 `name`/`url`）。
- 对照：桌面 URL 变化时清零 `UpdatedAt`/`ServerCount`/`LastError`（sun-ray `main.go:1629-1645`）。
- 影响：改了订阅地址后界面仍显示旧节点数/旧更新时间/旧错误，直到下次刷新。
- 建议：URL 变化时同步重置这三个字段；同步 `name.trim()/url.trim()`。

**M2 多选与批量操作整体缺失（桌面有、Android 无）**
- 位置：`ServerScreen.kt:35-61,71-104`；`SubscriptionScreen.kt:29-46,59-72`。
- 对照桌面：服务器/订阅列表均支持多选 + 批量删除、批量测速、批量更新、批量复制，另有筛选与排序（sun-ray `main.go:1123-1184,1361-1390`、`gui_speedtest.go:20-58`）。
- 影响：多节点场景只能逐条操作；无“测试全部/删除选中”等入口。
- 建议：按 iOS 习惯用 EditButton/长按进入多选模式，菜单增加批量删除、批量测速、批量刷新；至少补“复制节点”“复制订阅”单例操作（桌面 `srvdup`/`subdup`）。

**M3 策略页缺少排序与规则测试，编辑页缺少格式校验**
- 位置：`PolicyScreen.kt:26-30,43-50`；`EditScreens.kt:202-209`（仅校验非空）。
- 对照：桌面有“上移/下移/测试”（sun-ray `main.go:854-867`），编辑时校验域名不能带通配符/端口/路径（sun-ray `policy.go:122`）。
- 影响：规则顺序决定匹配优先级，Android 无法调整；非法域名可保存，随后内核启动报“策略 #N”错误（`gobridge/core.go:324-329`），用户无法在编辑页定位。
- 建议：补 moveUp/moveDown 与正则/格式校验；若 gobridge 已有 `normalizePolicy`/`matchPolicyFor`（`gobridge/policy.go:69,95,110`），可暴露给 UI 做保存前校验与规则测试。

**M4 服务器编辑表单字段远少于桌面，且未按协议/安全条件渲染**
- 位置：`EditScreens.kt:84-113`（只有名称/协议/地址/端口/密码/传输/安全/指纹/allowInsecure）。
- 对照桌面 `serverForm`（sun-ray `main.go:1682-1751`）与 `protocolSpec`（sun-ray `protocols.go:94-200`）：VLESS Flow/加密、VMess 加密方式/AlterId、SS 加密方法、Socks/HTTP 用户密码、WireGuard 对端公钥/预共享密钥/本地地址/KeepAlive/MTU、TLS SNI/ALPN、Reality PublicKey/ShortID/SpiderX 等均缺失；桌面对 `freedom/blackhole/dns/loopback` 不显示地址端口，安全/指纹仅在 `tls`/`reality` 时显示。
- 影响：Android 只能编辑桌面配置项的子集，复杂节点（TLS/Reality/WG）必须手改 JSON 或导入分享链接；当前无条件显示指纹/allowInsecure 会误导用户。
- 建议：按协议 spec 条件渲染，复用 Kotlin 模型已有字段（`Models.kt:48-78`），无需改 JSON 结构。

**M5 DNS 预设仍缺 `custom`，且未与域名解析策略联动**
- 位置：`GlobalScreen.kt:130-139,164-173`。
- 对照：`gobridge/dns.go:8-29` 与桌面 `dns.go:8-29` 均支持 6 种预设（含 `custom` + `dnsCustom`），桌面仅在“解析列表外的域名”开启时显示 DNS 区（sun-ray `main.go:815-824`）。
- 影响：导入含 `custom` 的 `sunray.json` 时 caption 显示“系统”，选中态丢失；Android 无法设置自定义 DNS；在 AsIs 策略下仍允许选 DNS，与桌面引导不一致。另 `LightPeakVpnService.kt:116-125` 仅映射 ali/cf 到系统 DNS（DoH 型无法映射，属预期差异，需说明）。
- 建议：补“自定义”选项与 `dnsCustom` 输入框，修正 caption 映射，按 `domainStrategy` 控制可见/禁用。

**M6 订阅地址“复制”被脱敏后不可用**
- 位置：`EditScreens.kt:174` 复制 `redactSubscriptionUrl(url)`（仅 scheme://host）。
- 影响：用户复制到的地址缺少 path/token，无法备份或迁移订阅；桌面复制的是完整地址。
- 建议：列表显示继续脱敏，复制操作改为原文 `url`。（已同步 security-audit-2；建议按 security-audit-2 的 P2-8 加一次性确认提示）

**M7 订阅 `lastError` 的脱敏只覆盖 Android 自身写入路径，导入桌面配置时仍可能泄漏凭据**
- 位置：`SubscriptionScreen.kt:63-68` 直接把 `sub.lastError` 显示在 caption；`MainViewModel.kt:279-280` 当前只用 `sanitizeUrl(sub.url)` 构造信息（早期版本的 `raw.replace(sub.url, safeUrl)` 已不在本快照，故 Android 自身更新失败路径不再把原始异常文本写入 `lastError`/日志）。
- 风险：桌面把 `err.Error()` 原样写入 `LastError`（sun-ray `subscription.go:45`，Go 的 `*url.Error` 常包含完整订阅 URL），而配置与 sunray.json 双向兼容。导入这类配置后，凭据会直接显示在订阅列表、随 `saveConfig` 落盘、并随“复制全部日志”外带。
- 建议：显示前统一脱敏（至少折叠为 `scheme://host`），或让 Go 侧返回固定错误码；同时当前 Android 实现完全丢弃错误细节，建议保留不含凭据的原因描述以便排障。

### 低

**L1 速度通知仍触发内核重启，且 speed-only 模式用全设备流量冒充代理速度**
- 位置：`MainViewModel.kt:84-87,119-121`（`setSpeedNotification` → `updateGlobal` → `applyServiceFlags` → ACTION_RESTART）；`LightPeakVpnService.kt:96,131,142-145`（无 VPN/代理时 `useTrafficStats = true`，用 `TrafficStats` 总量）。
- 影响：仅切换状态栏通知就断开并重连 VPN/代理；极端配置下通知显示整机流量。桌面 Touch Bar 不重启内核，且已修正为只计互联网方向流量（sun-ray commit cef95e2）。
- 建议：拆分“仅通知开关”与“需重载内核的设置”两条路径；无连接时不再单独启动速度服务。

**L2 测速结果只有 TCP 延迟，无速度与测试状态**
- 位置：`MainViewModel.kt:209-228`、`gobridge/latency_bridge.go:3-26`；`ServerScreen.kt:86-90` 仅展示 `latencyMs`。
- 对照：桌面通过临时内核实测代理延迟与下载速度，展示延迟/速度两列与“测试中…/失败”状态（sun-ray `gui_speedtest.go:62-110`、`main.go:1193-1194,1231-1257`）。
- 影响：`ServerResult.speedBps/testedAt` 在 Android 始终为 0；用户无法比较节点速度。
- 建议：明确标注“TCP 握手延迟”避免误解；若要对齐，把 `measureServer` 等价能力暴露到 gobridge。

**L3 日志副本不含版本号**
- 位置：`LogScreen.kt:30-35,42-47`。版本号只在屏幕 caption，复制全部日志时不含版本行；桌面启动即写入日志首行（sun-ray `main.go:287-292`）。
- 建议：初始化时在 `vm.logs` 写入 `LightPeak x.y.z (code)` 一行。

**L4 注释错位**
- 位置：`MainViewModel.kt:208` 的“移除订阅并清除它导入的节点”注释贴在 `testLatency()` 上，实际实现位于 `removeSubscription()`（`:241-249`）。建议移至正确函数。

## 三、桌面有但 Android 缺的功能清单

- 列表多选与批量操作：批量删除/测速/刷新/复制、按订阅筛选、列排序、节点复制。
- 策略：上移/下移调整优先级、规则测试窗口、编辑期格式校验。
- 节点测速：代理延迟 + 下载速度、测试状态、速度列。
- DNS：`custom` 预设与自定义 DNS 输入、`dnsCustom` 字段编辑。
- 服务器编辑：各协议专属字段（Flow、VMess 安全/AlterId、SS 方法、Socks/HTTP 认证、WireGuard、TLS SNI/ALPN、Reality 参数）。
- 全局设置：日志级别、TUN 接口名/MTU/网关（桌面专属项：autoStart/envProxy/softRender/Touch Bar/系统代理模式）。
- 日志：选中文本复制、版本写入日志首行。
