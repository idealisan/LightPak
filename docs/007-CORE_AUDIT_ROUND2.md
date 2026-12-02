# 第二轮核心代码只读审查报告（CORE_AUDIT_ROUND2）

- 审查人：core-audit-2（只读；唯一写入文件即本报告）
- 审查时间：2026-12-01 23:45–23:51（CST）
- 范围：`gobridge/*.go`、Kotlin `vpn/`、`vm/`、配置模型与仓库、`app/libs/xray.aar`，以及 sun-ray 桌面版速度采样实现。
- **重要前提**：审查期间队友仍在并发修改工作区。本报告依据以下快照，`MainViewModel.kt` 在 23:50:43 又有改动，请以当前文件为最终准绳：
  - `gobridge/core.go` 22:51:47；`bridge.go` 22:41:09；`config_bridge.go` 22:51:29；`latency_bridge.go` 23:05:22
  - `LightPeakVpnService.kt` 23:48:09；`MainViewModel.kt` 23:50:43；`app/libs/xray.aar` 23:05:49
  - `gobridge/subscription_shared.go` 23:49:31（晚于 AAR 生成，见 H-2）

证据分类：**已验证**＝直接读到源码/运行测试/解包 AAR 确认；**仅静态推断**＝逻辑推演，未实机或运行时验证。

---

## A. 端口代理 / VPN 双模式

**结论：双模式 inbound 选择逻辑正确，与 sun-ray 配置双向兼容。**

- 已验证 `gobridge/core.go:376-385`：Android 下 `!androidMode || g.ProxyEnabled` 使 mixed inbound 仅在 `proxyEnabled=true` 时加入；`g.TunEnabled && (!androidMode || !helper)` 使 tun inbound 由 `tunEnabled` 控制。
- 已验证 `gobridge/core.go:294`：`helper := g.TunEnabled && g.TunHelper`，而 `TunHelper` 是 `json:"-"` 且 Kotlin 从不设置（`Models.kt:20-41` 无该字段），Android 上 `helper` 恒为 false，因此 `!helper` 分支恒成立，tun inbound 不会被意外跳过。
- 已验证 `gobridge/core.go:369-370`：`metadataOnly/routeOnly` 在 Android 恒为 false，符合 `config_bridge_test.go:29-39` 的断言；这是正确的，因为 VpnService 下发的是 IP，必须由 xray 从载荷嗅探域名并替换地址。
- 已验证 `gobridge/protocols.go:387`：出站 tag 为 `"proxy"`，与 `bridge.go:172-176` / `core.go:571-574` 的 `outbound>>>proxy>>>traffic>>>` 计数前缀一致，流量统计不会漏计。

问题：

| 编号 | 位置 | 问题 | 严重程度 | 建议 | 证据 |
|---|---|---|---|---|---|
| A-1 | `gobridge/core.go:373-385` | 两个开关都关时 `inbounds` 为空数组；`BuildConfig` 仍是可导出的 JNI API（`Gobridge.java:40`） | 低 | Kotlin 侧 `LightPeakVpnService.kt:132-134` 已保证此时不启动内核，故实际无空 inbound 实例；可在 `BuildConfig` 中直接返回错误以防御误用 | 已验证 |
| A-2 | `sun-ray/core.go:29-61,372` vs `gobridge/core.go:29-62,376` | sun-ray 的 `globalConfig` 没有 `proxyEnabled`/`speedNotification`，且其 mixed inbound 无条件加入 | 提示 | LightPeak JSON 被 sun-ray 读取时两个新字段被忽略、行为退化为 sun-ray 原样（可用）；反向读取 sunray.json 也正常。`002-FEATURE_PARITY.md` 应注明这两字段为 Android 专有 | 已验证 |

---

## B. `StartWithAppConfig` 的 fd=0 路径

**结论：fd<=0 被当作“纯端口代理、无 TUN”，行为正确；错误路径清理 env 已由测试覆盖。**

