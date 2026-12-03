package com.lightpeak.app.data.entity

import com.lightpeak.app.data.newId
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** 全局单行表（id 恒为 1）。policies / dnsProviders 拆到独立表。 */
@Entity(tableName = "global_config")
data class GlobalConfigEntity(
    @PrimaryKey val id: Int = 1,
    val listenPort: String = "10808",
    val allowLan: Boolean = false,
    val logLevel: String = "info",
    val proxyMode: String = "manual",
    val autoStart: Boolean = false,
    val envProxy: Boolean = false,
    val softRender: Boolean = true,
    val touchBar: Boolean = true,
    val routeCn: Boolean = true,
    val routeAds: Boolean = false,
    val domainStrategy: String = "asis",
    val dnsPreset: String = "system",
    val dnsCustom: String = "",
    val dnsProviderId: String = "",
    val tunEnabled: Boolean = true,
    val tunName: String = "",
    val tunMtu: Double = 1500.0,
    val tunGateway: String = "172.19.0.1/30",
    val proxyEnabled: Boolean = false,
    val speedNotification: Boolean = false,
    // AppConfig 顶层字段落在同一行，Repository 显式写方法只 UPDATE 对应列。
    val activeId: String = "",
    val routeMode: String = "dest-whitelist",
    val domainResolution: String = "none",
    val appWhitelist: List<String> = emptyList(),
    val appBlacklist: List<String> = emptyList(),
    // 与 visible_groups 表冗余：Repository 以 visible_groups 表为准，此列不写入。
    val visibleGroups: List<String> = emptyList(),
)

@Entity(tableName = "subscriptions")
data class SubscriptionEntity(
    @PrimaryKey val id: String,
    val name: String = "",
    val url: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val serverCount: Int = 0,
    val lastError: String = "",
)

/**
 * 与 ServerConfig / Go JSON 标签一一对应。
 * subscriptionId 为 null 表示未分组（领域模型里是空字符串，由 Adapter 映射）；
 * 外键级联保证删除订阅时其服务器及测速结果一并删除。
 */
@Entity(
    tableName = "servers",
    foreignKeys = [
        ForeignKey(
            entity = SubscriptionEntity::class,
            parentColumns = ["id"],
            childColumns = ["subscriptionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("subscriptionId")],
)
data class ServerEntity(
    @PrimaryKey val id: String,
    val subscriptionId: String? = null,
    val name: String = "",
    val protocol: String = "vless",
    val address: String = "",
    val port: String = "443",
    val secret: String = "",
    val method: String = "aes-256-gcm",
    val user: String = "",
    val pass: String = "",
    val peerKey: String = "",
    val flow: String = "",
    val vlessEncrypt: String = "none",
    val vmessSecurity: String = "auto",
    val vmessAlterId: String = "0",
    val freedomDomainStrategy: String = "",
    val inboundTag: String = "",
    val wgPreSharedKey: String = "",
    val wgKeepAlive: String = "",
    val wgMtu: String = "",
    val wgLocalAddr: String = "",
    val remoteDns: String = "",
    val network: String = "tcp",
    val path: String = "",
    val host: String = "",
    val service: String = "",
    val security: String = "none",
    val sni: String = "",
    val alpn: String = "",
    val fingerprint: String = "chrome",
    val allowInsecure: Boolean = false,
    val publicKey: String = "",
    val shortId: String = "",
    val spiderX: String = "/",
)

/** position 保序，Adapter 读取/写入均按 position 排序。 */
@Entity(tableName = "policies")
data class PolicyEntity(
    @PrimaryKey val id: String = newId(),
    val position: Int = 0,
    val type: String = "domain",
    val value: String = "",
    val action: String = "direct",
)

/** 高频更新独立表，避免写放大；服务器删除时级联清理。 */
@Entity(
    tableName = "server_results",
    foreignKeys = [
        ForeignKey(
            entity = ServerEntity::class,
            parentColumns = ["id"],
            childColumns = ["serverId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("serverId")],
)
data class ServerResultEntity(
    @PrimaryKey val serverId: String,
    val latencyMs: Int = 0,
    val speedBps: Double = 0.0,
    val testedAt: Long = 0,
)

/** 只存被勾选分组；UNGROUPED 由 Repository 读取时强制注入。 */
@Entity(tableName = "visible_groups")
data class VisibleGroupEntity(
    @PrimaryKey val groupId: String,
)

@Entity(tableName = "dns_providers")
data class DnsProviderEntity(
    @PrimaryKey val id: String,
    val position: Int = 0,
    val name: String = "",
    val type: String = "normal",
    val addresses: List<String> = emptyList(),
)
