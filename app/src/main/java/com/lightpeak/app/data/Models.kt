package com.lightpeak.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Kotlin mirror of sun-ray's appConfig. Field names intentionally match the
 * Go JSON tags so a sunray.json can be imported without a translation layer.
 */
@Serializable
data class AppConfig(
    val global: GlobalConfig = GlobalConfig(),
    val servers: List<ServerConfig> = emptyList(),
    val subscriptions: List<SubscriptionConfig> = emptyList(),
    @SerialName("activeId") val activeId: String = "",
    val results: Map<String, ServerResult> = emptyMap(),
    // Visible subscription groups; UNGROUPED is always included.
    @SerialName("visibleGroups") val visibleGroups: Set<String> = emptySet(),
    // Four-way routing mode: dest-whitelist / dest-blacklist / app-whitelist / app-blacklist.
    @SerialName("routeMode") val routeMode: String = "dest-whitelist",
    // none = 不做域名解析, resolve = 尝试解析为 IP.
    @SerialName("domainResolution") val domainResolution: String = "none",
    @SerialName("appWhitelist") val appWhitelist: Set<String> = emptySet(),
    @SerialName("appBlacklist") val appBlacklist: Set<String> = emptySet(),
    // Subscription group display order (subscription ids). UNGROUPED is always first and not stored here.
    @SerialName("groupOrder") val groupOrder: List<String> = emptyList(),
)

const val UNGROUPED_GROUP = "__ungrouped__"

@Serializable
data class GlobalConfig(
    @SerialName("listenPort") val listenPort: String = "10808",
    @SerialName("allowLAN") val allowLan: Boolean = false,
    @SerialName("logLevel") val logLevel: String = "info",
    @SerialName("proxyMode") val proxyMode: String = "manual",
    @SerialName("autoStart") val autoStart: Boolean = false,
    @SerialName("envProxy") val envProxy: Boolean = false,
    @SerialName("softRender") val softRender: Boolean = true,
    @SerialName("touchBar") val touchBar: Boolean = true,
    @SerialName("routeCN") val routeCn: Boolean = true,
    @SerialName("routeAds") val routeAds: Boolean = false,
    @SerialName("domainStrategy") val domainStrategy: String = "asis",
    @SerialName("dnsPreset") val dnsPreset: String = "system",
    @SerialName("dnsCustom") val dnsCustom: String = "",
    // Id of the active custom DNS provider; its name is shown on the route-policy DNS row.
    @SerialName("dnsProviderId") val dnsProviderId: String = "",
    // Custom DNS providers live in their own config section. Selecting one syncs its
    // addresses into dnsCustom so the embedded gobridge keeps working unchanged.
    @SerialName("dnsProviders") val dnsProviders: List<DnsProviderConfig> = emptyList(),
    @SerialName("tunEnabled") val tunEnabled: Boolean = true,
    @SerialName("tunName") val tunName: String = "",
    @SerialName("tunMtu") val tunMtu: Double = 1500.0,
    @SerialName("tunGateway") val tunGateway: String = "172.19.0.1/30",
    @SerialName("proxyEnabled") val proxyEnabled: Boolean = false,
    @SerialName("speedNotification") val speedNotification: Boolean = false,
    val policies: List<PolicyConfig> = emptyList(),
)

@Serializable
data class DnsProviderConfig(
    val id: String = "",
    val name: String = "",
    // "normal" = plain DNS (IP addresses), "doh" = DNS over HTTPS (https:// URLs).
    val type: String = "normal",
    val addresses: List<String> = emptyList(),
)

@Serializable
data class ServerConfig(
    // 外部导入的旧配置可能没有 id；给默认值让整份配置仍可解析，由 load() 统一补号。
    val id: String = "",
    @SerialName("subscriptionId") val subscriptionId: String = "",
    val name: String = "",
    val protocol: String = "vless",
    val address: String = "",
    val port: String = "443",
    val secret: String = "",
    val method: String = "aes-256-gcm",
    val user: String = "",
    val pass: String = "",
    @SerialName("peerKey") val peerKey: String = "",
    val flow: String = "",
    @SerialName("vlessEncrypt") val vlessEncrypt: String = "none",
    @SerialName("vmessSecurity") val vmessSecurity: String = "auto",
    @SerialName("vmessAlterId") val vmessAlterId: String = "0",
    @SerialName("freedomDomainStrategy") val freedomDomainStrategy: String = "",
    @SerialName("inboundTag") val inboundTag: String = "",
    @SerialName("wgPreSharedKey") val wgPreSharedKey: String = "",
    @SerialName("wgKeepAlive") val wgKeepAlive: String = "",
    @SerialName("wgMtu") val wgMtu: String = "",
    @SerialName("wgLocalAddr") val wgLocalAddr: String = "",
    @SerialName("remoteDNS") val remoteDns: String = "",
    val network: String = "tcp",
    val path: String = "",
    val host: String = "",
    val service: String = "",
    val security: String = "none",
    val sni: String = "",
    val alpn: String = "",
    val fingerprint: String = "chrome",
    @SerialName("allowInsecure") val allowInsecure: Boolean = false,
    @SerialName("publicKey") val publicKey: String = "",
    @SerialName("shortID") val shortId: String = "",
    val spiderX: String = "/",
)

@Serializable
data class SubscriptionConfig(
    val id: String = "",
    val name: String = "",
    val url: String = "",
    @SerialName("updatedAt") val updatedAt: Long = 0,
    @SerialName("serverCount") val serverCount: Int = 0,
    @SerialName("lastError") val lastError: String = "",
)

@Serializable
data class PolicyConfig(
    val type: String = "domain",
    val value: String = "",
    val action: String = "direct",
)

@Serializable
data class ServerResult(
    @SerialName("latencyMs") val latencyMs: Int = 0,
    @SerialName("speedBps") val speedBps: Double = 0.0,
    @SerialName("testedAt") val testedAt: Long = 0,
)

fun newId(): String = java.util.UUID.randomUUID().toString().replace("-", "").take(16)

// Blank server used when the user taps "+" without filling anything in yet.
fun defaultServer(): ServerConfig = ServerConfig(
    id = newId(),
    name = "直连",
    protocol = "freedom",
)