- 已验证 `gobridge/config_bridge.go:52-78`：`tunFd>0` 才 `SetTunFd`，否则 `clearTunFd()`；`BuildConfig`/`SetTunFd`/`Start` 任一失败都会 `clearTunFd`。
- 已验证 `gobridge/bridge.go:59-62`：`SetTunFd` 拒绝 `fd<3`，所以 fd=1/2 会走错误分支，只有 fd=0 走“无 TUN”分支。
- 已验证 `xray-core/proxy/tun/tun_android.go:25-38`：`NewTun` 读 `xray.tun.fd`，缺省 `"0"` 后会对 fd 0 调 `SetNonblock`/`F_DUPFD_CLOEXEC`；但该路径仅在 tun inbound 存在时触发，而 Kotlin 在 `tunEnabled=true` 时必传入 `builder.establish()` 的真实 fd（`LightPeakVpnService.kt:107-128`）。

| 编号 | 位置 | 问题 | 严重程度 | 建议 | 证据 |
|---|---|---|---|---|---|
| B-1 | `gobridge/config_bridge.go:64-72` | 若 `establish()` 异常地返回 fd=0 且 `tunEnabled=true`，Go 会清空 env，xray 随后把 stdin 当 TUN 使用（置非块并复制） | 低（概率极低） | 在 `StartWithAppConfig` 中增加校验：`tunFd<=0 && 配置含 tun inbound` 时直接返回错误，而不是静默清空 | 仅静态推断 |
| B-2 | `gobridge/config_bridge.go:82-84`、`xray-core/common/platform/platform.go:42-52` | `clearTunFd` 只清 `xray.tun.fd`，未清等价别名 `XRAY_TUN_FD` | 低 | 同时 `Unsetenv(platform.NewEnvFlag(platform.TunFdKey).AltName)`；本应用不主动设置别名，故仅防御性 | 已验证 |
| B-3 | `gobridge/config_bridge_test.go:107-115` | 失败清 fd 测试用的是 fd=42，未覆盖 fd=0 / 成功路径 | 低 | 增加表驱动：fd=0、fd=1、fd=42 × 成功/失败 | 已验证 |

---

## C. 日志 handler 重注册

**结论：重注册是必要且正确的，不会累积 handler，也不会造成泄漏。**

- 已验证 `xray-core/common/log/log.go:52-59`：`RegisterHandler` 用 `atomic.Pointer.Store`，**替换**旧 handler，不是追加。
- 已验证 `xray-core/app/log/log.go:28-43`：`core.Start()` 过程中 `app/log.New` 会注册自己的 handler，覆盖 `SetLogSink` 装进去的 handler；因此 `bridge.go:115-120` 在 `inst.Start()` 后重注册是必需的。桌面版 `core.go:525-527` 同理。
- 已验证关闭时不恢复 handler（`xray-core/app/log/log.go:149+` 无 `RegisterHandler`），所以 Stop 后旧 sink 留存是预期；下一次 Start 会先被 xray 覆盖、再被重注册，无累积。
- 已验证 `xray-core/common/log/log.pb.go:28-31`：Severity 数值 Error=1 < Warning=2 < Info=3 < Debug=4；`core.go:450-455` 的 `gm.Severity > h.level` 丢弃策略正确（级别越高越详细）。

| 编号 | 位置 | 问题 | 严重程度 | 建议 | 证据 |
|---|---|---|---|---|---|
| C-1 | `gobridge/bridge.go:110-120` | `inst.Start()` 期间（含启动错误）由 xray 自己的 handler 接管，这些日志不会进入 UI 日志页 | 低 | 可考虑注册一个把消息同时转发给 xray 原 handler 与 sink 的复合 handler；当前影响仅是启动期日志缺失，不影响功能 | 已验证 |
| C-2 | `gobridge/bridge.go:118` vs `69-75` | `e.sink` 在 `Start` 中未持锁读取，而 `SetLogSink` 持锁写入，理论数据竞争 | 低 | 持 `e.mu` 读一次到局部变量；Kotlin 只在创建 Engine 时调用一次 `setLogSink`（`XrayController.kt:21-29`），实际不触发 | 仅静态推断 |
| C-3 | `gobridge/bridge.go:38-42` | Android `logHandler.Handle` 不过滤 severity，全部转给 Kotlin；日志量由 xray `loglevel` 配置控制 | 提示 | 无需改动；debug 级别下日志页会快速滚动，但 `MainViewModel.kt:165-167` 已限制 200 行 | 已验证 |

