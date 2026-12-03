# QA 审计缺陷清单（2026-12-03）

五人 QA 团队（qa-data / qa-vm / qa-ui / qa-gobridge / qa-build）对项目做只读审计的汇总。每条含位置、现象、触发条件、影响、修复建议、级别。状态列由修复阶段更新。

级别：P0 阻断 / P1 高 / P2 中 / P3 低。

## P1（全部需修复）

| # | 级别 | 位置 | 现象 | 触发条件 | 影响 | 修复建议 | 状态 |
|---|---|---|---|---|---|---|---|
| 1 | P1 | `MainViewModel.kt:287,294` | `saveRoutePolicy` 末步 `updateGlobal` 写回 287 行捕获的旧 global 常量，覆盖刚派生的 domainStrategy | 保存路由策略 | 域名策略被静默回退 | 按 DB 当前值单字段写 routeAds | 已修 |
| 2 | P1 | `MainViewModel.kt:201-210` | `updateGlobal` 同写旧整行 | 连续改两个全局项 | 后者丢前者 | 事务内读改写 | 已修 |
| 3 | P1 | `MainViewModel:210,245,297,387,445,485,498,744` + `LightPeakVpnService:95` | `applyServiceFlags` 不看写结果且早于异步写完成；服务读旧快照 | 改开关后立刻启动服务 | 停服或空节点启动 | 写成功后再触发，或随 Intent 带配置 | 已修 |
| 4 | P1 | `LightPeakVpnService.kt:95` | 主线程 `runBlocking(IO)` 读 DB；多表快照非原子 | 冷启 / 与 UI 写并发 | ANR 风险、torn read、无效内核配置 | 整体包 `withTransaction`，改 IO 挂起读或随 Intent 带配置 | 已修 |
| 5 | P1 | `MainScreen.kt:143-144` + `VM:193-199` | 域名策略入口直写 `global.domainStrategy`，与 `domainResolution` 双真源 | 先选解析再改全局域名策略 | UI 显示 resolve、内核实际 AsIs | 域名页改调 `setDomainResolution`，派生只留一处 | 已修 |
| 6 | P1 | `VM:164,736-741,438-444,478-484` | `runWrites` 短路无回滚 | 订阅更新/删除中途失败 | 半更新、activeId 悬空 | Room 事务或补偿写 | 已修 |
| 7 | P1 | `VM:362,377,595,619,717` | 写基于异步 Flow 回填的旧 `_config` | 连点 / 多订阅刷新并发 | 互相覆盖、setActive 交错 | 写串行化（Mutex/actor） | 已修 |
| 8 | P1 | `VM:245-248` | 清激活组后仍按旧开关走 RESTART | 取消勾选含活跃节点的组 | 空 activeId 运行 | 显式禁用开关 | 已修 |
| 9 | P1 | `RoutePolicyScreen.kt:234-241` + `MainScreen.kt:555-568` | 策略页 mode/白名单/黑名单/routeAds 为本页 remember，未上提 | 点「DNS 预设」再返回 | 未保存的 staged 修改全部丢失 | 状态提到 MainScreen 按路由存续 | 已修 |
| 10 | P1 | `EditScreens.kt:148,176` + `SectionRows.kt:97-99` | 密钥/密码仍 `sensitive=true` 掩码 | 编辑节点查看凭据 | 与「不脱敏」冲突，无法核对 | 删 sensitive 参数及分支 | 已修 |
| 11 | ~~P1~~ **误判，已回退** | `RoutePolicyScreen.kt:363-365` | 审计认为「只按 `com.android.` 前缀过滤」是缺陷 | — | 该行为是**用户明确需求**，不是缺陷；错误改成 `isSystem` 会误隐藏 Google/厂商预装 App | 已回退为 `com.android.` 前缀过滤；AC 见 `docs/020-AC_SYSTEM_APP_FILTER.md` | 已按 AC 修正 |
| 12 | P1 | `MainScreen.kt:274,220-237` + `RoutePolicyScreen:466` | 新增 DNS 服务商初始地址空、保存无校验；删除无确认 | 空地址保存 / 删除在用服务商 | 空 dnsCustom 解析失败；静默重置 system | 地址非空校验 + destructive 确认 | 已修 |
| 13 | P1 | `AndroidManifest.xml:44,51-55` | VPN service `exported=false` 却声明 `SUPPORTS_ALWAYS_ON=true` | 系统开启常开 VPN | 跨 UID 绑定被拒，能力必失效 | 改 `exported=true`，保留 BIND_VPN_SERVICE | 已修 |
| 14 | P1 | `README.md:83-84` | 发布命令仍写 v0.2.2 | 按文档发版 | CI tag 断言失败 | 同步为 v0.3.0（或当前版本） | 已修（v0.3.1） |
| 15 | P1 | `build.gradle.kts:21-22` | HEAD 比 v0.3.0 多提交仍 versionCode 8/0.3.0 | 下一版沿用 | 已装用户收不到更新 | 升 versionCode 并加单调断言 | 已修（9/0.3.1 + CI 断言） |
| 16 | P1 | `ExportContractTest.kt:114,190-224` | 三条导出测试自证式断言（直接读 sub.url / Json.encodeToString / joinToString），不调生产函数 | UI 导出实现改脱敏/重排 | 契约假绿 | 抽生产纯函数供测试调用 | 已修 |
| 17 | P1 | `ShareFormatter.kt:179,61-72,89` vs `gobridge/sharelink.go:100,105,110,116,122` | userinfo 转义用 query 规则，`$ & + , ; =` 被转成 `%24` 等，Go 原样保留 | 凭据含这些字符 | 分享链接与 Go 输出不一致 | 独立 userinfoEscape 并补黄金值 | 已修 |
| 18 | P1 | `LightPeakVpnService.kt:163-172` | 白名单空集回退「只 disallow 自身」，等于放行所有 App | 白名单为空 | 与需求相反，全量隧道 | 空名单不 establish 或明确提示 | 已修 |

