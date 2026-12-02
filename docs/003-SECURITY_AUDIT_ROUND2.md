# LightPeak 第二轮安全与配置只读审查报告

- 审查时间：2026-12-01
- 审查人：security-audit-2
- 审查范围：`/Users/songcheng/Developer/LightPak` 项目内源码、配置、CI workflow 与文档；未扫描用户主目录，未访问 `~/.gradle`、`~/.android`、`~/Library`，未读取 `TMP/` 内真实凭据文件。
- 方式：只读静态审查；结合工作区未提交改动（`git status` / `git diff`）与安全修复提交 `5dfbb66` 核对。

## 修订记录

- **2026-12-01 23:55**：与 data-audit-2 交叉核对后修正 P1-1。审查期间 `EditScreens.kt:174` 已由「复制原文 `url`」改为「复制 `redactSubscriptionUrl(url)`」，且 `SubscriptionScreen.kt:78-83` 的该函数现在只返回 `scheme://host`。此改动消除了剪贴板泄露，但让复制结果无法用于备份/迁移（path/token 丢失），属功能回归，**不是正确修复**。修订建议：恢复复制原文 `url`，点击时弹出一次性确认提示说明「地址含凭据，复制后其他应用可能读取」；列表 caption 继续脱敏。鉴于 Android 10+ 限制第三方剪贴板读取、且该操作由用户主动触发，P1-1 严重度由 P1 下调为 P2（编号改为 P2-8）。
- 同时发现 `SubscriptionScreen.kt:65` 现已把 `sub.lastError` 直接显示在订阅列表 caption 中，使可能含未脱敏 URL 凭据的错误文本从「持久化文件/日志」进一步扩散到「UI 可见」，风险上升，建议优先修复。
- **2026-12-01 23:57（事实校正，来自 data-audit-2 M7 并经本审查复核）**：当前快照 `MainViewModel.kt:279-280` 已删除 `raw.replace(sub.url, safeUrl)`，`message` 仅由 `sanitizeUrl(sub.url)` 构造，原始异常文本被完全丢弃。因此 **Android 自身订阅更新失败路径不再泄露明文 URL**，P1-2 的原文描述已过时。仍成立的残余路径是：桌面 sun-ray 生成的配置把 `err.Error()` 原样写入 `LastError`，Android 导入该配置后 `SubscriptionScreen.kt:63-68` 直接显示该字段，且会落盘、随「复制全部日志」外带。修正后的 P1-2 只针对这条跨设备配置导入路径。
- **2026-12-01 23:58（证据补强）**：data-audit-2 进一步给出桌面侧确切代码：`sun-ray/subscription.go:45` 为 `cur.LastError = err.Error()`，第 46 行 `a.addLog("[订阅] " + cur.displayName() + " 更新失败: " + err.Error())`，其中 `err` 来自第 41 行 `fetchSubscriptionNodes(s)`（Go 网络/URL 解析错误，可含 userinfo/token）。该桌面文件仍**不在本审查可读范围内**，以上为队友提供的第二手确认，未由本人独立读取复核。

## 一、结论摘要

本轮**未发现 P0（立即阻断发布）问题**。发现 **3 项 P1（必须修复）**、**8 项 P2（建议修复）**。多项本轮指定检查项已正确实现，详见第四节。

### 必须修复（P1）

| 编号 | 问题 | 位置 |
| --- | --- | --- |
| P1-2 | 跨设备导入 sun-ray 配置时，`lastError` 中的桌面原始错误（可能含 URL 凭据）被直接显示在订阅列表 caption、落盘并随日志复制外带 | `ui/SubscriptionScreen.kt:63-68`；桌面 `subscription.go:45`（data-audit-2 报告，范围外未复核） |
| P1-3 | 「共享给局域网」打开的是无认证开放代理（0.0.0.0 + `auth: noauth`），UI 无任何风险提示 | `gobridge/core.go:376-381`、`app/src/main/java/com/lightpeak/app/ui/GlobalScreen.kt:143-148` |
| P1-4 | `ignoreUnknownKeys = true` 静默丢弃未知 JSON 字段，违反 AGENTS.md 的 sun-ray 配置兼容要求，会造成配置往返数据丢失 | `ConfigRepository.kt:15-19`、`MainViewModel.kt:171`、`:244` |

