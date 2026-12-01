package com.lightpak.app.data

import android.content.Context
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Persists the app config in app-private storage. Never touches user-visible
 * paths; the desktop ~/sunray.json rule does not apply on Android.
 */
class ConfigRepository(private val context: Context) {
    private val file = File(context.filesDir, "lightpak.json")
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    var lastError: String? = null
        private set

    fun load(): AppConfig {
        lastError = null
        if (!file.exists()) return defaultConfig()
        val loaded = try {
            json.decodeFromString<AppConfig>(file.readText())
        } catch (e: SerializationException) {
            // Never overwrite a file we could not parse. Let the UI explain.
            lastError = "配置解析失败，原文件已保留：${e.message}"
            return defaultConfig()
        } catch (e: Exception) {
            lastError = "配置读取失败，原文件已保留：${e.message}"
            return defaultConfig()
        }
        return normalize(loaded)
    }

    /** 旧版本首次启动留下的空白 VLESS 节点无法启动内核，迁移成直连节点。 */
    private fun normalize(config: AppConfig): AppConfig {
        val servers = config.servers.map { server ->
            if (server.address.isBlank() && server.protocol != "freedom") {
                server.copy(
                    name = server.name.ifBlank { "直连" },
                    protocol = "freedom",
                    port = "443",
                )
            } else {
                server
            }
        }
        val activeId = if (servers.any { it.id == config.activeId }) {
            config.activeId
        } else {
            servers.firstOrNull()?.id ?: ""
        }
        return config.copy(servers = servers, activeId = activeId)
    }

    fun save(config: AppConfig): Boolean {
        return try {
            val tmp = File(context.filesDir, "lightpak.json.tmp")
            tmp.writeText(json.encodeToString(config))
            val ok = tmp.renameTo(file)
            if (!ok) {
                lastError = "配置保存失败：无法替换原文件"
            } else {
                lastError = null
            }
            ok
        } catch (e: Exception) {
            lastError = "配置保存失败：${e.message}"
            false
        }
    }

    private fun defaultConfig(): AppConfig {
        val server = defaultServer()
        return AppConfig(servers = listOf(server), activeId = server.id)
    }
}