---

## D. Engine 生命周期与并发/竞态

- 已验证 `XrayController.kt:19-37`：`start()`/`stop()` 均 `@Synchronized`，上层已串行化；Go `Engine.Start` 内部还有 `e.mu` 双重检查（`bridge.go:78-84,122-124`），无 TOCTOU 导致双实例。
- 已验证生成的绑定 `TMP/cupertino-inspect/aarcheck/gobridge/Engine.java:62,66`：`startWithAppConfig`/`stop` 均声明 `throws Exception`，Go 错误会抛到 Kotlin，`reconcile()` 的异常由 `LightPeakVpnService.kt:72-79` 捕获并 `stopAll()`，状态一致。
- 已验证 `XrayController.kt:43-47`：JNI 日志回调在 Go 线程，经 `mainHandler.post` 切回主线程；`onLog` 在 `MainActivity.kt:35` 绑定 ViewModel，不持有 Activity，无泄漏。
- 已验证 `uplink()/downlink()`（`XrayController.kt:39-41`）与 `stop()` 都从主线程调用（`LightPeakVpnService.kt:51-52,101`），实际无竞争；Go 侧 `counter()` 持锁取 `inst`，`TrafficStats` 并发访问由 xray 内部锁保护。

| 编号 | 位置 | 问题 | 严重程度 | 建议 | 证据 |
|---|---|---|---|---|---|
| D-1 | `XrayController.kt:33-37` | 若 `engine.stop()` 抛异常，`engine = null` 不执行；Engine 留存但 `inst` 已置 nil | 低 | `try { engine?.stop() } finally { engine = null }`；下一次 `start` 也能工作，故当前仅状态不洁 | 仅静态推断 |
| D-2 | `XrayController.kt:39-41` | `uplink/downlink` 未同步，若将来从非主线程调用会读到失效 engine | 低 | 加 `@Synchronized` 或用 `@Volatile` | 已验证（当前调用方均在主线程） |

---

## E. `LightPeakVpnService.reconcile` 状态机与前台通知

**结论：核心启停顺序正确，但存在配置生效盲区、DNS 预设映射缺口与速度通知一致性问题。**

已验证的正确点：

- `LightPeakVpnService.kt:101-104`：先 `XrayController.stop()` 再关旧 `tunPfd`，顺序正确，避免 xray 仍在使用 fd 时被关闭。
- `LightPeakVpnService.kt:126-134`：`establish()` 后立刻把 fd 传给内核，内核在 `Start` 时复制 fd（`bridge.go:56-58` 注释与 `tun_android.go:35-38` 一致），Kotlin 保留原 pfd 到下次 reconcile，无悬空 fd。
- `LightPeakVpnService.kt:136-147`：只有 `XrayController.start` 成功后才置 `connected/proxyConnected`，异常由 `onStartCommand` catch 兜底。
- `LightPeakVpnService.kt:67-83`：`startForeground` 在任何耗时操作前调用，符合 Android 12+ 5 秒限制；失败时 `stopAll` 移除通知。

问题：

