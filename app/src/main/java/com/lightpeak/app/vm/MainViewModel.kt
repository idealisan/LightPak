package com.lightpeak.app.vm

import android.app.Application
import android.net.VpnService
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lightpeak.app.data.AppConfig
import com.lightpeak.app.data.ConfigRepository
import com.lightpeak.app.data.DnsProviderConfig
import com.lightpeak.app.data.GlobalConfig
import com.lightpeak.app.data.PolicyConfig
import com.lightpeak.app.data.ServerConfig
import com.lightpeak.app.data.ServerResult
import com.lightpeak.app.data.ShareFormatter
import com.lightpeak.app.data.defaultServer
import com.lightpeak.app.data.newId
import com.lightpeak.app.data.SubscriptionConfig
import com.lightpeak.app.data.UNGROUPED_GROUP
import com.lightpeak.app.vpn.LightPeakVpnService
import com.lightpeak.app.vpn.VpnState
import com.lightpeak.app.vpn.XrayController
import gobridge.Gobridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

import kotlinx.serialization.json.Json
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Serializable
data class SpeedResult(val latencyMs: Int, val speedBps: Double)

/** Live test status for a server; kept in the VM so it survives screen recomposition. */
data class ServerTestState(
    val running: Boolean = false,
    val failed: Boolean = false,
    val message: String = "",
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    // gomobile/Go reads default-valued fields (e.g. port=443) that kotlinx
    // omits by default, so bridge payloads must encode defaults explicitly.
    private val jsonFull = Json { encodeDefaults = true }
    private val repository = ConfigRepository(app)

    // 单一内存源由 Repository 的多表 Flow 驱动；写路径只调用领域化方法，
    // 不再自己构造整份 AppConfig 落盘。
    private val _config = MutableStateFlow(AppConfig())
    val config: StateFlow<AppConfig> = _config.asStateFlow()
    private val _testStates = MutableStateFlow<Map<String, ServerTestState>>(emptyMap())
    val testStates: StateFlow<Map<String, ServerTestState>> = _testStates.asStateFlow()

    val selectedTab = mutableStateOf(0)
    val vpnConnected = mutableStateOf(false)
    // upBytes/downBytes are cumulative counters; upSpeed/downSpeed are the
    // derived bytes-per-second values shown in the connection section.
    val upBytes = mutableStateOf(0L)
    val downBytes = mutableStateOf(0L)
    val upSpeed = mutableStateOf(0L)
    val downSpeed = mutableStateOf(0L)
    private val upWindow = SpeedWindow()
    private val downWindow = SpeedWindow()
    val logs = mutableStateListOf<String>()
    val configError = mutableStateOf<String?>(null)
    // UI alerts: enabling a service with no nodes, and deleting an active node.
    val noServerAlert = mutableStateOf(false)
    val pendingServerDeleteIds = mutableStateOf<Set<String>>(emptySet())
    val pendingSubscriptionDeleteIds = mutableStateOf<Set<String>>(emptySet())

    init {
        viewModelScope.launch {
            var first = true
            repository.observeConfig().collect { cfg ->
                _config.value = cfg
                // 冷启动恢复只在第一次聚合发出时做一次，避免把"用户添加了首个节点"
                // 误当成"进程重启"。
                if (first) {
                    first = false
                    restoreServiceState(cfg)
                }
            }
        }
        viewModelScope.launch {
            VpnState.connected.collect { vpnConnected.value = it }
        }
        viewModelScope.launch {
            VpnState.uplink.collect { upBytes.value = it }
        }
        viewModelScope.launch {
            VpnState.downlink.collect { downBytes.value = it }
        }
        viewModelScope.launch {
            VpnState.lastError.collect { error -> error?.let { appendLog(it) } }
        }
        viewModelScope.launch {
            while (isActive) {
                if (VpnState.connected.value) {
                    val up = XrayController.uplink()
                    val down = XrayController.downlink()
                    VpnState.uplink.value = up
                    VpnState.downlink.value = down
                    upSpeed.value = upWindow.add(up)
                    downSpeed.value = downWindow.add(down)
                } else {
                    upWindow.reset()
                    downWindow.reset()
                    upSpeed.value = 0
                    downSpeed.value = 0
                }
                delay(1000)
            }
        }
    }

    /**
     * Cold start: bring the foreground service back in line with the persisted
     * switches. Android kills it when the process is force-stopped or the device
     * reboots (START_NOT_STICKY), so the saved config alone is not enough —
     * without this the UI shows VPN/proxy as "on" while nothing is running.
     */
    private fun restoreServiceState(cfg: AppConfig) {
        if (cfg.servers.isEmpty()) return
        val g = cfg.global
        if (!g.tunEnabled && !g.proxyEnabled) return
        if (g.tunEnabled && VpnService.prepare(getApplication()) != null) {
            // Permission was revoked while the app was gone; don't start a
            // service that would fail to establish the TUN. The user can
            // re-enable VPN manually, which triggers the permission prompt.
            appendLog("VPN 权限已失效，请手动重新开启 VPN")
            return
        }
        applyServiceFlags(g)
    }

    // ---- 写路径辅助 ----

    /** 统一结果回填：成功清空 configError，失败写入错误并追加日志（语义同旧 saveConfig）。 */
    private fun handleWriteResult(result: Result<Unit>) {
        result.onSuccess { configError.value = null }
            .onFailure { e ->
                val message = e.message ?: "配置保存失败"
                configError.value = message
                appendLog(message)
            }
    }

    /** 把一次领域写操作投到 IO 并回填错误；调用点仍保持原来的 staged-save 时序。 */
    private fun write(action: suspend () -> Result<Unit>) {
        viewModelScope.launch { handleWriteResult(action()) }
    }

    /** 顺序执行多个领域写：任一失败即短路，保证一次点击内的跨表写入顺序。 */
    private suspend fun runWrites(vararg actions: suspend () -> Result<Unit>): Result<Unit> {
        for (action in actions) {
            val result = action()
            if (result.isFailure) return result
        }
        return Result.success(Unit)
    }

    private suspend fun runWrites(actions: List<suspend () -> Result<Unit>>): Result<Unit> =
        runWrites(*actions.toTypedArray())

    /**
     * UI 的 DNS 自定义Provider仍通过 updateGlobal 写入，而 dnsProviders 已拆到独立表；
     * 这里做增量同步，保证该入口与新的领域写路径一致，不改 UI 调用方式。
     */
    private suspend fun syncDnsProviders(
        before: List<DnsProviderConfig>,
        after: List<DnsProviderConfig>,
    ): Result<Unit> {
        if (before == after) return Result.success(Unit)
        val beforeIds = before.map { it.id }.toSet()
        val afterIds = after.map { it.id }.toSet()
        val actions = mutableListOf<suspend () -> Result<Unit>>()
        (beforeIds - afterIds).forEach { id -> actions.add { repository.deleteDnsProvider(id) } }
        after.forEach { provider -> actions.add { repository.upsertDnsProvider(provider) } }
        return runWrites(actions)
    }

    /** domainResolution 是唯一真源；写入后同步 gobridge 仍读取的 global.domainStrategy。 */
    private suspend fun persistDomainResolution(value: String): Result<Unit> {
        val first = repository.setDomainResolution(value)
        if (first.isFailure) return first
        return repository.updateGlobal {
            it.copy(domainStrategy = if (value == "resolve") "ipifnonmatch" else "asis")
        }
    }

    fun updateGlobal(block: (GlobalConfig) -> GlobalConfig) {
        val before = _config.value.global
        val next = block(before)
        write {
            runWrites(
                { repository.updateGlobal { next } },
                { syncDnsProviders(before.dnsProviders, next.dnsProviders) },
            )
        }
        applyServiceFlags(next)
    }

    // ---- Subscription group filtering (需求一) ----

    /** Server ids that belong to a currently visible group. */
    val visibleServerIds: Set<String>
        get() = _config.value.servers
            .filter { server ->
                val group = server.subscriptionId.ifBlank { UNGROUPED_GROUP }
                group in _config.value.visibleGroups
            }
            .map { it.id }
            .toSet()

    /**
     * Persist the group filter page in one shot: both the visible groups and
     * the subscription display order come from the page's staged state, so
     * Back can discard either without touching the config.
     * UNGROUPED is forced in, and the active node is cleared if its group is
     * no longer visible (active node must be visible).
     */
    fun setVisibleGroups(groups: Set<String>) {
        val current = _config.value
        val subIds = current.subscriptions.map { it.id }.toSet()
        val nextVisible = (groups + UNGROUPED_GROUP).intersect(subIds + UNGROUPED_GROUP)
        val active = current.servers.firstOrNull { it.id == current.activeId }
        val activeGroup = active?.subscriptionId?.ifBlank { UNGROUPED_GROUP }
        val nextActiveId = if (activeGroup != null && activeGroup in nextVisible) current.activeId else ""
        write {
            runWrites(
                { repository.setVisibleGroups(nextVisible) },
                { repository.setActive(nextActiveId) },
            )
        }
        if (nextActiveId.isEmpty() && (current.global.tunEnabled || current.global.proxyEnabled)) {
            // Active node cleared: stop services so UI and runtime stay consistent.
            applyServiceFlags()
        }
    }

    // ---- Routing policy (需求二/三) ----

    fun setRouteMode(mode: String) {
        val valid = setOf("dest-whitelist", "dest-blacklist", "app-whitelist", "app-blacklist")
        if (mode !in valid) return
        write { repository.setRouteMode(mode) }
    }

    fun setDomainResolution(value: String) {
        if (value !in setOf("none", "resolve")) return
        write { persistDomainResolution(value) }
    }

    fun setAppWhitelist(packages: Set<String>) {
        write { repository.setAppWhitelist(packages) }
    }

    fun setAppBlacklist(packages: Set<String>) {
        write { repository.setAppBlacklist(packages) }
    }

    /**
     * Batch-save the whole route policy page in one go. All domain writes are
     * executed sequentially in one coroutine so Back/Cancel still discards the
     * staged state and a partial write never reaches the UI.
     */
    fun saveRoutePolicy(
        mode: String,
        domainResolution: String,
        whitelist: Set<String>,
        blacklist: Set<String>,
        routeAds: Boolean,
    ) {
        if (mode !in setOf("dest-whitelist", "dest-blacklist", "app-whitelist", "app-blacklist")) return
        if (domainResolution !in setOf("none", "resolve")) return
        val current = _config.value
        val nextGlobal = current.global.copy(routeAds = routeAds)
        write {
            runWrites(
                { repository.setRouteMode(mode) },
                { persistDomainResolution(domainResolution) },
                { repository.setAppWhitelist(whitelist) },
                { repository.setAppBlacklist(blacklist) },
                { repository.updateGlobal { nextGlobal } },
            )
        }
        applyServiceFlags(nextGlobal)
    }

    /** Speed-test all given servers serially; returns the number succeeded. */
    suspend fun testServers(servers: List<ServerConfig>): Int = withContext(Dispatchers.IO) {
        var ok = 0
        servers.forEach { if (testServer(it)) ok++ }
        ok
    }

    private fun applyServiceFlags(cfg: GlobalConfig = _config.value.global) {
        val app = getApplication<Application>()
        val action = when {
            !cfg.speedNotification && !cfg.tunEnabled && !cfg.proxyEnabled -> {
                LightPeakVpnService.ACTION_STOP
            }
            cfg.speedNotification && !cfg.tunEnabled &&
                !VpnState.connected.value && !VpnState.proxyConnected.value &&
                !cfg.proxyEnabled -> {
                // Only speed notification is on, nothing to actually run: don't start the service.
                // tunEnabled MUST be excluded: VpnState.connected only flips after the service
                // starts, so including it would deadlock "enable VPN" when speed notify is on.
                return
            }
            else -> LightPeakVpnService.ACTION_RESTART
        }
        val intent = Intent(app, LightPeakVpnService::class.java).apply { this.action = action }
        // ACTION_STOP never calls startForeground(), so it must not be sent via
        // startForegroundService(): Android 8+ kills the process when a
        // foreground service fails to call startForeground() within 5s.
        val needsForeground = action != LightPeakVpnService.ACTION_STOP
        if (needsForeground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            app.startForegroundService(intent)
        } else {
            app.startService(intent)
        }
    }

    fun setVpnEnabled(enabled: Boolean) {
        updateGlobal { cfg -> cfg.copy(tunEnabled = enabled) }
    }

    fun setProxyEnabled(enabled: Boolean) {
        updateGlobal { cfg -> cfg.copy(proxyEnabled = enabled) }
    }

    fun setSpeedNotification(enabled: Boolean) {
        updateGlobal { cfg -> cfg.copy(speedNotification = enabled) }
    }

    fun setListenPort(port: String) {
        val value = port.trim().toIntOrNull()
        if (value == null || value !in 1..65535) {
            appendLog("端口必须是 1–65535 的数字")
            return
        }
        updateGlobal { cfg -> cfg.copy(listenPort = value.toString()) }
    }

    fun setAllowLan(enabled: Boolean) {
        updateGlobal { cfg -> cfg.copy(allowLan = enabled) }
    }

    // policies 已拆到独立表，必须走 replacePolicies 而不是 updateGlobal。
    fun addPolicy(policy: PolicyConfig) {
        val next = _config.value.global.policies + policy
        write { repository.replacePolicies(next) }
    }

    fun updatePolicy(index: Int, policy: PolicyConfig) {
        val next = _config.value.global.policies.mapIndexed { i, p -> if (i == index) policy else p }
        write { repository.replacePolicies(next) }
    }

    fun removePolicy(index: Int) {
        val next = _config.value.global.policies.filterIndexed { i, _ -> i != index }
        write { repository.replacePolicies(next) }
    }

    fun addServer(server: ServerConfig = defaultServer()) {
        val current = _config.value
        val activeId = if (current.activeId.isEmpty()) server.id else current.activeId
        write {
            runWrites(
                { repository.upsertServer(server) },
                { repository.setActive(activeId) },
            )
        }
        // A previous enable may have failed on an empty list; retry now without
        // disturbing an already running connection.
        if ((current.global.tunEnabled || current.global.proxyEnabled) &&
            !VpnState.connected.value && !VpnState.proxyConnected.value
        ) {
            applyServiceFlags()
        }
    }

    fun removeServer(id: String) {
        val current = _config.value
        val remaining = current.servers.filterNot { it.id == id }
        val nextActiveId = if (current.activeId == id) {
            remaining.firstOrNull()?.id ?: ""
        } else current.activeId
        write {
            runWrites(
                { repository.deleteServers(setOf(id)) },
                { repository.setActive(nextActiveId) },
            )
        }
    }

    /**
     * Deleting an active node needs confirmation because it also stops the
     * VPN/proxy. Returns true when removal already happened, false when the UI
     * is waiting for the user to confirm or cancel.
     */
    fun requestRemoveServer(id: String): Boolean = requestRemoveServers(setOf(id))

    fun requestRemoveServers(ids: Set<String>): Boolean {
        if (ids.isEmpty()) return true
        if (_config.value.activeId in ids) {
            pendingServerDeleteIds.value = ids
            return false
        }
        removeServers(ids)
        return true
    }

    fun confirmRemoveServers() {
        val ids = pendingServerDeleteIds.value
        if (ids.isEmpty()) return
        pendingServerDeleteIds.value = emptySet()
        val current = _config.value
        val remaining = current.servers.filterNot { it.id in ids }
        val nextActiveId = if (remaining.any { it.id == current.activeId }) {
            current.activeId
        } else {
            remaining.firstOrNull()?.id ?: ""
        }
        // The active node is gone: bring the services down before deleting it.
        val disabledGlobal = current.global.copy(tunEnabled = false, proxyEnabled = false)
        write {
            runWrites(
                { repository.updateGlobal { disabledGlobal } },
                { repository.deleteServers(ids) },
                { repository.setActive(nextActiveId) },
            )
        }
        applyServiceFlags(disabledGlobal)
    }

    fun cancelRemoveServers() {
        pendingServerDeleteIds.value = emptySet()
    }

    /** Deleting a subscription also drops its nodes, including the active one. */
    fun requestRemoveSubscription(id: String): Boolean = requestRemoveSubscriptions(setOf(id))

    fun requestRemoveSubscriptions(ids: Set<String>): Boolean {
        if (ids.isEmpty()) return true
        val active = _config.value.servers.firstOrNull { it.id == _config.value.activeId }
        if (active != null && active.subscriptionId in ids) {
            pendingSubscriptionDeleteIds.value = ids
            return false
        }
        removeSubscriptions(ids)
        return true
    }

    fun confirmRemoveSubscriptions() {
        val ids = pendingSubscriptionDeleteIds.value
        if (ids.isEmpty()) return
        pendingSubscriptionDeleteIds.value = emptySet()
        val current = _config.value
        val remaining = current.servers.filterNot { it.subscriptionId in ids }
        val nextActiveId = if (remaining.any { it.id == current.activeId }) {
            current.activeId
        } else {
            remaining.firstOrNull()?.id ?: ""
        }
        val disabledGlobal = current.global.copy(tunEnabled = false, proxyEnabled = false)
        write {
            runWrites(
                { repository.updateGlobal { disabledGlobal } },
                { repository.deleteSubscriptions(ids) },
                { repository.setActive(nextActiveId) },
            )
        }
        applyServiceFlags(disabledGlobal)
    }

    fun cancelRemoveSubscriptions() {
        pendingSubscriptionDeleteIds.value = emptySet()
    }

    fun updateServer(server: ServerConfig) {
        write { repository.upsertServer(server) }
    }

    fun setActive(id: String) {
        write { repository.setActive(id) }
        applyServiceFlags()
    }

    fun appendLog(line: String) {
        val stamp = java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"))
        logs.add("$stamp  $line")
        if (logs.size > 200) logs.removeAt(0)
    }

    fun addSubscription(name: String, url: String) {
        val sub = SubscriptionConfig(id = newId(), name = name, url = url)
        // 新增订阅默认加入可见分组，否则该分组的节点在服务器列表里看不到。
        write {
            runWrites(
                { repository.upsertSubscription(sub) },
                { repository.setVisibleGroups(_config.value.visibleGroups + sub.id) },
            )
        }
    }

    /**
     * Measure a server through a temporary in-process proxy (sun-ray style),
     * storing both latency and download speed. Serial calls only: callers
     * await each result before starting the next so servers do not compete
     * for bandwidth.
     */
    suspend fun testServer(server: ServerConfig): Boolean = withContext(Dispatchers.IO) {
        withContext(Dispatchers.Main) {
            _testStates.value = _testStates.value + (server.id to ServerTestState(running = true))
        }
        val result = runCatching {
            val json = jsonFull.encodeToString(server)
            val raw = Gobridge.testServerThroughProxy(json)
            Json.decodeFromString<SpeedResult>(raw)
        }
        if (result.isSuccess) {
            val r = result.getOrThrow()
            // 结果表写入在 IO 完成，UI 状态与日志回到 Main（Result.onSuccess 的 lambda 非 suspend）。
            val writeResult = repository.updateResults(
                mapOf(
                    server.id to ServerResult(
                        latencyMs = r.latencyMs,
                        speedBps = r.speedBps,
                        testedAt = System.currentTimeMillis(),
                    ),
                ),
            )
            withContext(Dispatchers.Main) {
                handleWriteResult(writeResult)
                _testStates.value = _testStates.value + (server.id to ServerTestState())
                appendLog("节点「${server.name}」测速：${r.latencyMs} ms · ${formatSpeed(r.speedBps)}")
            }
        } else {
            withContext(Dispatchers.Main) {
                val msg = result.exceptionOrNull()?.message?.take(80) ?: "未知错误"
                _testStates.value = _testStates.value + (
                    server.id to ServerTestState(failed = true, message = msg)
                )
                appendLog("节点「${server.name}」测速失败：$msg")
            }
        }
        result.isSuccess
    }

    /** Backwards-compatible wrapper retained for the per-server menu action. */
    fun testLatency(server: ServerConfig) {
        viewModelScope.launch { testServer(server) }
    }

    private fun formatSpeed(bytesPerSecond: Double): String = when {
        bytesPerSecond <= 0 -> "0 B/s"
        bytesPerSecond < 1024 -> "${bytesPerSecond.toInt()} B/s"
        bytesPerSecond < 1024 * 1024 -> "%.1f KB/s".format(bytesPerSecond / 1024)
        else -> "%.1f MB/s".format(bytesPerSecond / 1024 / 1024)
    }

    /** 3-second integer-average speed window, mirroring the VPN notification. */
    private class SpeedWindow(private val size: Int = 3) {
        private val samples = mutableListOf<Long>()
        private var last: Long? = null

        fun add(total: Long): Long {
            val previous = last
            last = total
            if (previous == null) return 0
            samples.add((total - previous).coerceAtLeast(0))
            if (samples.size > size) samples.removeAt(0)
            return samples.sum() / samples.size
        }

        fun reset() {
            samples.clear()
            last = null
        }
    }

    /** 导出逻辑已抽到纯 JVM 的 [ShareFormatter]，这里只做委托，签名与文本逐字不变。 */
    fun shareServer(server: ServerConfig): String {
        val link = ShareFormatter.shareServer(server)
        if (link.isEmpty()) appendLog("生成分享链接失败：未知错误")
        return link
    }

    fun refreshAllSubscriptions() {
        _config.value.subscriptions.forEach { updateSubscription(it.id) }
    }

    /** 移除订阅并清除它导入的节点，避免留下孤儿配置。 */
    fun removeSubscription(id: String) {
        val current = _config.value
        val remaining = current.servers.filterNot { it.subscriptionId == id }
        val nextActiveId = if (remaining.any { it.id == current.activeId }) {
            current.activeId
        } else {
            remaining.firstOrNull()?.id ?: ""
        }
        write {
            runWrites(
                { repository.deleteSubscriptions(setOf(id)) },
                { repository.setActive(nextActiveId) },
            )
        }
    }

    /** 批量删除节点：若激活节点被删除，按 normalize 规则改指向剩余首个节点。 */
    fun removeServers(ids: Set<String>) {
        if (ids.isEmpty()) return
        val current = _config.value
        val remaining = current.servers.filterNot { it.id in ids }
        val nextActiveId = if (remaining.any { it.id == current.activeId }) {
            current.activeId
        } else {
            remaining.firstOrNull()?.id ?: ""
        }
        write {
            runWrites(
                { repository.deleteServers(ids) },
                { repository.setActive(nextActiveId) },
            )
        }
    }

    /** 批量删除订阅，同时清除这些订阅导入的节点。 */
    fun removeSubscriptions(ids: Set<String>) {
        if (ids.isEmpty()) return
        val current = _config.value
        val remaining = current.servers.filterNot { it.subscriptionId in ids }
        val nextActiveId = if (remaining.any { it.id == current.activeId }) {
            current.activeId
        } else {
            remaining.firstOrNull()?.id ?: ""
        }
        write {
            runWrites(
                { repository.deleteSubscriptions(ids) },
                { repository.setActive(nextActiveId) },
            )
        }
    }

    /** 批量删除策略：按索引倒序删除，避免前面的删除导致后面的索引漂移。 */
    fun removePolicies(indices: Set<Int>) {
        if (indices.isEmpty()) return
        val next = _config.value.global.policies.filterIndexed { i, _ -> i !in indices }
        write { repository.replacePolicies(next) }
    }

    /** 批量生成分享链接，逐行拼接为可复制文本。坏节点仍占一行。 */
    fun shareServers(servers: List<ServerConfig>): String =
        servers.joinToString("\n") { shareServer(it) }

    /** 编辑订阅名称与地址。 */
    fun updateSubscriptionInfo(id: String, name: String, url: String) {
        val sub = _config.value.subscriptions.firstOrNull { it.id == id } ?: return
        write {
            repository.upsertSubscription(
                sub.copy(
                    name = name,
                    url = url,
                    updatedAt = 0,
                    serverCount = 0,
                    lastError = "",
                ),
            )
        }
    }

    /** Refresh one subscription; parsing happens on the IO thread. */
    fun updateSubscription(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val sub = _config.value.subscriptions.firstOrNull { it.id == id } ?: return@launch
            val parser = Json { ignoreUnknownKeys = true }
            val incoming: List<ServerConfig>
            try {
                val current = _config.value
                val previous = current.servers.filter { it.subscriptionId == sub.id }
                incoming = parser.decodeFromString<List<ServerConfig>>(
                    Gobridge.fetchSubscription(sub.url, sub.name),
                ).map { node ->
                    val key = "${node.protocol}|${node.address}|${node.port}"
                    val existing = previous.firstOrNull {
                        "${it.protocol}|${it.address}|${it.port}" == key
                    }
                    node.copy(
                        id = existing?.id?.takeIf { it.isNotBlank() }
                            ?: node.id.takeIf { it.isNotBlank() }
                            ?: newId(),
                        subscriptionId = sub.id,
                    )
                }
            } catch (e: Exception) {
                val safeUrl = sanitizeUrl(sub.url)
                val message = "订阅「${sub.name}」更新失败（$safeUrl）"
                withContext(Dispatchers.Main) {
                    // 订阅可能已在拉取期间被删除：用当前快照确认，避免写回孤儿数据。
                    val current = _config.value
                    val failed = current.subscriptions.firstOrNull { it.id == id }
                    if (failed != null) {
                        handleWriteResult(repository.upsertSubscription(failed.copy(lastError = message)))
                        appendLog("订阅更新失败：$message")
                    }
                }
                return@launch
            }
            withContext(Dispatchers.Main) {
                val current = _config.value
                // 拉取期间用户可能已删除该订阅；此时丢弃结果，避免节点复活。
                if (current.subscriptions.none { it.id == id }) {
                    appendLog("订阅「${sub.name}」已删除，放弃更新结果")
                    return@withContext
                }
                val oldIds = current.servers.filter { it.subscriptionId == id }.map { it.id }.toSet()
                val newServers = current.servers.filterNot { it.subscriptionId == id } + incoming
                val activeId = if (newServers.any { it.id == current.activeId }) {
                    current.activeId
                } else {
                    // Fresh install / never picked one: first imported node wins.
                    newServers.firstOrNull()?.id ?: ""
                }
                val updatedSub = current.subscriptions.first { it.id == id }.copy(
                    updatedAt = System.currentTimeMillis() / 1000,
                    serverCount = incoming.size,
                    lastError = "",
                )
                val actions = mutableListOf<suspend () -> Result<Unit>>()
                actions.add { repository.deleteServers(oldIds) }
                incoming.forEach { node -> actions.add { repository.upsertServer(node) } }
                actions.add { repository.upsertSubscription(updatedSub) }
                actions.add { repository.setActive(activeId) }
                handleWriteResult(runWrites(actions))
                // Retry an enable that previously failed on an empty list,
                // without disturbing a connection that is already up.
                if ((current.global.tunEnabled || current.global.proxyEnabled) &&
                    !VpnState.connected.value && !VpnState.proxyConnected.value
                ) {
                    applyServiceFlags()
                }
                appendLog("订阅「${sub.name}」更新 ${incoming.size} 个节点")
            }
        }
    }

    /** 只保留 scheme://host，去掉 userinfo、query 与 fragment。 */
    private fun sanitizeUrl(url: String): String = try {
        val uri = java.net.URI(url)
        val scheme = uri.scheme
        val host = uri.host
        if (scheme != null && host != null) "$scheme://$host" else "(无效订阅地址)"
    } catch (e: Exception) {
        "(无效订阅地址)"
    }

    fun clearLogs() {
        logs.clear()
    }
}