### 建议修复（P2）

| 编号 | 问题 | 位置 |
| --- | --- | --- |
| P2-1 | 内核日志无条件写入系统 logcat，且「复制全部日志」可整体外带 | `vpn/XrayController.kt:43-46`、`ui/LogScreen.kt:32-34` |
| P2-2 | UI 订阅地址脱敏保留首段路径，订阅 token 常位于此，仍会泄露 | `ui/SubscriptionScreen.kt:73-79` |
| P2-3 | 分享链接复制把明文凭据静默写入剪贴板，无确认/警示 | `ui/EditScreens.kt:115-118`、`ui/ServerScreen.kt:55-57`、`vm/MainViewModel.kt:210-212` |
| P2-4 | debug receiver 导出且无权限保护；`ACTION_TEST_CONFIG` 绕过 `persistBlocked` 覆盖损坏配置 | `app/src/debug/java/com/lightpeak/app/vpn/DebugStartReceiver.kt:11-22`、`:40-42`、`app/src/debug/AndroidManifest.xml:5-7` |
| P2-5 | `011-SIGNING.md` 指引把 keystore、密码备份、全部 secrets 明文放在项目 `TMP/` | `docs/011-SIGNING.md:20-30` |
| P2-6 | `persistBlocked` 置位后无任何恢复入口，用户无法自行从配置错误中恢复 | `data/ConfigRepository.kt:24-25`、`:66-70`、`vm/MainViewModel.kt:73-81` |
| P2-7 | `shareServer()` 未捕获 Go 返回错误，异常协议/空地址时会抛到 Compose 点击回调导致崩溃 | `vm/MainViewModel.kt:210-212` |
| P2-8 | （原 P1-1，已降级并修订）「复制订阅地址」当前复制脱敏后的 `scheme://host`，功能失效；应恢复复制原文 + 确认提示 | `ui/EditScreens.kt:174`、`ui/SubscriptionScreen.kt:78-83` |

---

## 二、逐项详细发现

### P1-1 订阅地址复制未脱敏（剪贴板明文凭据）— 已修订为 P2-8

> **修订说明（2026-12-01 23:55）**：审查时的原始状态为下方记录。当前代码已被改为 `clipboard.setText(AnnotatedString(redactSubscriptionUrl(url)))`（`EditScreens.kt:174`），且 `SubscriptionScreen.kt:78-83` 的 `redactSubscriptionUrl()` 现在只返回 `scheme://host`。这导致复制结果无法备份/迁移。正确修复应为「复制原文 + 一次性确认提示」，并保留列表 caption 脱敏。严重度下调为 P2（见 P2-8）。本节其余内容仅作为审查时记录保留。

- **位置（审查时）**：`app/src/main/java/com/lightpeak/app/ui/EditScreens.kt:173-175`
  ```kotlin
  section(title = { CupertinoText("分享与链接".sectionTitle()) }) {
      actionRow("复制订阅地址") { clipboard.setText(AnnotatedString(url)) }
  }
  ```
- **问题**：
  - 同一个界面里，订阅列表的 caption 用 `redactSubscriptionUrl()` 做了脱敏（`SubscriptionScreen.kt:63`），但「复制订阅地址」直接把 `url` 原文放进剪贴板。设计意图明显是脱敏，复制路径漏掉了。
  - 订阅 URL 常以 `https://user:pass@host/...` 或 `https://host/<token>/...` 形式携带凭据/令牌。写入系统剪贴板后，前台应用、剪贴板同步/云输入法都可能读取，属于明确的凭据外泄面。
  - `AGENTS.md` 明确要求「分享链接与订阅内容含明文凭据，按密码对待」。此处没有按密码对待。
- **修复建议**：复制时输出脱敏后的地址，或弹出确认框明确告知「该地址包含凭据，复制后将暴露给其他应用」；仅提供「复制脱敏地址」，复杂场景可增加需要二次确认的「复制原始地址」。复用 `sanitizeUrl()` 的 `scheme://host` 口径，避免与 UI 展示脱敏规则不一致。

