package com.lightpeak.app.data

import java.util.TreeMap
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 分享链接生成（纯 JVM，无 Android / 无 JNI 依赖）。
 *
 * 这是 gobridge/sharelink.go 中 shareLink() 的 Kotlin 逐行移植：
 * MainViewModel 曾把 `Json { encodeDefaults = true }.encodeToString(server)` 交给
 * Gobridge.shareLink() 生成链接，这里直接按 [ServerConfig] 字段生成完全相同的文本，
 * 让纯 JVM 导出契约测试（ExportContractTest）能够直接保护生产实现。
 *
 * 行为逐字冻结：查询参数按 key 字典序、URL 转义规则、VMess / sunray 的 Base64
 * JSON，以及 IPv6 地址先加一层 [] 后 net.JoinHostPort 再加一层的
 * `[[2001:db8::1]]` 现状，均不得「顺手修正」。
 */
object ShareFormatter {
    private val sunrayOnly = setOf("wireguard", "masque", "freedom", "blackhole", "dns", "loopback")
    private val standard = setOf("vless", "vmess", "trojan", "shadowsocks", "hysteria", "socks", "http")

    /** 生成单节点分享链接；任何失败都返回空串（与 Gobridge 抛错后被 catch 的行为一致）。 */
    fun shareServer(server: ServerConfig): String = try {
        when {
            server.protocol in sunrayOnly -> encodeSunrayLink(server)
            server.protocol in standard -> encodeStandardLink(server) ?: ""
            else -> ""
        }
    } catch (e: Exception) {
        ""
    }

    /** 批量生成分享链接，逐行拼接；坏节点产出空串但仍占一行。 */
    fun shareServers(servers: List<ServerConfig>): String =
        servers.joinToString("\n") { shareServer(it) }

    private fun encodeStandardLink(s: ServerConfig): String? {
        if (s.address.isBlank() || s.port.isBlank()) return null

        // url.Values.Encode() 按 key 字典序输出。
        val q = TreeMap<String, String>()
        fun add(key: String, value: String) { if (value.isNotEmpty()) q[key] = value }
        add("type", s.network)
        add("security", s.security)
        add("sni", s.sni)
        add("alpn", s.alpn)
        add("fp", s.fingerprint)
        if (s.allowInsecure) q["allowInsecure"] = "1"
        add("path", s.path)
        add("host", s.host)
        add("serviceName", s.service)
        add("flow", s.flow)
        add("encryption", s.vlessEncrypt)
        add("pbk", s.publicKey)
        add("sid", s.shortId)
        add("spx", s.spiderX)

        val fragment = queryEscape(s.name).replace("+", "%20")
        val raw: String = when (s.protocol) {
            "vless" -> {
                if (s.secret.isEmpty()) return null
                "vless://${userinfoEscape(s.secret)}@${linkHost(s)}"
            }
            "trojan" -> {
                if (s.secret.isEmpty()) return null
                "trojan://${userinfoEscape(s.secret)}@${linkHost(s)}"
            }
            "hysteria" -> {
                if (s.secret.isEmpty()) return null
                "hysteria2://${userinfoEscape(s.secret)}@${linkHost(s)}"
            }
            "socks" -> "socks://${userInfo(s.user, s.pass)}@${linkHost(s)}"
            "http" -> "http://${userInfo(s.user, s.pass)}@${linkHost(s)}"
            "shadowsocks" -> {
                if (s.method.isEmpty() || s.secret.isEmpty()) return null
                val encoded = Base64.encode((s.method + ":" + s.secret).toByteArray(Charsets.UTF_8), urlSafe = true, padding = false)
                "ss://$encoded@${linkHost(s)}"
            }
            "vmess" -> return encodeVMessLink(s)
            else -> return null
        }
        val enc = q.entries.sortedBy { it.key }
            .joinToString("&") { "${queryEscape(it.key)}=${queryEscape(it.value)}" }
        return raw +
            (if (enc.isNotEmpty()) "?$enc" else "") +
            (if (fragment.isNotEmpty()) "#$fragment" else "")
    }

    private fun userInfo(user: String, pass: String): String =
        if (pass.isNotEmpty()) "${userinfoEscape(user)}:${userinfoEscape(pass)}" else userinfoEscape(user)