| 编号 | 位置 | 问题 | 严重程度 | 建议 | 证据 |
|---|---|---|---|---|---|
| E-1 | `MainViewModel.kt:84-87` vs `150-170` | `updateGlobal()` 会触发 `applyServiceFlags()`→ACTION_RESTART，但 `addServer/removeServer/updateServer/setActive` 走 `saveConfig()`，**不重启内核**。运行中切换激活节点不会生效 | 中 | 让这些函数统一走 `updateGlobal { it.copy(...) }`，或显式调用 `applyServiceFlags()` | 已验证 |
| E-2 | `LightPeakVpnService.kt:116-125` | VpnService.Builder 只为 `ali`/`cf` 添加 DNS；`ali-doh`/`cf-doh`/`custom`/`system` 一个都不加。catch-all 路由下系统解析可能失败或走底层 DNS | 中 | 无论 xray DNS 预设为何，都向隧道至少添加一个明文 DNS（`223.5.5.5` / `1.1.1.1`）；DoH 预设映射到对应明文地址 | 仅静态推断（未实机验证解析路径） |
| E-3 | `LightPeakVpnService.kt:95-99,131,145` 与 `MainViewModel.kt:96-100` | 服务支持“仅速度通知”模式（用 `TrafficStats` 统计整机流量），但 ViewModel 在该组合下直接 `return`，UI 永远进不去；两处语义矛盾 | 低 | 二选一：删除服务的 speed-only 分支，或放开 ViewModel 的 early return 并在 UI 明示“统计整机流量” | 已验证 |
| E-4 | `LightPeakVpnService.kt:202-212` | `formatSpeed` 用默认 Locale 的 `"%.1f"`，部分语言显示逗号小数；桌面 `fmtBytes`（sun-ray/main.go:570-583）固定点号 | 低 | 使用 `String.format(Locale.US, "%.1f %s", ...)`；并对 <1024 B/s 显示整数如桌面 | 已验证 |
| E-5 | `LightPeakVpnService.kt:40-62,174-200` | 每秒 `buildNotification()` 都调用 `createChannel()`（重复 no-op）；且 `postDelayed` 在末尾，若 `notify` 抛异常则速度更新永久停止 | 低 | `onCreate` 里建一次 channel；`try { notify } finally { postDelayed(...) }` | 已验证 |
| E-6 | `LightPeakVpnService.kt:28` | `CHANNEL_ID = "lightpak-vpn"` 仍为旧包名 | 提示 | 改为 `lightpeak-vpn`（会导致已存在的通知渠道 ID 变化，需评估是否接受） | 已验证 |
| E-7 | `MainViewModel.kt:92-101` | 快速连续切换多个全局开关会连发多个 ACTION_RESTART，每次都完整重建内核与 TUN | 低 | 合并/去抖（如 `Handler.postDelayed` 200ms 合并），避免连续 `establish()` | 仅静态推断 |

---

## F. TCP 延迟测试

- 已验证 `gobridge/latency_bridge.go:13-27`：5 秒 `DialTimeout`，仅测 TCP 握手。
- 已验证 `MainViewModel.kt:198-208`：在 `Dispatchers.IO` 调用，结果 `withContext(Main)` 写日志，不阻塞 UI，异常 `runCatching` 兜底。

| 编号 | 位置 | 问题 | 严重程度 | 建议 | 证据 |
|---|---|---|---|---|---|
| F-1 | `MainViewModel.kt:202` | 文案“TCP 延迟 N ms”易被理解成代理链路延迟 | 低 | 改为“TCP 握手 N ms（不代表代理速度）” | 已验证 |
| F-2 | `gobridge/latency_bridge.go:17-19` | `strconv.Atoi(port)` 接受负数与 >65535，错误信息不友好 | 低 | 像 `core.go:276-279` 一样做 1–65535 范围校验 | 已验证 |
| F-3 | `gobridge/latency_bridge.go:21` | 手工输入带方括号的 IPv6 地址会被 `JoinHostPort` 二次加括号 | 低 | 先 `strings.Trim(host, "[]")`。解析链接走 `u.Hostname()`（`subscription_shared.go:331` 等）已无括号，常规流程不受影响 | 仅静态推断 |

---

## G. AAR 与包名