## P2

| # | 位置 | 现象 | 影响 | 修复建议 | 状态 |
|---|---|---|---|---|---|
| 19 | `ConfigRepository.kt:99-130` | observeConfig 多表 combine 连续输出中间态 | UI 闪动、visibleServerIds 瞬时算错 | 单事务读+单一 StateFlow 或去重 | 已修 |
| 20 | `ConfigRepository.kt:209-212` + `AppDatabase.kt:17-18` | 破坏性迁移 dropAllTables、exportSchema=false | schema 变更静默清数据 | 补显式 Migration、关闭 destructive、开启 exportSchema | **不修（用户决定：内测阶段不做迁移，允许丢数据从头开始）** |
| 21 | `ConfigRepositoryTest.kt:288-302` 等 | FakeConfigStore.snapshot 复制生产逻辑；34 字段无全字段往返 | 映射偏差测不出 | Robolectric 断言 snapshot==observeConfig.first()，补全往返 | 已修 |
| 22 | `Converters.kt:19-23` | 解码失败一律回退 emptyList，无日志 | 白名单/DNS 静默清空 | 区分空串与非法 JSON、记录错误 | 已修 |
| 23 | `GlobalConfig` 更新 | updateGlobal 把 global 行写与 dnsProviders 增删拆多次 | 非原子 | 数据层补批量写 API | 已修 |
| 24 | `MainScreen.kt:249` | 删除 staged DNS 后 choicePending=null | 顶部保存消失，须另选 | 置为 "system" | 已修 |
| 25 | `SubscriptionScreen.kt:105` + `SectionRows.kt:65,467,398-405` | 长 URL 无约束，swipe 行 Clip 无省略号，选中行可换行撑高 | 难辨、行高跳动 | 统一 maxLines=1 + Ellipsis | 已修 |
| 26 | `RoutePolicyScreen.kt:187-195` | 同前缀包名截断后不可区分 | 易勾错 App | 长按看全称或双行 | 已修 |
| 27 | `LogScreen.kt:37-39` | 日志长度变化即滚到底 | 上翻查历史被拉回 | 仅已处底部时自动滚 | 已修 |
| 28 | `GlobalScreen.kt:195-198` + `VM:347-352` | 端口非法 VM 拒绝但对话框仍关闭 | 错误不可见 | 失败保留对话框并内联报错 | 已修 |
| 29 | `SectionRows.kt:441,200-204` | 外层/内层均 clickable | 双触发、箭头区无响应 | 统一外层处理 | 已修 |
| 30 | `MainScreen.kt:296-300,442-448` | 底栏手动 hazeEffect 与 Scaffold 模糊叠加 | 双重模糊、违反 AGENTS | 移除手动 hazeEffect | 已修 |
| 31 | `README.md:27` | 仍写五个 tab | 与实现漂移 | 改四个 tab 并注明日志入口 | 已修 |
| 32 | `dns.go:74` | localhost+skipFallback 无 domains | 本地域名走远端 | 复用 localDomainRules 填 domains | 已修 |
| 33 | `VM:691,737` | 刷新订阅先删旧节点级联清测速结果 | 每次刷新结果丢失 | 只删差集或恢复结果 | 已修 |
| 34 | `VM:682,686,719` | 拉取/写回期删订阅仅前置检查 | 可写孤儿节点 | 事务内复核 | 已修 |
| 35 | `VM:540` | 测速写失败也置 configError | 误报配置错误 | 区分测速与配置写错误 | 已修 |
| 36 | `VM:59,132` | 首帧空配置闪烁；空节点不复位开关 | UI 抖动、状态不一致 | 初值加载态；空节点复位 | 已修 |
| 37 | `build.gradle.kts:11,103` | abi 属性无白名单 | 传错值静默选错 AAR | 加 require 校验 | 已修 |
| 38 | `AndroidManifest.xml:11` | QUERY_ALL_PACKAGES 与 queries 重复 | Play 政策风险 | 移除 queries | 已修 |
| 39 | README/AGENTS/Models.kt:69 | 文档仍写 lightpeak.json/persistBlocked/load() | 误导维护 | 同步为 Room 现状 | 已修（README/AGENTS；Models.kt:69 由 qa-data 处理） |
| 40 | `libs.versions.toml:13` + `MainScreen.kt:444` | haze alpha 版且自套模糊 | 行为漂移 | 评估替换/移除手动层 | 已修（依赖删除；qa-ui 同步删除全部 haze 用法） |
| 41 | `scripts/regenerate-aar.sh:7-17` | 硬编码 /Users/songcheng | 不可复现 | 改相对路径/环境变量 | 已修 |
| 42 | `AndroidManifest(debug):7` | receiver 无权限保护 | debug 安全问题 | 加 permission | 已修（signature 权限 + adb run-as） |