### P1-2 导入配置中的 `lastError` 未脱敏即显示（已按事实校正收窄）

- **位置**：
  - `app/src/main/java/com/lightpeak/app/ui/SubscriptionScreen.kt:63-68`
    ```kotlin
    caption = {
        CupertinoText(
            if (sub.lastError.isNotBlank()) "错误：${sub.lastError}"
            else "${sub.serverCount} 个节点 · ${redactSubscriptionUrl(sub.url)}",
        )
    }
    ```
  - `Models.kt:88` `SubscriptionConfig.lastError` 随配置持久化；`MainViewModel.kt:163-167` 的日志可被 `LogScreen.kt:32-34`「复制全部日志」整体外带。
  - 桌面侧 `sun-ray/subscription.go:45` 为 `cur.LastError = err.Error()`，第 46 行把同一错误写入桌面日志，`err` 来自第 41 行 `fetchSubscriptionNodes(s)`（Go 网络/URL 解析错误）—— **由 data-audit-2 提供确切代码，该桌面文件不在本审查可读范围内，未由本人独立读取复核**。
- **已更正的事实**：审查时记录的 `MainViewModel.kt:256-259` 中 `raw.replace(sub.url, safeUrl)` 已被移除。当前快照（`MainViewModel.kt:279-280`）为：
  ```kotlin
  val safeUrl = sanitizeUrl(sub.url)
  val message = "订阅「${sub.name}」更新失败（$safeUrl）"
  ```
  原始异常文本被完全丢弃。因此 **Android 自身订阅更新失败路径不再产生明文 URL 泄露**，原「字符串替换失效」的风险描述作废。这也是 `sanitizeUrl()` 设计意图的正确落地。
- **残余问题**：
  - 当用户把桌面 sun-ray 生成的 `sunray.json` 导入/迁移到本应用时，`lastError` 里可能保留桌面写入的原始错误文本（含 `user:pass@host`、`token=` 等）。
  - 当前 UI 对 `lastError` **不做任何脱敏**就直接显示在订阅列表 caption（与同一行对 `url` 的脱敏处理不一致），凭据会直接出现在屏幕上，可被截图/录屏外带；同时随配置落盘，并可能被复制到日志中。
  - 由于错误内容来自外部配置文件（信任边界之外），不能依赖上游格式，必须在显示/落盘侧做防御。
- **修复建议**：
  - 在 `SubscriptionScreen.kt:63-68` 显示 `lastError` 前统一走脱敏函数（复用 `sanitizeUrl()` 或专门的 `sanitizeError()`），至少剥离 `scheme://userinfo@host` 的 userinfo 与常见 `token=`/`key=` 参数。
  - 桌面侧同步改为返回固定错误码/不含 URL 的文案（该改动在 sun-ray 仓库，需由对应维护者处理；本审查仅记录风险）。
  - `lastError` 只保存固定枚举或脱敏摘要，不存原始异常文本；日志侧保留兜底遮蔽。

### P1-3 局域网共享为无认证开放代理且无风险提示

- **位置**：
  - `gobridge/core.go:376-381`
    ```go
    if !androidMode || g.ProxyEnabled {
        inbounds = append(inbounds, map[string]any{
            "tag": "mixed-in", "listen": listen, "port": listenPort,
            "protocol": "mixed", "sniffing": sniffing,
            "settings": map[string]any{"auth": "noauth", "udp": true},
        })
    }
    ```
  - `gobridge/core.go:280-283`：`AllowLAN` 时 `listen = "0.0.0.0"`。
  - `app/src/main/java/com/lightpeak/app/ui/GlobalScreen.kt:143-148`：「共享给局域网」开关无说明、无警告。
- **问题**：
  - 打开开关后，设备在局域网上暴露一个**无用户名/密码**的 SOCKS+HTTP 混合代理（`auth: noauth`，UDP 也开）。同一 Wi-Fi 下的任何设备都可直接借用该代理访问外网，流量计入用户套餐、可能触发滥用/溯源问题。
  - 开关文案「共享给局域网」让用户以为是受限共享，实际是完全开放的代理；缺少风险提示属于典型的「用户不知情的暴露面」。
