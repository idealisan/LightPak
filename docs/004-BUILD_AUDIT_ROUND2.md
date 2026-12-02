# 第二轮构建只读审查报告（BUILD_AUDIT_ROUND2）

- 审查人：build-audit-2
- 审查时间：2026-12-01 23:46–23:48
- 范围：只读审查 `/Users/songcheng/Developer/LightPak` 项目内文件，未运行新构建、未访问 `~/.gradle` / `~/.android` / `~/Library`，未发起全盘 find。
- 说明：审查期间工作树被并发修改（详见「并发修改提示」），本报告基于 **23:48 的快照**。

---

## 一、问题清单

### [高] README 发布命令 tag 名称不一致

- 位置：`README.md:77-78`
- 问题：
  ```bash
  git tag v0.2.2        # 第 77 行：已更新
  git push origin v0.1.0 # 第 78 行：仍是旧 tag
  ```
  按文档操作会推送旧 tag `v0.1.0`（或在 tag 不存在时失败），新 tag `v0.2.2` 不会被推送，CI 的 `v*` 发版流程与 tag 断言都不会按 0.2.2 触发。
- 严重程度：**高**（直接导致发版命令错误）
- 修复建议：第 78 行改为 `git push origin v0.2.2`。

### [中] README 关于通知权限的说明与实现相反

- 位置：`README.md:104` vs `app/src/main/java/com/lightpeak/app/ui/GlobalScreen.kt:82-89`、`app/src/main/AndroidManifest.xml:7`
- 问题：README 称「应用**不请求通知权限**」，但：
  - Manifest 声明了 `android.permission.POST_NOTIFICATIONS`；
  - `GlobalScreen.kt:89` 在用户开启「状态栏速度通知」且 SDK≥33、未授权时调用 `notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)` 动态申请。
- 严重程度：**中**（文档误导用户，且与 v0.2.0 新增的速度通知功能不一致）
- 修复建议：README 改为「仅在用户开启状态栏速度通知时按需申请通知权限；未授权不影响 VPN 建立」，或同步说明实际权限行为。

### [中] tag 推送未配置签名 secrets 时 CI 静默成功、不产出 Release

- 位置：`.github/workflows/build.yml:52-54, 79-123, 126-128`
- 问题：`Prepare signing keystore` 的 `if: env.LP_KEYSTORE_BASE64 != ''` 在 secrets 缺失时跳过，`signed` 输出保持空；release job 的 `if: ... && needs.build.outputs.signed == 'true'` 随之跳过。结果：推了 `v*` tag、CI 全绿，但既不构建签名 APK，也不创建 Release，且无任何错误提示。
- 严重程度：**中**（发版静默失败）
- 修复建议：在 `Assert tag matches versionName` 之后增加一个 tag 专属断言：
  ```yaml
  - name: Require signing secrets on tag
    if: startsWith(github.ref, 'refs/tags/v') && env.LP_KEYSTORE_BASE64 == ''
    run: |
      echo "::error::tag 发布必须配置签名 secrets（LP_KEYSTORE_* / LP_KEY_ALIAS / LP_KEY_PASSWORD）"
      exit 1
  ```

### [中] 当前未提交改动没有任何构建验证记录

- 位置：`TMP/assemble-debug-final.log`（22:25:10）与改动文件时间对比
- 问题：最新成功构建日志时间为 **22:25:10**，而本轮改动均发生在其后：`app/build.gradle.kts` 23:35、`SectionRows.kt` 23:37、`MainScreen.kt` / `EditScreens.kt` / `PolicyScreen.kt` / `ServerScreen.kt` / `SubscriptionScreen.kt` 23:39–23:40、`LogScreen.kt` 23:40、`GlobalScreen.kt` 23:46、`MainViewModel.kt` 23:47。当前工作树含新文件 `EditScreens.kt` 与多个 Composable 签名变更，**没有**覆盖这些改动的 `assembleDebug` / `assembleRelease` / `test` 成功记录。
- 静态检查：`MainScreen.kt:234-244` 的调用点与新签名（尾部 `onRegisterActions` lambda）一致；未发现明显的调用参数不匹配。但静态检查不能替代编译。
- 严重程度：**中**（合并/打 tag 前存在编译或运行风险）
- 修复建议：变更稳定后由 qa-build 执行 `./gradlew test :app:assembleDebug`，release 侧 `assembleRelease` + `apksigner verify`，并确认日志时间晚于最后一个源文件修改时间。

### [低] LogScreen 存在未使用的 import

- 位置：`app/src/main/java/com/lightpeak/app/ui/LogScreen.kt:14`
- 问题：`import io.github.robinpcrd.cupertino.CupertinoNavigationTitle` 在文件中仅出现于 import 行，未使用（`CupertinoText` 才是实际使用的组件）。
- 严重程度：**低**（仅编译警告）
- 修复建议：删除该 import。

### [低] 品牌名残留（不影响构建，建议统一）

- 位置：`.github/workflows/build.yml:113,121,136`；`docs/011-SIGNING.md:13,28-29,32,47,50-52`；`README.md:48,50`；`app/src/main/java/com/lightpeak/app/vpn/LightPeakVpnService.kt:27`
- 问题：品牌已改为 LightPeak（README 标题、Manifest label `LightPeak`、产物名 `LightPeak-*`），但仍有：
  - CI artifact 名 `lightpak-arm64-debug` / `lightpak-arm64-release-signed`；
  - keystore 文件名/别名 `lightpak-release.jks` / `lightpak`；
  - 通知渠道 ID `lightpak-vpn`。
