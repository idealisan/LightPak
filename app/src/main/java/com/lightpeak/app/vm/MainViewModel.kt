package com.lightpeak.app.vm

import android.app.Application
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
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = ConfigRepository(app)

    private val _config = MutableStateFlow(repository.load())
    val config: StateFlow<AppConfig> = _config.asStateFlow()

    val selectedTab = mutableStateOf(0)
    val vpnConnected = mutableStateOf(false)
    val upBytes = mutableStateOf(0L)
    val downBytes = mutableStateOf(0L)
    val logs = mutableStateListOf<String>()
    val configError = mutableStateOf<String?>(null)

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
                    VpnState.uplink.value = XrayController.uplink()
                    VpnState.downlink.value = XrayController.downlink()
                }
                delay(1000)
            }
        }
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

    private fun applyServiceFlags() {
        val app = getApplication<Application>()
        val cfg = _config.value.global
        val action = when {
            !cfg.speedNotification && !cfg.tunEnabled && !cfg.proxyEnabled -> {
                LightPeakVpnService.ACTION_STOP
            }
            cfg.speedNotification && !VpnState.connected.value &&
                !VpnState.proxyConnected.value && !cfg.proxyEnabled -> {
                // 只有连接或端口代理开启时速度通知才有意义，不单独启动服务。
                return
            }
            else -> LightPeakVpnService.ACTION_RESTART
        }
        val intent = Intent(app, LightPeakVpnService::class.java).apply { this.action = action }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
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
        saveConfig(_config.value.copy(servers = _config.value.servers + server))
    }

    fun removeServer(id: String) {
        saveConfig(
            _config.value.copy(
                servers = _config.value.servers.filterNot { it.id == id },
                activeId = if (_config.value.activeId == id) "" else _config.value.activeId,
            ),
        )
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

    /** 移除订阅并清除它导入的节点，避免留下孤儿配置。 */
    fun testLatency(server: ServerConfig) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching { Gobridge.testServerLatency(server.address, server.port) }
            withContext(Dispatchers.Main) {
                result.onSuccess { ms ->
                    saveConfig(
                        _config.value.copy(
                            results = _config.value.results + (server.id to ServerResult(latencyMs = ms.toInt())),
                        ),
                    )
                }
                appendLog(
                    result.fold(
                        onSuccess = { "节点「${server.name}」TCP 延迟 ${it} ms" },
                        onFailure = { "延迟测试失败：${it.message}" },
                    ),
                )
            }
        }
    }

    fun shareServer(server: ServerConfig): String = try {
        Gobridge.shareLink(Json.encodeToString(server))
    } catch (e: Exception) {
        appendLog("生成分享链接失败：${e.message?.take(120) ?: "未知错误"}")
        ""
    }

    fun refreshAllSubscriptions() {
        _config.value.subscriptions.forEach { updateSubscription(it.id) }
    }

    fun removeSubscription(id: String) {
        val current = _config.value
        saveConfig(
            current.copy(
                subscriptions = current.subscriptions.filterNot { it.id == id },
                servers = current.servers.filterNot { it.subscriptionId == id },
            ),
        )
    }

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
                    // 错误写回订阅本身，UI 可见；用当前快照合并，避免覆盖并发修改。
                    val current = _config.value
                    saveConfig(
                        current.copy(
                            subscriptions = current.subscriptions.map {
                                if (it.id == id) it.copy(lastError = message) else it
                            },
                        ),
                    )
                    appendLog("订阅更新失败：$message")
                }
                return@launch
            }
            withContext(Dispatchers.Main) {
                val current = _config.value
                val kept = current.servers.filterNot { it.subscriptionId == id }
                saveConfig(
                    current.copy(
                        servers = kept + incoming,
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