- **修复建议**：
  - 最低成本：开关加 `caption` 明确写「同一网络内任何人可无密码使用此代理，请仅在可信网络开启」，首次开启弹确认框。
  - 更稳妥：为 mixed inbound 增加可选的用户名/密码（`auth: password`），「共享给局域网」开启时强制要求设置凭据；或限制可访问网段。
  - 默认保持 `allowLan = false`（当前 `Models.kt:25` 已是 false，正确）。

### P1-4 JSON 未知字段静默丢弃，破坏 sun-ray 配置兼容

- **位置**：
  - `app/src/main/java/com/lightpeak/app/data/ConfigRepository.kt:15-19`
    ```kotlin
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    ```
  - `app/src/main/java/com/lightpeak/app/vm/MainViewModel.kt:171`、`:244` 导入解析同样使用 `ignoreUnknownKeys = true`。
- **问题**：
  - Kotlin 模型与 `gobridge/core.go` 的 `appConfig` / `serverConfig` 字段一一对应，当前版本无字段漂移；但 `ignoreUnknownKeys = true` 意味着一旦 sun-ray 桌面端新增字段（或用户配置来自更新版本），本应用加载后**第一次保存就会把这些字段永久删除**。
  - `AGENTS.md` 明确要求「配置 JSON 字段与 sun-ray 的 `~/sunray.json` 保持兼容」。静默丢弃是静默数据丢失，违反该硬约束，且用户无从察觉。
  - 导入分享链接/订阅时同样会丢弃链接 JSON 里的未知字段（如 sun-ray 未来新增的扩展），再导出时信息丢失。
- **修复建议**：
  - 保存时保留原始 JSON 中的未知字段：在 `AppConfig` 中用 `@SerialName` 的 `JsonElement` 兜底字段收集 extras，或在 `ConfigRepository` 中把原始 JSON 解析为 `JsonObject`，合并已知字段写回后再序列化，未知字段原样保留。
  - 退而求其次：检测到未知 key 时通过 `lastError` 提示用户「配置含本版本不支持的字段，保存后将丢失」，并要求显式确认；绝不能无提示丢弃。
  - 增加往返测试：构造含未知字段的 sunray.json，load → save 后断言未知字段仍在。

---

## 三、逐项详细发现（P2）

### P2-1 内核日志无条件写入 logcat + 日志可整体外带

- **位置**：`app/src/main/java/com/lightpeak/app/vpn/XrayController.kt:43-46`
  ```kotlin
  fun emit(line: String) {
      Log.i("XrayBridge", line)
      mainHandler.post { onLog?.invoke(line) }
  }
  ```
  `app/src/main/java/com/lightpeak/app/ui/LogScreen.kt:32-34`：「复制全部日志」把 200 行日志原样写入剪贴板。
- **问题**：xray 输出经 `Log.i` 无条件进入系统 logcat（ADB、部分工具可读），用户「复制全部日志」又会把所有行整体带出。虽然 `gobridge/core.go:442-470` 的 `guiHandlerForConfig` 按 `logLevel` 过滤，但设为 `debug` 时会出现更详细内容；配置里 `logLevel` 用户可控，且错误文本里可能含节点地址/域名。
- **修复建议**：仅 `BuildConfig.DEBUG` 时写 logcat；release 只走 UI 日志。日志面板增加「复制前脱敏」选项，或在 `appendLog` 处对 UUID/密码/URL userinfo 做统一遮蔽。

### P2-2 UI 订阅地址脱敏不完整

- **位置**：`app/src/main/java/com/lightpeak/app/ui/SubscriptionScreen.kt:73-79`
  ```kotlin
  val path = url.path?.trim('/')?.substringBefore('/') ?: ""
  listOf(url.protocol, "://", url.host).joinToString("") + if (path.isBlank()) "" else "/$path/…"
  ```
