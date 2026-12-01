package com.lightpak.app.vm

import android.app.Application
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lightpak.app.data.AppConfig
import com.lightpak.app.data.ConfigRepository
import com.lightpak.app.data.GlobalConfig
import com.lightpak.app.data.PolicyConfig
import com.lightpak.app.data.ServerConfig
import com.lightpak.app.data.defaultServer
import com.lightpak.app.data.newId
import com.lightpak.app.data.SubscriptionConfig
import com.lightpak.app.vpn.VpnState
import com.lightpak.app.vpn.XrayController
import gobridge.Gobridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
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
    val configError = mutableStateOf(repository.lastError)

    init {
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

    fun updateGlobal(block: (GlobalConfig) -> GlobalConfig) {
        val next = _config.value.copy(global = block(_config.value.global))
        _config.value = next
        repository.save(next)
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
        val next = _config.value.copy(servers = _config.value.servers + server)
        _config.value = next
        repository.save(next)
    }

    fun removeServer(id: String) {
        val next = _config.value.copy(
            servers = _config.value.servers.filterNot { it.id == id },
            activeId = if (_config.value.activeId == id) "" else _config.value.activeId,
        )
        _config.value = next
        repository.save(next)
    }

    fun updateServer(server: ServerConfig) {
        val next = _config.value.copy(
            servers = _config.value.servers.map { if (it.id == server.id) server else it },
        )
        _config.value = next
        repository.save(next)
    }

    fun setActive(id: String) {
        val next = _config.value.copy(activeId = id)
        _config.value = next
        repository.save(next)
    }

    fun appendLog(line: String) {
        logs.add(line)
        if (logs.size > 200) logs.removeAt(0)
    }

    /** Import a pasted subscription body or a single share link. */
    fun importText(text: String): Int {
        val parser = Json { ignoreUnknownKeys = true }
        val imported = try {
            parser.decodeFromString<List<ServerConfig>>(Gobridge.parseSubscription(text))
        } catch (_: Exception) {
            listOf(parser.decodeFromString<ServerConfig>(Gobridge.parseShareLink(text.trim())))
        }
        val next = _config.value.copy(servers = _config.value.servers + imported)
        _config.value = next
        repository.save(next)
        appendLog("导入 ${imported.size} 个节点")
        return imported.size
    }

    fun addSubscription(name: String, url: String) {
        val sub = SubscriptionConfig(id = newId(), name = name, url = url)
        val next = _config.value.copy(subscriptions = _config.value.subscriptions + sub)
        _config.value = next
        repository.save(next)
    }

    /** Refresh one subscription; parsing happens on the IO thread. */
    fun updateSubscription(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val sub = _config.value.subscriptions.firstOrNull { it.id == id } ?: return@launch
            try {
                val parser = Json { ignoreUnknownKeys = true }
                val incoming = parser.decodeFromString<List<ServerConfig>>(
                    Gobridge.fetchSubscription(sub.url, sub.name),
                ).map { it.copy(subscriptionId = sub.id) }
                val kept = _config.value.servers.filterNot { it.subscriptionId == sub.id }
                val next = _config.value.copy(
                    servers = kept + incoming,
                    subscriptions = _config.value.subscriptions.map {
                        if (it.id == id) it.copy(updatedAt = System.currentTimeMillis(), serverCount = incoming.size, lastError = "")
                        else it
                    },
                )
                withContext(Dispatchers.Main) {
                    _config.value = next
                    repository.save(next)
                    appendLog("订阅「${sub.name}」更新 ${incoming.size} 个节点")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { appendLog("订阅更新失败：${e.message}") }
            }
        }
    }

    fun clearLogs() {
        logs.clear()
    }
}
