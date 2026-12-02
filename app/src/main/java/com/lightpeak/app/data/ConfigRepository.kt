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
        // sun-ray(Go) 把 nil slice 序列化成 null（例如没有节点时 "servers": null）。
        // 不开启此开关会让整份 sunray.json 解析失败，进而永久阻塞保存。
        coerceInputValues = true
        prettyPrint = true
        encodeDefaults = true
    }

    @Volatile
    var lastError: String? = null
        private set

    /** 解析或读取失败时置位：此后任何 save() 都必须拒绝写盘，避免覆盖原文件。 */
    private var persistBlocked = false

    @Synchronized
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

    /**
     * 兼容旧版本与外部导入的配置：
     * - 空白 VLESS 节点迁移成直连节点，否则内核无法启动；
     * - 缺失/重复的 id 补全，否则按 id 的增删改会互相覆盖；
     * - activeId 必须指向存在的节点；
     * - visibleGroups 强制包含 UNGROUPED_GROUP，并剔除已不存在的订阅分组 id；
     * - routeMode / domainResolution 非法值回退到默认值；
     * - domainResolution 同步到 global.domainStrategy，供未改动的 gobridge 使用。
     */
    private fun normalize(config: AppConfig): AppConfig {
        // 与 gobridge/protocols.go 中 needsAddr=true 的协议保持一致：
        // blackhole/dns/loopback/freedom 本来就允许地址为空，不能被误改成直连。
        val addressRequired = setOf(
            "vless", "vmess", "trojan", "shadowsocks", "socks", "http",
            "wireguard", "hysteria", "masque",
        )
        val usedServerIds = HashSet<String>()
        val servers = config.servers.map { server ->
            val migrated = if (server.address.isBlank() && server.protocol in addressRequired) {
                server.copy(
                    name = server.name.ifBlank { "直连" },
                    protocol = "freedom",
                    port = "443",
                )
            } else {
                server
            }
            val id = uniqueId(migrated.id, usedServerIds)
            migrated.copy(id = id)
        }
        val usedSubscriptionIds = HashSet<String>()
        val subscriptions = config.subscriptions.map { sub ->
            sub.copy(id = uniqueId(sub.id, usedSubscriptionIds))
        }
        val activeId = if (servers.any { it.id == config.activeId }) {
            config.activeId
        } else {
            servers.firstOrNull()?.id ?: ""
        }
        // 分组筛选：未分组始终可见；订阅分组 id 以 normalize 后的订阅列表为准，
        // 避免外部导入或订阅删除后残留失效 id。
        val subscriptionIds = subscriptions.map { it.id }.toSet()
        val visibleGroups = config.visibleGroups
            .filter { it == UNGROUPED_GROUP || it in subscriptionIds }
            .toSet() + UNGROUPED_GROUP
        val routeMode = if (config.routeMode in VALID_ROUTE_MODES) {
            config.routeMode
        } else {
            DEFAULT_ROUTE_MODE
        }
        val domainResolution = if (config.domainResolution in VALID_DOMAIN_RESOLUTIONS) {
            config.domainResolution
        } else {
            DEFAULT_DOMAIN_RESOLUTION
        }
        // 新 UI 用 domainResolution（不做解析 / 尝试解析为 IP），gobridge 仍读
        // global.domainStrategy（asis / IPIfNonMatch）。在 Kotlin 侧同步，避免改
        // 预构建 AAR；domainResolution 是唯一来源，非法值已回退为 none。
        val global = config.global.copy(
            domainStrategy = if (domainResolution == "resolve") "ipifnonmatch" else "asis",
        )
        return config.copy(
            global = global,
            servers = servers,
            subscriptions = subscriptions,
            activeId = activeId,
            visibleGroups = visibleGroups,
            routeMode = routeMode,
            domainResolution = domainResolution,
        )
    }

    companion object {
        private const val DEFAULT_ROUTE_MODE = "dest-whitelist"
        private const val DEFAULT_DOMAIN_RESOLUTION = "none"
        private val VALID_ROUTE_MODES = setOf(
            "dest-whitelist", "dest-blacklist", "app-whitelist", "app-blacklist",
        )
        private val VALID_DOMAIN_RESOLUTIONS = setOf("none", "resolve")
    }

    /** 空 id 或重复 id 都换成新的，保证列表内 id 唯一。 */
    private fun uniqueId(candidate: String, used: MutableSet<String>): String {
        val trimmed = candidate.trim()
        if (trimmed.isNotEmpty() && used.add(trimmed)) return trimmed
        while (true) {
            val fresh = newId()
            if (used.add(fresh)) return fresh
        }
    }

    @Synchronized
    fun save(config: AppConfig): Boolean {
        if (persistBlocked) {
            // 原文件不可解析；lastError 已由 load() 填好，绝不覆盖用户数据。
            return false
        }
        // 先读原文件并合并出完整内容。读/合并失败一律置位并拒绝写盘，
        // 防止把无法解析（可能含未知字段）的原文件覆盖掉。
        val original = try {
            if (file.exists()) file.readText() else null
        } catch (e: Exception) {
            persistBlocked = true
            lastError = "配置读取失败，原文件已保留：${e.message}"
            return false
        }
        val updated = try {
            json.encodeToString(config)
        } catch (e: Exception) {
            lastError = "配置序列化失败：${e.message}"
            return false
        }
        val content = try {
            if (original != null) mergePreservingUnknown(original, updated) else updated
        } catch (e: Exception) {
            persistBlocked = true
            lastError = "配置合并失败，原文件已保留：${e.message}"
            return false
        }
        // 独立临时文件，避免并发保存争用同一个 .tmp；renameTo 在 Android 上是原子替换。
        return try {
            val tmp = File.createTempFile("lightpeak-", ".tmp", context.filesDir)
            tmp.writeText(content)
            val ok = tmp.renameTo(file)
            if (ok) {
                lastError = null
            } else {
                tmp.delete()
                lastError = "配置保存失败：无法替换原文件"
            }
            ok
        } catch (e: Exception) {
            lastError = "配置保存失败：${e.message}"
            false
        }
    }

    private fun mergePreservingUnknown(original: String, updated: String): String {
        val base = json.parseToJsonElement(original) as? JsonObject
            ?: throw SerializationException("原配置不是 JSON 对象")
        val patch = json.parseToJsonElement(updated) as? JsonObject
            ?: throw SerializationException("新配置不是 JSON 对象")
        fun merge(b: JsonObject, p: JsonObject): JsonObject = JsonObject(buildMap {
            putAll(b)
            p.forEach { (key, value) ->
                val old = b[key]
                // results 是以节点 id 为键的 Map，必须整体替换；深合并会让已删除节点的
                // 测试结果一直残留在文件里。其它对象（尤其 global）深合并以保留未知字段。
                val merged = if (key != "results" && old is JsonObject && value is JsonObject) {
                    merge(old, value)
                } else {
                    value
                }
                put(key, merged)
            }
        })
        return json.encodeToString(merge(base, patch))
    }

    /** Fresh installs start completely empty; the first added node becomes active. */
    private fun defaultConfig(): AppConfig = AppConfig()
}