- 已验证 `app/libs/xray.aar` mtime 23:05:49 晚于当时全部 Go 源码；解包 `xray-sources.jar` 确认存在 `Engine.startWithAppConfig(String,long)`、`Gobridge.testServerLatency(String,String)`，均 `throws Exception`，说明 AAR 已包含双模式与 TCP 测试的最新绑定。
- 已验证 `app/build.gradle.kts:9,14` 的 `namespace`/`applicationId` 均为 `com.lightpeak.app`；manifest 用相对名（`.MainActivity` / `.vpn.LightPeakVpnService`），AAR 内 manifest 为 `go.gobridge.gojni`，无冲突。

| 编号 | 位置 | 问题 | 严重程度 | 建议 | 证据 |
|---|---|---|---|---|---|
| G-1 | `gobridge/subscription_shared.go:101-135` vs `app/libs/xray.aar` | 该 Go 文件在 23:49:31 被再次修改（订阅错误信息脱敏），晚于 AAR 生成时间 12+ 分钟；预构建 AAR 与工作区 Go 源码不一致 | **中** | 发布前必须按 `AGENTS.md` 用 `scripts/regenerate-aar.sh` 重新生成 AAR（arm64 单架构），或回退该 Go 改动，否则 APK 不含脱敏修复 | 已验证 |
| G-2 | `app/build.gradle.kts:20` | `versionName = "0.2.2"` 而当前 HEAD tag 为 `v0.2.1` | 提示 | 发布 tag 必须是 `v0.2.2` 才能通过 CI 的 `v${versionName} == github.ref_name` 断言（qa-build 已覆盖） | 已验证 |

---

## H. Go 测试覆盖

已验证：`GOCACHE=TMP/go-cache go test ./...` 通过（`ok lightpak/gobridge 3.478s`）。当前仅 `gobridge/config_bridge_test.go` 一个测试文件，共 5 个测试。

覆盖缺口（均已验证为“无对应测试”）：

1. 双模式矩阵未覆盖：没有 `proxyEnabled=true,tunEnabled=false`（纯端口代理）、`proxyEnabled=false,tunEnabled=true`（纯 VPN）、两者全关的构建测试；`TestBuildConfigAndroidTun`（`config_bridge_test.go:12-47`）只测了“双开”，且未断言 mixed inbound 是否存在，只断言了 tun 与嗅探字段。
2. `StartWithAppConfig` 只测了失败清 fd（`config_bridge_test.go:107-115`），未覆盖 fd=0、未覆盖成功路径。
3. `TestServerLatency` 没有任何测试（空地址/非法端口/IPv6/超时）。
4. 日志 handler 重注册没有测试（难以单测，可用假 sink 调用 `SetLogSink` + `Start` 失败路径验证最终 handler 指向 sink）。

建议新增表驱动测试（示意）：

```go
func TestBuildConfigInboundMatrix(t *testing.T) {
    // (proxyEnabled, tunEnabled) -> 期望出现的 inbound protocol 集合
    cases := []struct {
        proxy, tun bool
        want       []string // "mixed", "tun"
    }{
        {true, true, []string{"mixed", "tun"}},
        {false, true, []string{"tun"}},
        {true, false, []string{"mixed"}},
        {false, false, nil},
    }
    // 对每组生成 JSON，断言 `"protocol": "mixed"`/`"protocol": "tun"` 出现与否，
    // 并断言 Android 配置不含 autoSystemRoutingTable/autoOutboundsInterface。
}
```

---

## I. 状态栏速度通知：对齐桌面版采样算法（team-lead 补充项）

### I.1 桌面版事实（均已验证）