## P3

| # | 位置 | 现象 | 修复建议 | 状态 |
|---|---|---|---|---|
| 43 | `MainViewModel.kt:591,660-661` | 批量分享每个坏节点刷一条日志 | 汇总一条 | 已修 |
| 44 | `Models.kt:69` | 注释称 id 缺省由 load() 补号，但 load() 已删 | 删除半句 | 已修 |

## 已确认无问题

- ServerConfig 34 字段与 gobridge/core.go 逐项一致，toModel/toEntity 双向齐全。
- GlobalConfig/SubscriptionConfig 字段完整，subscriptionId blank↔null 转换正确。
- ensureGlobalRow 覆盖 5 个单列写方法；两级 FK CASCADE 正确且被测试覆盖。
- replacePolicies/visibleGroups/upsertDnsProvider 事务正确。
- 导出黄金值确由 Go 生成；IPv6 双括号、VMess/sunray Base64、freedom/wireguard 一致。
- 订阅 SSRF 防护（URL 校验+拨号 IP 校验+10MB+重定向校验+错误不泄凭据）到位。
- AAR 契约 encodeDefaults=true 且 Go/Kotlin 字段一一对应。
- 依赖版本全部精确锁定；CI 权限/签名/ABI 校验链路完整。

## 修复记录

### 统一验证（2026-12-03，team-lead）

- `./gradlew testDebugUnitTest --rerun-tasks --no-daemon`：**BUILD SUCCESSFUL**，65 条单测全部通过（0 失败 / 0 错误 / 0 跳过）。
- `./gradlew assembleDebug -Plightpeak.abi=x86_64 --no-daemon`：BUILD SUCCESSFUL；`adb install -r` 到 emulator-5554 成功；启动后界面正常渲染、进程存活、无崩溃。
- gobridge：`cd gobridge && go test ./...` → ok（由 qa-gobridge 验证）。
- 提交：审计文档 `72017a3`；本轮修复提交见 git log（a140082 等）。

### 分成员修复摘要

- 2026-12-03 qa-build（构建/文档，未提交、未跑 Gradle——Gradle 窗口由 qa-data 独占）：#13/#14/#15/#31/#37/#38/#39/#40/#41/#42 已修。
  - 版本 9 / 0.3.1；CI 新增 versionCode 单调断言（checkout `fetch-depth: 0`）。
  - Manifest：VPN service `exported=true`、移除冗余 `<queries>`；debug receiver 加 signature 级权限，adb 广播改用 `run-as`。
  - 删除 haze 依赖（qa-ui 同步移除 MainScreen 全部 haze 用法）；abi 加 `require` 白名单；脚本去硬编码路径；README/AGENTS 同步 Room/四 tab/58 条单测/双架构。