- **问题**：userinfo 通过 `url.host` 被正确剥离，但**首段 path 被原样显示**。订阅服务常把 token 放在第一段路径（如 `https://example.com/<token>/api`），因此在列表中仍会泄露凭据。
- **修复建议**：与 `MainViewModel.sanitizeUrl()` 统一，只显示 `scheme://host`（必要时显示端口），完全不显示 path/query/fragment。

### P2-3 分享链接复制静默写入剪贴板

- **位置**：`ui/EditScreens.kt:115-118`、`ui/ServerScreen.kt:55-57`、`vm/MainViewModel.kt:210-212`。
- **问题**：分享链接按协议把 `secret`/`pass` 明文编码（vless/trojan/hysteria/socks/http 的用户信息；`ss://` 是 Base64 不是加密；`sunray://` 是 Base64URL(JSON)），点击「复制分享链接」即把凭据静默放入系统剪贴板。虽然这是分享功能本身所需，但缺少「此链接包含节点凭据」的提示，用户可能不知情就把凭据粘贴到聊天/笔记中。
- **修复建议**：点击后弹出确认或在按钮加 caption 说明链接含凭据；提供「隐藏密码复制」选项用于仅需节点信息的场景。

### P2-4 debug receiver 导出、无权限且绕过 persistBlocked

- **位置**：`app/src/debug/java/com/lightpeak/app/vpn/DebugStartReceiver.kt:11-22`、`:40-42`；`app/src/debug/AndroidManifest.xml:5-7`。
- **问题**：
  - receiver `android:exported="true"` 且无 `android:permission`，设备上任何应用都能发 `com.lightpeak.app.action.START/STOP/TEST_CONFIG`，启停 VPN 或改写配置。仅存在于 debug 构建，生产发布不受影响，故为 P2。
  - `ACTION_TEST_CONFIG` 中 `ConfigRepository(context).save(...)` 新建实例时 `persistBlocked` 默认 `false`，且**未先调用 `load()`**。若原配置文件损坏，这条路径会直接覆盖它，绕过了 AGENTS.md 要求的「解析/读取失败后拒绝后续 save」保护。
- **修复建议**：debug receiver 增加 signature 级自定义权限，或至少校验调用方为 shell/自身；`ACTION_TEST_CONFIG` 改为先 `load()` 再 `save()`，并在 `persistBlocked` 时拒绝写入；发布构建继续确保不包含该 receiver（当前已由 `src/debug` 隔离，正确）。

### P2-5 签名 secrets 明文落在项目 TMP

- **位置**：`docs/011-SIGNING.md:20-30`。
- **问题**：文档指引把 keystore、`.signing-pass`、含全部四个 secret 的 `github-secrets.txt` 明文放在项目 `TMP/`。虽然 `TMP/` 已 gitignore（`.gitignore:2`），但仍位于仓库目录内，可能被同步工具/打包脚本误带走，且密码备份长期留存。
- **修复建议**：在 GitHub 配置完 secrets 后删除 `TMP/github-secrets.txt` 与 `TMP/.signing-pass`；文档改为推荐从密码管理器读取，不再把明文清单作为「已准备好的数据」长期保留。**注意**：本审查未读取这些文件的实际内容。

### P2-6 persistBlocked 置位后无恢复入口

- **位置**：`data/ConfigRepository.kt:24-25`、`:66-70`；`vm/MainViewModel.kt:73-81`。
- **问题**：配置解析失败后 `persistBlocked = true`，此后所有 `save()` 返回 `false`。UI 虽然显示 `configError`，但没有任何「重置配置 / 重新加载」入口，用户无法自行恢复，只能手动清数据/ADB 删文件。数据保护意图正确（不覆盖损坏文件），但缺少受控恢复路径。
- **修复建议**：在「配置错误」区域增加「重置为默认配置」按钮，要求二次确认，明确告知会丢弃原文件；确认后删除原文件并重新 `load()`。不要自动备份/自动覆盖（保持 AGENTS.md 规则）。

### P2-7 shareServer 未捕获 Go 错误

- **位置**：`vm/MainViewModel.kt:210-212`
  ```kotlin
  fun shareServer(server: ServerConfig): String {
      return Gobridge.shareLink(Json.encodeToString(server))
  }
  ```