| 维度 | sun-ray 实现 | 位置 |
|---|---|---|
| 采样周期 | 1 秒（`time.Tick(time.Second)`） | `sun-ray/main.go:556-568` |
| 窗口 | `liveSpeedWindow = 3`，最近 3 个 1 秒样本的算术平均（整数除法） | `main.go:515,520-552` |
| 首帧 | 只建立基线、返回 0，不产生样本 | `main.go:531-535`；`traffic_test.go:38` |
| 复位 | `delta = total - prev`，负数钳为 0（内核重建计数器归零） | `main.go:536-540`；`traffic_test.go:43-44` |
| 刷新频率 | 仍是每 1 秒刷新 header / tray tip / Touch Bar，但显示值是 3 秒平均 | `main.go:556-567,562-565` |
| 单位/格式 | 1024 进制；<1024 显示 `"%d B"`，其后 KB/MB/GB/TB 用 `"%.1f %s"`，展示时追加 `/s` | `main.go:570-583,562-563` |
| 展示 | header `↑ %s  ↓ %s`；托盘 `↑%s ↓%s`；Touch Bar 压缩为 `1.2M` | `main.go:603,183, touchbar_darwin.go:192-208` |

桌面语义：**刷新 1 Hz、显示 3 秒滑动平均**，单个突发会在平均值里停留 3 秒再滑出（`traffic_test.go:29-45` 明确断言）。

### I.2 LightPeak 现状（已验证）

`LightPeakVpnService.kt:40-62`：每 1 秒做一次**裸差分** `(up-lastUp).coerceAtLeast(0)`，无窗口、无平滑；首帧立即执行并把累计量当速度；格式为 `"%.1f B/s"`（小数位随 Locale 变化）。导致通知数字抖动明显，与桌面表现不一致。

### I.3 可直接落地的改造方案

在 `LightPeakVpnService` 内新增（常量与算法严格对齐桌面）：

```kotlin
private const val SPEED_INTERVAL_MS = 1000L
private const val SPEED_WINDOW = 3

private class SpeedWindow {
    private var prev = 0L
    private var started = false
    private val samples = LongArray(SPEED_WINDOW)
    private var count = 0
    private var next = 0

    fun sample(total: Long): Long {
        if (!started) { started = true; prev = total; return 0 }
        val delta = (total - prev).coerceAtLeast(0) // 计数器归零钳 0
        prev = total
        samples[next] = delta
        next = (next + 1) % SPEED_WINDOW
        if (count < SPEED_WINDOW) count++
        return samples.take(count).sum() / count
    }
}
```

接入要点：

1. 字段替换：`private val upWindow = SpeedWindow()`、`downWindow = SpeedWindow()`；删除 `lastUp/lastDown`。
2. `speedRunnable` 中用 `upWindow.sample(up)` / `downWindow.sample(down)` 得到速率，再格式化。
3. 调度：首帧只建基线，随后 `postDelayed(this, SPEED_INTERVAL_MS)`；若要避免前 3 秒显示 0，可在 `reconcile()` 启动速度通知前用当前计数调用一次 `sample()` 丢弃（预热基线），否则严格照桌面首帧返回 0。
4. 格式化对齐 `fmtBytes`：<1024 显示 `"$n B/s"`；其后用 `String.format(Locale.US, "%.1f %s", value, unit)`，unit 依次 KB/MB/GB/TB。
5. **不要提高刷新频率**：通知保持 1 Hz，平滑由 3 秒窗口提供；更高频率会增加通知渠道写入与电量开销。
6. `reconcile()` 每次重建内核/切换统计源（Xray 计数 ↔ `TrafficStats`）时要新建 `SpeedWindow`，避免把不同计数体系相减。
7. 沿用现有 `try/finally` 保证 `postDelayed` 一定执行（见 E-5）。

预期效果：显示值每 1 秒刷新、代表最近 3 秒平均速率；计数器归零不会产生负速度；格式与桌面一致。

---

## 总结

- **无崩溃级（Critical）问题**。
- **中等问题 3 项**：E-1（切换节点不生效）、E-2（DoH/自定义 DNS 预设下 VPN 无 DNS 服务器）、G-1（AAR 落后于最新 Go 改动）。
- 其余为低 severity 的健壮性、一致性与测试覆盖缺口；日志 handler 重注册与 fd=0 路径经核查均属正确实现，无需回退。
- 速度通知按 I.3 的 3 秒窗口 + 1 Hz 刷新方案改造即可与桌面版对齐。