    private fun linkHost(s: ServerConfig): String {
        var host = s.address
        if (host.contains(":") && !host.startsWith("[")) host = "[$host]"
        // net.JoinHostPort 对含 ':' 的 host 再加一层 []，此处保留该现状行为。
        return if (host.contains(":")) "[$host]:${s.port}" else "$host:${s.port}"
    }

    private fun encodeVMessLink(s: ServerConfig): String? {
        if (s.secret.isEmpty()) return null
        val m = TreeMap<String, String>()
        m["v"] = jsonString("2")
        m["ps"] = jsonString(s.name)
        m["add"] = jsonString(s.address)
        m["port"] = jsonString(s.port)
        m["id"] = jsonString(s.secret)
        m["aid"] = jsonString(s.vmessAlterId)
        m["scy"] = jsonString(s.vmessSecurity)
        m["net"] = jsonString(s.network)
        m["host"] = jsonString(s.host)
        m["path"] = jsonString(s.path)
        m["tls"] = jsonString(s.security)
        m["sni"] = jsonString(s.sni)
        m["alpn"] = jsonString(s.alpn)
        m["fp"] = jsonString(s.fingerprint)
        m["pbk"] = jsonString(s.publicKey)
        m["sid"] = jsonString(s.shortId)
        m["spx"] = jsonString(s.spiderX)
        m["serviceName"] = jsonString(s.service)
        if (s.allowInsecure) m["allowInsecure"] = "true"
        val json = m.entries.joinToString(",", "{", "}") { "${jsonString(it.key)}:${it.value}" }
        return "vmess://" + Base64.encode(json.toByteArray(Charsets.UTF_8))
    }

    private fun encodeSunrayLink(s: ServerConfig): String {
        // json.Marshal(map[string]any) 按 key 排序；id / subscriptionId 被删除，format 被加入。
        val m = TreeMap<String, String>()
        m["address"] = jsonString(s.address)
        m["allowInsecure"] = if (s.allowInsecure) "true" else "false"
        m["alpn"] = jsonString(s.alpn)
        m["fingerprint"] = jsonString(s.fingerprint)
        m["flow"] = jsonString(s.flow)
        m["format"] = jsonString("sunray/1")
        m["freedomDomainStrategy"] = jsonString(s.freedomDomainStrategy)
        m["host"] = jsonString(s.host)
        m["inboundTag"] = jsonString(s.inboundTag)
        m["method"] = jsonString(s.method)
        m["name"] = jsonString(s.name)
        m["network"] = jsonString(s.network)
        m["pass"] = jsonString(s.pass)
        m["path"] = jsonString(s.path)
        m["peerKey"] = jsonString(s.peerKey)
        m["port"] = jsonString(s.port)
        m["protocol"] = jsonString(s.protocol)
        m["publicKey"] = jsonString(s.publicKey)
        m["remoteDNS"] = jsonString(s.remoteDns)
        m["secret"] = jsonString(s.secret)
        m["security"] = jsonString(s.security)
        m["service"] = jsonString(s.service)
        m["shortID"] = jsonString(s.shortId)
        m["sni"] = jsonString(s.sni)
        m["spiderX"] = jsonString(s.spiderX)
        m["user"] = jsonString(s.user)
        m["vlessEncrypt"] = jsonString(s.vlessEncrypt)
        m["vmessAlterId"] = jsonString(s.vmessAlterId)
        m["vmessSecurity"] = jsonString(s.vmessSecurity)
        m["wgKeepAlive"] = jsonString(s.wgKeepAlive)
        m["wgLocalAddr"] = jsonString(s.wgLocalAddr)
        m["wgMtu"] = jsonString(s.wgMtu)
        m["wgPreSharedKey"] = jsonString(s.wgPreSharedKey)
        val json = m.entries.joinToString(",", "{", "}") { "${jsonString(it.key)}:${it.value}" }
        return "sunray://" + Base64.encode(json.toByteArray(Charsets.UTF_8), urlSafe = true, padding = false)
    }

    // Go url.QueryEscape：字母数字与 -_.~ 原样，空格为 +，其余按 UTF-8 字节 %XX（大写）。
    private fun queryEscape(value: String): String = buildString {
        for (b in value.toByteArray(Charsets.UTF_8)) {
            val c = b.toInt() and 0xFF
            when {
                c in 0x41..0x5A || c in 0x61..0x7A || c in 0x30..0x39 ||
                    c == 0x2D || c == 0x5F || c == 0x2E || c == 0x7E -> append(c.toChar())
                c == 0x20 -> append('+')
                else -> { append('%'); append(hex[c shr 4]); append(hex[c and 0x0F]) }
            }
        }
    }