- 严重程度：**低**
- 修复建议：artifact 名可改为 `lightpeak-*` 以统一品牌；keystore 别名与通知渠道 ID 属于既有运营/运行时标识，改名需重签或会产生旧渠道残留，建议保留并在文档中注明「历史标识，故意不随品牌改名」。

---

## 二、已确认正确的项（无问题）

1. **包名/applicationId**：`app/build.gradle.kts:9,13` 的 namespace/applicationId 均为 `com.lightpeak.app`；全仓（排除 `TMP/` 与 `build/`）无 `com.lightpak.app` 残留；Manifest 无 `package` 属性，符合 AGENTS 约定。
2. **版本号**：`app/build.gradle.kts:16-17` versionCode 4→5、versionName 0.2.1→0.2.2，单调递增且与 tag `v0.2.1` 历史一致。CI `build.yml:45-49` 的 `v${versionName} == github.ref_name` 断言与当前 `versionName = "0.2.2"` 的 grep 写法匹配。
3. **buildConfig 开启**：`app/build.gradle.kts:62` 的 `buildConfig = true` 由 `LogScreen.kt:42-43` 的 `BuildConfig.VERSION_NAME / VERSION_CODE / APPLICATION_ID` 实际使用支撑，不是多余开关。
4. **Cupertino / Haze**：`gradle/libs.versions.toml:12,25` 固定 `cupertino 3.3.1`，全仓无 `haze` 引用，Haze 已撤销干净；无 `material3` 导入，符合 UI 硬规则。
5. **CI 权限与发布链路**：`build.yml:11-12` 全局 `contents: read`，`build.yml:130-131` 仅 release job `contents: write`；release job 仅由 `v*` tag 且 `signed == 'true'` 触发（`:128`）；`apksigner verify --verbose --print-certs` 在上传/发布前执行（`:96-107`）。
6. **产物命名**：`build.yml:91-93,99-100,142` 的 `LightPeak-<version>-arm64-v8a.apk` 与 `README.md:72` 一致。
7. **签名配置**：`app/build.gradle.kts:25-49` 仅在有 keystore 环境变量时应用 release 签名；minSdk 24 下 `enableV1Signing=false` / `enableV2Signing=true` 符合 AGENTS。
8. **脚本钉版仍成立**：`scripts/regenerate-aar.sh:10,15,20,28-31` 的 NDK `29.0.14033849`、Go `go1.27.3`、gomobile `v0.0.0-20261117202452-47699113848a`、arm64/androidapi 24 与 `AGENTS.md`、`README.md:63,100`、`gobridge/go.mod`（`tool golang.org/x/mobile/cmd/gobind`、同版本 `x/mobile`）一致；Gradle Wrapper `8.11.1`（`gradle/wrapper/gradle-wrapper.properties:3`）且 jar 已跟踪；`libs.versions.toml` 全为精确版本（AGP 8.9.1、Kotlin 2.2.10、Compose BOM 2025.10.01 等）。
9. **AAR 新鲜度**：`app/libs/xray.aar` mtime 23:05:49，晚于所有 gobridge 源文件（最新 `latency_bridge.go` 23:05:22），且 AAR 与 gobridge 同在 HEAD `2268455` 提交，未见滞后。但仓库未记录 AAR 内容哈希，无法仅靠 git 证明二进制与源码严格一致；建议在重新生成时把 `sha256sum app/libs/xray.aar` 与源码 commit 写入提交说明。
10. **debug 广播入口**：`README.md:91-96` 的两个 adb action 均可用——`ACTION_TEST_CONFIG` 在 `DebugStartReceiver.kt:15,41` 显式处理；`com.lightpeak.app.DEBUG_START` 走 `DebugStartReceiver.kt:26-32` 的兜底分支启动服务。debug-only 文件位于 `app/src/debug/`，不会进入 release。

---

## 三、并发修改提示

审查期间工作树发生变化，报告为快照：

- 初始 `git status`（23:46:12）中 `app/src/main/java/com/lightpeak/app/vpn/LightPeakVpnService.kt` **未修改**；23:48 复查时已出现 TrafficStats 相关改动（`useTrafficStats`、速度统计分支）。
- `MainViewModel.kt` mtime 23:47:56，`GlobalScreen.kt` mtime 23:46:58，均晚于本轮审查开始时间。
- 当前未提交清单（23:48 快照）：修改 11 个（`README.md`、`app/build.gradle.kts`、7 个 UI 文件、`MainViewModel.kt`、`LightPeakVpnService.kt`），新增 3 个（`ui/EditScreens.kt`、`docs/002-FEATURE_PARITY.md`、`docs/001-UX_GUIDELINES.md`）。
- 建议：待变更稳定后重新跑一次 `git status` 与构建，再决定打 `v0.2.2` tag。按 `AGENTS.md`，GitHub 远程仓库应尽快 commit/push，避免改动堆积。

---

## 四、修复优先级建议

1. 先修 `README.md:78` 的 tag 名称（高）。
2. 取消/修正 README 通知权限描述（中）。
3. CI 增加 tag 无签名 secrets 的失败断言（中）。
4. 变更稳定后补一轮构建验证（中）。
5. 清理未用 import、统一 artifact 命名（低）。