- **问题**：`gobridge/sharelink.go:28-38` 对不支持协议、空地址/端口/密钥会返回 error。gomobile 绑定把 Go error 作为异常抛到 Kotlin；该调用位于 Compose 的 `onClick`（`EditScreens.kt:117`、`ServerScreen.kt:56`），没有 try/catch，会直接崩溃。属于健壮性问题，同时会造成拒绝服务式体验。
- **修复建议**：在 `shareServer` 内 `runCatching`，失败返回空串并由 UI toast/日志记录「无法导出该节点」，绝不把异常抛到点击回调。

### P2-8 「复制订阅地址」复制脱敏地址导致功能失效（原 P1-1 修订）

- **位置**：`app/src/main/java/com/lightpeak/app/ui/EditScreens.kt:174`、`ui/SubscriptionScreen.kt:78-83`
  ```kotlin
  actionRow("复制订阅地址") { clipboard.setText(AnnotatedString(redactSubscriptionUrl(url))) }
  ```
  `redactSubscriptionUrl()` 现在只返回 `scheme://host`，path/query/token 全部丢失。
- **问题**：订阅地址的核心用途之一是备份/迁移，复制出来的 `https://host` 无法导入恢复，与桌面端复制完整地址的行为也不一致。用户看不到明确说明，只会得到一个不可用的结果。这是「为修安全问题而引入功能回归」，不是可接受的安全修复。
- **为什么降级**：Android 10+ 限制第三方应用读取剪贴板，且该操作由用户主动点击触发；真正需要的是「知情同意」而非「静默篡改内容」。
- **修复建议（兼顾安全与功能）**：
  1. 恢复 `clipboard.setText(AnnotatedString(url))`，复制完整原文；
  2. 点击时弹出一次性确认框，文案写明「该地址包含访问凭据，复制后请注意不要粘贴到不可信位置」；
  3. 列表 caption 继续使用脱敏版本（但需要按 P1-2 的修订对 `lastError` 也做脱敏）；
  4. 如需兼顾「安全分享」，可另加一个明确的「复制脱敏地址」菜单项，而不是替换原有复制行为。

---

## 四、已正确实现 / 无需修改的指定检查项

以下为本轮任务点名要求核查且**确认已正确实现**的项目：

1. **ConfigRepository 的 persistBlocked**：`data/ConfigRepository.kt:24-41`、`:66-70`。`load()` 捕获 `SerializationException` 与通用 `Exception`，置位 `persistBlocked` 并保留原文件；`save()` 在置位时直接返回 `false`。符合「加载失败保留原文件、拒绝覆盖」规则。
2. **原子落盘**：`ConfigRepository.kt:72-74` 先写 `lightpeak.json.tmp` 再 `renameTo`，同目录内替换是原子的；失败时保留原文件并设置 `lastError`。正确。
3. **应用数据不可备份**：`app/src/main/AndroidManifest.xml:12` `android:allowBackup="false"`，避免含凭据的配置被系统备份带出。正确。
4. **订阅 HTTPS / SSRF 校验**：`gobridge/subscription_shared.go:93-229`。
   - `validateSubscriptionURL()` 仅允许 `https`，拒绝空主机、`localhost`/`.localhost`、非公网 IP 字面量；
   - `restrictedSubscriptionDialer` 在**拨号时自行解析并逐一校验所有解析结果**，任一为非公网地址即拒绝，且直接拨号到校验过的 IP，能够防御 DNS rebinding；
   - 重定向同样经过 `validateSubscriptionURL()`，且限制 10 次；
   - `privateSpecialCIDRs`（`gobridge/core.go:246-258`）覆盖 IANA 特殊用途网段（含 CGNAT、IPv6 ULA/link-local 等）。
   - 结论：SSRF 防护设计完整，未发现可绕过路径。
