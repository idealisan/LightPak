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
import com.lightpeak.app.data.GlobalConfig
import com.lightpeak.app.data.PolicyConfig
import com.lightpeak.app.data.ServerConfig
import com.lightpeak.app.data.ServerResult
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

    private val _config = MutableStateFlow(repository.load())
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
        // 构造时 load() 已执行，把可能的解析/读取错误交给 UI。
        configError.value = repository.lastError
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
        restoreServiceState()
    }

    /**
     * Cold start: bring the foreground service back in line with the persisted
     * switches. Android kills it when the process is force-stopped or the device
     * reboots (START_NOT_STICKY), so the saved config alone is not enough —
     * without this the UI shows VPN/proxy as "on" while nothing is running.
     */
    private fun restoreServiceState() {
        val cfg = _config.value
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
        applyServiceFlags()
    }

    /** 统一落盘入口：更新内存状态、检查返回值，并让 configError 反映最后一次结果。 */
    private fun saveConfig(next: AppConfig) {
        _config.value = next
        val ok = repository.save(next)
        configError.value = repository.lastError
        if (!ok) {
            appendLog(repository.lastError ?: "配置保存失败")
        }
    }

    fun updateGlobal(block: (GlobalConfig) -> GlobalConfig) {
        saveConfig(_config.value.copy(global = block(_config.value.global)))
        applyServiceFlags()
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
    fun setGroupFilter(groups: Set<String>, order: List<String>) {
        val current = _config.value
        val subIds = current.subscriptions.map { it.id }
        val nextVisible = (groups + UNGROUPED_GROUP).intersect(subIds.toSet() + UNGROUPED_GROUP)
        val nextOrder = orderSubscriptionIds(current.subscriptions, order)
        val active = current.servers.firstOrNull { it.id == current.activeId }
        val activeGroup = active?.subscriptionId?.ifBlank { UNGROUPED_GROUP }
        val nextActiveId = if (activeGroup != null && activeGroup in nextVisible) current.activeId else ""
        saveConfig(
            current.copy(
                visibleGroups = nextVisible,
                groupOrder = nextOrder,
                activeId = nextActiveId,
            ),
        )
        if (nextActiveId.isEmpty() && (current.global.tunEnabled || current.global.proxyEnabled)) {
            // Active node cleared: stop services so UI and runtime stay consistent.
            applyServiceFlags()
        }
    }

    companion object {
        /**
         * Display order for subscription groups. Persisted ids come first,
         * then any subscription missing from the saved order (e.g. a newly
         * added one) in its config order. UNGROUPED is deliberately excluded:
         * it is always rendered first by both the filter and server pages.
         */
        fun orderSubscriptionIds(
            subscriptions: List<SubscriptionConfig>,
            order: List<String>,
        ): List<String> {
            val ids = subscriptions.map { it.id }
            return order.filter { it in ids }.distinct() + ids.filterNot { it in order }
        }
    }

    // ---- Routing policy (需求二/三) ----

    fun setRouteMode(mode: String) {
        val valid = setOf("dest-whitelist", "dest-blacklist", "app-whitelist", "app-blacklist")
        if (mode !in valid) return
        saveConfig(_config.value.copy(routeMode = mode))
    }

    fun setDomainResolution(value: String) {
        if (value !in setOf("none", "resolve")) return
        saveConfig(_config.value.copy(domainResolution = value))
    }

    fun setAppWhitelist(packages: Set<String>) {
        saveConfig(_config.value.copy(appWhitelist = packages))
    }

    fun setAppBlacklist(packages: Set<String>) {
        saveConfig(_config.value.copy(appBlacklist = packages))
    }

    /**
     * Batch-save the whole route policy page in one disk write. The old
     * per-field setters each synchronously read/serialise/write the config on
     * the main thread; five consecutive calls made Back noticeably stutter.
     * Single setters are kept for other callers.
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
        saveConfig(
            current.copy(
                routeMode = mode,
                domainResolution = domainResolution,
                appWhitelist = whitelist,
                appBlacklist = blacklist,
                global = current.global.copy(routeAds = routeAds),
            ),
        )
        applyServiceFlags()
    }

    /** Speed-test all given servers serially; returns the number succeeded. */
    suspend fun testServers(servers: List<ServerConfig>): Int = withContext(Dispatchers.IO) {
        var ok = 0
        servers.forEach { if (testServer(it)) ok++ }
        ok
    }

    private fun applyServiceFlags() {
        val app = getApplication<Application>()
        val cfg = _config.value.global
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

    fun addPolicy(policy: PolicyConfig) {
        updateGlobal { cfg -> cfg.copy(policies = cfg.policies + policy) }
    }

    fun updatePolicy(index: Int, policy: PolicyConfig) {
        updateGlobal { cfg ->
            cfg.copy(policies = cfg.policies.mapIndexed { i, p -> if (i == index) policy else p })
        }
    }

    fun removePolicy(index: Int) {
        updateGlobal { cfg -> cfg.copy(policies = cfg.policies.filterIndexed { i, _ -> i != index }) }
    }

    fun addServer(server: ServerConfig = defaultServer()) {
        val current = _config.value
        val servers = current.servers + server
        // Never manually picked one: the first node becomes active automatically.
        val activeId = if (current.activeId.isEmpty()) server.id else current.activeId
        saveConfig(current.copy(servers = servers, activeId = activeId))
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
        saveConfig(
            current.copy(
                servers = remaining,
                activeId = if (current.activeId == id) {
                    remaining.firstOrNull()?.id ?: ""
                } else current.activeId,
            ),
        )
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
        // The active node is gone: bring the services down before deleting it.
        updateGlobal { cfg -> cfg.copy(tunEnabled = false, proxyEnabled = false) }
        removeServers(ids)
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
        updateGlobal { cfg -> cfg.copy(tunEnabled = false, proxyEnabled = false) }
        removeSubscriptions(ids)
    }

    fun cancelRemoveSubscriptions() {
        pendingSubscriptionDeleteIds.value = emptySet()
    }

    fun updateServer(server: ServerConfig) {
        saveConfig(
            _config.value.copy(
                servers = _config.value.servers.map { if (it.id == server.id) server else it },
            ),
        )
    }

    fun setActive(id: String) {
        saveConfig(_config.value.copy(activeId = id))
        applyServiceFlags()
    }

    fun appendLog(line: String) {
        val stamp = java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"))
        logs.add("$stamp  $line")
        if (logs.size > 200) logs.removeAt(0)
    }

    /** Import a pasted subscription body or a single share link. */
    fun importText(text: String): Int {
        val parser = Json { ignoreUnknownKeys = true }
        val imported = try {
            parser.decodeFromString<List<ServerConfig>>(Gobridge.parseSubscription(text))
        } catch (e: Exception) {
            try {
                listOf(parser.decodeFromString<ServerConfig>(Gobridge.parseShareLink(text.trim())))
            } catch (e2: Exception) {
                // 两种解析都失败：绝不把异常抛到 Compose 的 onClick。
                appendLog("导入失败：${e2.message ?: e.message ?: "无法识别的内容"}")
                return 0
            }
        }
        // Go 侧会补 id，Kotlin 侧兜底，避免空 id 节点落盘。
        val normalized = imported.map { if (it.id.isBlank()) it.copy(id = newId()) else it }
        saveConfig(_config.value.copy(servers = _config.value.servers + normalized))
        appendLog("导入 ${normalized.size} 个节点")
        return normalized.size
    }

    fun addSubscription(name: String, url: String) {
        val sub = SubscriptionConfig(id = newId(), name = name, url = url)
        saveConfig(_config.value.copy(subscriptions = _config.value.subscriptions + sub))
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
        withContext(Dispatchers.Main) {
            result.onSuccess { r ->
                saveConfig(
                    _config.value.copy(
                        results = _config.value.results + (
                            server.id to ServerResult(
                                latencyMs = r.latencyMs,
                                speedBps = r.speedBps,
                                testedAt = System.currentTimeMillis(),
                            )
                        ),
                    ),
                )
                _testStates.value = _testStates.value + (server.id to ServerTestState())
                appendLog("节点「${server.name}」测速：${r.latencyMs} ms · ${formatSpeed(r.speedBps)}")
            }
            result.onFailure { e ->
                val msg = e.message?.take(80) ?: "未知错误"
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

    fun shareServer(server: ServerConfig): String = try {
        Gobridge.shareLink(jsonFull.encodeToString(server))
    } catch (e: Exception) {
        appendLog("生成分享链接失败：${e.message?.take(120) ?: "未知错误"}")
        ""
    }

    fun refreshAllSubscriptions() {
        _config.value.subscriptions.forEach { updateSubscription(it.id) }
    }

    /** 移除订阅并清除它导入的节点，避免留下孤儿配置。 */
    fun removeSubscription(id: String) {
        val current = _config.value
        val remaining = current.servers.filterNot { it.subscriptionId == id }
        saveConfig(
            current.copy(
                subscriptions = current.subscriptions.filterNot { it.id == id },
                servers = remaining,
                activeId = if (remaining.any { it.id == current.activeId }) {
                    current.activeId
                } else {
                    remaining.firstOrNull()?.id ?: ""
                },
            ),
        )
    }

    /** 批量删除节点：若激活节点被删除，按 normalize 规则改指向剩余首个节点。 */
    fun removeServers(ids: Set<String>) {
        if (ids.isEmpty()) return
        val current = _config.value
        val remaining = current.servers.filterNot { it.id in ids }
        saveConfig(
            current.copy(
                servers = remaining,
                activeId = if (remaining.any { it.id == current.activeId }) {
                    current.activeId
                } else {
                    remaining.firstOrNull()?.id ?: ""
                },
            ),
        )
    }

    /** 批量删除订阅，同时清除这些订阅导入的节点。 */
    fun removeSubscriptions(ids: Set<String>) {
        if (ids.isEmpty()) return
        val current = _config.value
        val remaining = current.servers.filterNot { it.subscriptionId in ids }
        saveConfig(
            current.copy(
                subscriptions = current.subscriptions.filterNot { it.id in ids },
                servers = remaining,
                activeId = if (remaining.any { it.id == current.activeId }) {
                    current.activeId
                } else {
                    remaining.firstOrNull()?.id ?: ""
                },
            ),
        )
    }

    /** 批量删除策略：按索引倒序删除，避免前面的删除导致后面的索引漂移。 */
    fun removePolicies(indices: Set<Int>) {
        if (indices.isEmpty()) return
        val current = _config.value
        var policies = current.global.policies
        indices.sortedDescending().forEach { index ->
            policies = policies.filterIndexed { i, _ -> i != index }
        }
        saveConfig(current.copy(global = current.global.copy(policies = policies)))
    }

    /** 批量生成分享链接，逐行拼接为可复制文本。 */
    fun shareServers(servers: List<ServerConfig>): String =
        servers.joinToString("\n") { shareServer(it) }

    /** 编辑订阅名称与地址。 */
    fun updateSubscriptionInfo(id: String, name: String, url: String) {
        val current = _config.value
        saveConfig(
            current.copy(
                subscriptions = current.subscriptions.map {
                    if (it.id == id) {
                        it.copy(
                            name = name,
                            url = url,
                            updatedAt = 0,
                            serverCount = 0,
                            lastError = "",
                        )
                    } else it
                },
            ),
        )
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
                    if (current.subscriptions.any { it.id == id }) {
                        saveConfig(
                            current.copy(
                                subscriptions = current.subscriptions.map {
                                    if (it.id == id) it.copy(lastError = message) else it
                                },
                            ),
                        )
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
                val kept = current.servers.filterNot { it.subscriptionId == id }
                val newServers = kept + incoming
                val activeId = if (newServers.any { it.id == current.activeId }) {
                    current.activeId
                } else {
                    // Fresh install / never picked one: first imported node wins.
                    newServers.firstOrNull()?.id ?: ""
                }
                saveConfig(
                    current.copy(
                        servers = newServers,
                        activeId = activeId,
                        subscriptions = current.subscriptions.map {
                            if (it.id == id) {
                                it.copy(
                                    updatedAt = System.currentTimeMillis() / 1000,
                                    serverCount = incoming.size,
                                    lastError = "",
                                )
                            } else it
                        },
                    ),
                )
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
