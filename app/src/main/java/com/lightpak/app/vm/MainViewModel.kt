package com.lightpak.app.vm

import android.app.Application
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import com.lightpak.app.data.AppConfig
import com.lightpak.app.data.ConfigRepository
import com.lightpak.app.data.GlobalConfig
import com.lightpak.app.data.ServerConfig
import com.lightpak.app.data.defaultServer
import kotlinx.coroutines.flow.MutableStateFlow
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

    fun updateGlobal(block: (GlobalConfig) -> GlobalConfig) {
        val next = _config.value.copy(global = block(_config.value.global))
        _config.value = next
        repository.save(next)
    }

    fun addServer() {
        val server = defaultServer()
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

    fun toggleVpn() {
        vpnConnected.value = !vpnConnected.value
        appendLog(if (vpnConnected.value) "VPN 已连接" else "VPN 已断开")
    }

    fun clearLogs() {
        logs.clear()
    }
}