5. **导入节点 id 分配**：`gobridge/subscription_bridge.go:60-73` 的 `ensureServerIDs()` 保证批内 id 非空且唯一；`parseSunrayLink()` 显式清空 id（`sharelink.go:213-214`），`MainViewModel.kt:184` 与 `:249-254` 有 Kotlin 侧空 id 兜底。未发现 id 冲突或注入问题。
6. **凭据密码输入遮蔽**：`ui/SectionRows.kt:50-75` 的 `labeledField(sensitive = true)` 使用 `PasswordVisualTransformation()`；`ui/EditScreens.kt:89` 的「UUID / 密码」字段已启用。正确（建议后续为「显示密码」切换留出位置，非必须）。
7. **通知权限仅在开启速度通知时请求**：`ui/GlobalScreen.kt:79-95`。只有 `checked == true` 且 SDK ≥ TIRAMISU 且未授权时才 `launch(POST_NOTIFICATIONS)`；拒绝时仅写日志，不修改开关状态。正确。（注：工作区新增的 `MainViewModel.setSpeedNotification()` 当前未被 UI 调用，属于功能未接通，非安全问题。）
8. **新增服务端点校验**：`ui/EditScreens.kt:59-68` 校验非 freedom 协议地址必填、端口 1–65535；`vm/MainViewModel.kt:109-117` 的 `setListenPort()` 同样校验 1–65535 并在非法时写日志且不落盘。正确。
9. **日志内容中的订阅 URL 脱敏**：`vm/MainViewModel.kt:296-304` 的 `sanitizeUrl()` 只保留 `scheme://host`，正确剥离 userinfo/query/fragment。当前 `updateSubscription()`（`:279-280`）已完全丢弃原始异常文本，仅用 `sanitizeUrl()` 构造错误提示，Android 自身更新失败路径不再泄露明文 URL（原「字符串替换失效」问题已修复）。残余风险仅限外部导入配置中的 `lastError`，见 P1-2。
10. **签名 secrets 使用**：`.github/workflows/build.yml:10-13` 默认 `contents: read`，仅 `release` job（`:126-143`）有 `contents: write`；tag 与 `versionName` 一致性断言（`:39-50`）；secrets 先映射到 job 级 env（`:20-22`、`:55-58`、`:81-85`），未硬编码、未出现在 `if` 中；上传前 `apksigner verify`（`:95-107`）；发布只在 `signed == 'true'` 时进行。`app/build.gradle.kts:25-39` 从环境变量读取并对密码做 trim，无明文。整体正确。
11. **VpnService 暴露面**：`AndroidManifest.xml:30-44` 中 service `android:exported="false"` 且要求 `BIND_VPN_SERVICE` 权限。正确。
12. **debug receiver 的构建隔离**：`DebugStartReceiver` 与 debug manifest 位于 `src/debug`，release 构建不会包含。隔离方式正确（缺陷仅限 debug 构建内，见 P2-4）。

---

## 五、修复优先级建议

1. **先修 P1-2（残余路径）**：Android 自身更新路径已修好；剩余风险是导入桌面配置后 `lastError` 在 `SubscriptionScreen.kt:63-68` 未脱敏即显示。对显示路径统一脱敏，并推动桌面侧不写原始异常文本。
2. **P1-1 已修订为 P2-8**：不要继续用「复制脱敏地址」这种破坏功能的修法；恢复复制原文并加确认提示（见 P2-8）。
3. **再修 P1-3**：给局域网共享加显式风险告知与确认；理想情况加入认证。
4. **P1-4** 需要一定改动（保留未知字段），但关系到 AGENTS.md 的配置兼容硬约束，建议在下一个版本前完成，并补往返测试。
5. 其余 P2 项可按常规迭代处理；其中 P2-4 的 `persistBlocked` 绕过即使在 debug 构建也建议顺手修掉，避免调试时覆盖用户真实配置。

## 六、审查限制

- 仅做静态只读审查，未运行动态渗透测试、未实际触发订阅网络请求、未验证 DNS rebinding 的运行时行为。
- 未读取 `TMP/` 下的真实凭据文件，未访问用户主目录或其他系统路径。
- 未构建 APK；构建/CI 相关结论来自 workflow 与 Gradle 脚本的静态阅读（与 qa-build 的工作互为补充）。
