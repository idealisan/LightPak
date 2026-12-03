# 验收标准（AC）：系统 App 过滤开关与新增订阅默认勾选

- **提出时间**：2026-12-03
- **状态**：用户明确确认，不要用「审计发现」覆盖此规则

## AC 内容

1. App 名单按「第三方」和「系统预装」分成两个分组。系统预装分组的判定用 `ApplicationInfo.FLAG_SYSTEM`（`AppEntry.isSystem`），把所有系统预装 App 都放进来（包括 `com.google.*`、厂商预装等）。
2. 系统分组顶部有 Switch「显示安卓系统 App」，**默认关闭**。
3. 该 Switch **只控制包名以 `com.android.` 开头的 App** 是否显示：
   - 关闭：隐藏 `com.android.*` 开头的 App；
   - 打开：全部显示。
4. 其他系统预装 App（如 `com.google.android.*`、厂商预装）**不受该 Switch 过滤**，无论开关状态都始终显示。
5. 关闭 Switch 时，只从白/黑名单中清除 `com.android.*` 开头的包名；**不得清除其他系统预装 App 的勾选**。

## 背景 / 禁止事项

- 用户原话：「通过包名 com.android. 开头来过滤，但其他的系统预装的 App 不受过滤」。
- 曾有一次错误修复把 Switch 改成按 `AppEntry.isSystem`（FLAG_SYSTEM）过滤并清除所有系统包勾选，导致 Google/厂商预装 App 被误隐藏、勾选被误清。已按本 AC 回退，**禁止再次改成 `isSystem` 过滤**。
- 分组仍按 `isSystem`（FLAG_SYSTEM）划分，这一点不变——不能因为 Switch 的前缀规则就把分组也改掉。

## 实现位置

- `app/src/main/java/com/lightpeak/app/ui/RoutePolicyScreen.kt`
  - 系统分组渲染：`systemApps.filter { showAndroidSystemApps || !it.packageName.startsWith("com.android.") }`
  - 关闭时清除：`apps.filter { it.packageName.startsWith("com.android.") }` 的勾选

---

## AC 2：新增订阅默认在订阅分组里选中

- **提出时间**：2026-12-03
- **内容**：通过「新增订阅」创建一个订阅后，它必须默认出现在订阅分组筛选页的已勾选列表中，否则该订阅的节点在服务器列表里不可见。
- **实现**：`MainViewModel.addSubscription()` 在 upsert 新订阅后，把新订阅 id 加入 `visibleGroups`（基于 `freshConfig()` 最新快照）。
- **注意**：此前该逻辑在 ViewModel 大修时被覆盖丢失，已恢复；禁止再省略这一步。

---

## AC 3：订阅列表按创建顺序排列（最新在最下）

- **提出时间**：2026-12-03
- **内容**：订阅列表按**创建时间正序**排列，最早创建的在最上，**最新创建的在最下**。不要按名称字典序。
- **实现**：
  - `SubscriptionConfig` / `SubscriptionEntity` 增加 `createdAt: Long`；
  - `MainViewModel.addSubscription()` 创建时写入 `System.currentTimeMillis()`；
  - `SubscriptionDao.observeAll()/getAll()` 用 `ORDER BY createdAt ASC, name ASC`；
  - `AppDatabase` 版本升到 2（内测阶段允许重建，不做迁移）。
- **注意**：曾有 `ORDER BY name ASC` 导致按名称字典序排列，新订阅位置随机；禁止改回名称排序。
