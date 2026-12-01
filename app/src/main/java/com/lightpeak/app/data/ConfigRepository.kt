package com.lightpeak.app.data

import android.content.Context
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Persists the app config in app-private storage. Never touches user-visible
 * paths; the desktop ~/sunray.json rule does not apply on Android.
 */
class ConfigRepository(private val context: Context) {
    private val file = File(context.filesDir, "lightpeak.json")
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    var lastError: String? = null
        private set

    /** 解析或读取失败时置位：此后任何 save() 都必须拒绝写盘，避免覆盖原文件。 */
    private var persistBlocked = false

    fun load(): AppConfig {
        lastError = null
        persistBlocked = false
        if (!file.exists()) return defaultConfig()
        val loaded = try {
            json.decodeFromString<AppConfig>(file.readText())
        } catch (e: SerializationException) {
            persistBlocked = true
            lastError = "配置解析失败，原文件已保留：${e.message}"
            return defaultConfig()
        } catch (e: Exception) {
            persistBlocked = true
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
        if (persistBlocked) {
            // 原文件不可解析；lastError 已由 load() 填好，绝不覆盖用户数据。
            return false
        }
        return try {
            val tmp = File(context.filesDir, "lightpeak.json.tmp")
            val updated = json.encodeToString(config)
            val content = if (file.exists()) mergePreservingUnknown(file.readText(), updated) else updated
            tmp.writeText(content)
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

    private fun mergePreservingUnknown(original: String, updated: String): String {
        val base = json.parseToJsonElement(original) as? JsonObject ?: return updated
        val patch = json.parseToJsonElement(updated) as? JsonObject ?: return updated
        fun merge(b: JsonObject, p: JsonObject): JsonObject = JsonObject(buildMap {
            putAll(b)
            p.forEach { (key, value) ->
                val old = b[key]
                put(key, if (old is JsonObject && value is JsonObject) merge(old, value) else value)
            }
        })
        return json.encodeToString(merge(base, patch))
    }

    private fun defaultConfig(): AppConfig {
        val server = defaultServer()
        return AppConfig(servers = listOf(server), activeId = server.id)
    }
}