    private val hex = "0123456789ABCDEF".toCharArray()

    // Go url.User / url.UserPassword 使用 encodeUserPassword 模式（net/url）：
    // `$ & + , ; =` 与 unreserved 字符原样保留；`@ / ? :` 及其余字符按 UTF-8 字节 %XX，
    // 空格直接 %20。不能复用 queryEscape 再 replace("+", "%20")：那会把字面量 '+' 一起改掉。
    private fun userinfoEscape(value: String): String = buildString {
        for (b in value.toByteArray(Charsets.UTF_8)) {
            val c = b.toInt() and 0xFF
            when {
                c in 0x41..0x5A || c in 0x61..0x7A || c in 0x30..0x39 ||
                    c == 0x2D || c == 0x5F || c == 0x2E || c == 0x7E ||
                    c == 0x24 || c == 0x26 || c == 0x2B || c == 0x2C ||
                    c == 0x3B || c == 0x3D -> append(c.toChar())
                c == 0x20 -> append("%20")
                else -> { append('%'); append(hex[c shr 4]); append(hex[c and 0x0F]) }
            }
        }
    }

    // Go json.Marshal 的字符串转义（含默认 HTML escaping）。
    private fun jsonString(value: String): String = buildString {
        append('"')
        for (c in value) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '<' -> append("\\u003c")
                '>' -> append("\\u003e")
                '&' -> append("\\u0026")
                else -> if (c.code < 0x20 || c.code == 0x2028 || c.code == 0x2029) {
                    append("\\u%04x".format(c.code))
                } else {
                    append(c)
                }
            }
        }
        append('"')
    }

    /** 纯 Kotlin Base64：等价于 java.util.Base64（标准/URL 表，可选 padding），不依赖 API 26。 */
    private object Base64 {
        private const val STD = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        private const val URL = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

        fun encode(bytes: ByteArray, urlSafe: Boolean = false, padding: Boolean = true): String {
            val table = if (urlSafe) URL else STD
            val sb = StringBuilder()
            var i = 0
            while (i + 3 <= bytes.size) {
                val b0 = bytes[i].toInt() and 0xFF
                val b1 = bytes[i + 1].toInt() and 0xFF
                val b2 = bytes[i + 2].toInt() and 0xFF
                sb.append(table[b0 shr 2])
                sb.append(table[((b0 and 0x3) shl 4) or (b1 shr 4)])
                sb.append(table[((b1 and 0xF) shl 2) or (b2 shr 6)])
                sb.append(table[b2 and 0x3F])
                i += 3
            }
            when (bytes.size - i) {
                1 -> {
                    val b0 = bytes[i].toInt() and 0xFF
                    sb.append(table[b0 shr 2])
                    sb.append(table[(b0 and 0x3) shl 4])
                    if (padding) sb.append("==")
                }
                2 -> {
                    val b0 = bytes[i].toInt() and 0xFF
                    val b1 = bytes[i + 1].toInt() and 0xFF
                    sb.append(table[b0 shr 2])
                    sb.append(table[((b0 and 0x3) shl 4) or (b1 shr 4)])
                    sb.append(table[(b1 and 0xF) shl 2])
                    if (padding) sb.append('=')
                }
            }
            return sb.toString()
        }
    }
}

/**
 * 其余「复制到剪贴板」文本的纯 JVM 实现：订阅地址、规则 JSON、日志文本。
 *
 * 与 [ShareFormatter] 同文件，让所有用户可感知的导出文本集中在纯 JVM 层，
 * 由 ExportContractTest 直接保护；UI 侧只负责把这里的结果写入剪贴板。
 */
object ExportFormatter {
    /** 订阅地址按原文导出：列表 caption 会脱敏，复制出来必须保留凭据与 query。 */
    fun subscriptionUrl(sub: SubscriptionConfig): String = sub.url

    /** 策略草稿 JSON：默认 Json（encodeDefaults=false），仅序列化非默认字段。 */
    fun policyJson(draft: PolicyConfig): String = Json.encodeToString(draft)

    /** 日志文本：每条一行，首尾无多余换行。 */
    fun logText(logs: List<String>): String = logs.joinToString("\n")
}
