package com.lightpeak.app

import com.lightpeak.app.data.ExportFormatter
import com.lightpeak.app.data.PolicyConfig
import com.lightpeak.app.data.ServerConfig
import com.lightpeak.app.data.ShareFormatter
import com.lightpeak.app.data.SubscriptionConfig
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 导出契约回归测试（P0，单测先行）。
 *
 * 锁定 docs/018-DATA_LAYER_REFACTOR_DESIGN.html 第 6 节全部「用户可感知的导出/分享文本」：
 * shareServer / shareServers / 订阅地址 / 规则 JSON / 日志文本，要求逐字不变。
 *
 * 黄金值来源：直接用 gobridge/sharelink.go 的 shareLink() 对与 Kotlin 默认值一致的
 * ServerConfig 样例跑出来的真实输出（生成脚本留在 TMP/sharelink_gen/，不进版本库），
 * 含 userinfo 特殊字符样例（`$ & + , ; =` 原样，`@ / ? :` 与空格按 Go 规则转义）。
 *
 * [shareServerUnderTest] 已直接调用生产实现 [ShareFormatter.shareServer]，
 * 所有黄金断言保护的都是用户真正拿到的分享链接文本。
 */
class ExportContractTest {

    // ------------------------------------------------------------------
    // 黄金值：当前实现（gobridge.shareLink）对固定样例的逐字输出
    // ------------------------------------------------------------------
    private companion object {
        const val VLESS_FULL = "vless://uuid-1111@example.com:443?allowInsecure=1&alpn=h2%2Chttp%2F1.1&encryption=none&flow=xtls-rprx-vision&fp=chrome&host=cdn.example.com&path=%2Fws&pbk=pk&security=tls&sid=sid&sni=sni.example.com&spx=%2Fsx&type=ws#%E8%8A%82%E7%82%B9%20A"
        const val VMESS_BASIC = "vmess://eyJhZGQiOiIxLjIuMy40IiwiYWlkIjoiMCIsImFscG4iOiIiLCJmcCI6ImNocm9tZSIsImhvc3QiOiIiLCJpZCI6InV1aWQtMjIyMiIsIm5ldCI6InRjcCIsInBhdGgiOiIiLCJwYmsiOiIiLCJwb3J0IjoiODAiLCJwcyI6IlZNZXNzIE5vZGUiLCJzY3kiOiJhdXRvIiwic2VydmljZU5hbWUiOiIiLCJzaWQiOiIiLCJzbmkiOiIiLCJzcHgiOiIvIiwidGxzIjoibm9uZSIsInYiOiIyIn0="
        const val TROJAN_BASIC = "trojan://pwd@trojan.example.com:443?encryption=none&fp=chrome&security=tls&sni=tls.example.com&spx=%2F&type=tcp#Trojan"
        const val SS_BASIC = "ss://YWVzLTI1Ni1nY206czNjcjN0@ss.example.com:8388?encryption=none&fp=chrome&security=none&spx=%2F&type=tcp#SS"
        const val HYSTERIA_BASIC = "hysteria2://hysecret@hy.example.com:443?encryption=none&fp=chrome&security=tls&sni=hy.example.com&spx=%2F&type=tcp#Hy2"
        const val SOCKS_WITH_AUTH = "socks://u:p@127.0.0.1:1080?encryption=none&fp=chrome&security=none&spx=%2F&type=tcp#Socks"
        const val HTTP_USER_ONLY = "http://u@proxy.example.com:8080?encryption=none&fp=chrome&security=none&spx=%2F&type=tcp#HTTP"
        const val FREEDOM_SUNRAY = "sunray://eyJhZGRyZXNzIjoiIiwiYWxsb3dJbnNlY3VyZSI6ZmFsc2UsImFscG4iOiIiLCJmaW5nZXJwcmludCI6ImNocm9tZSIsImZsb3ciOiIiLCJmb3JtYXQiOiJzdW5yYXkvMSIsImZyZWVkb21Eb21haW5TdHJhdGVneSI6IiIsImhvc3QiOiIiLCJpbmJvdW5kVGFnIjoiIiwibWV0aG9kIjoiYWVzLTI1Ni1nY20iLCJuYW1lIjoi55u06L-eIiwibmV0d29yayI6InRjcCIsInBhc3MiOiIiLCJwYXRoIjoiIiwicGVlcktleSI6IiIsInBvcnQiOiI0NDMiLCJwcm90b2NvbCI6ImZyZWVkb20iLCJwdWJsaWNLZXkiOiIiLCJyZW1vdGVETlMiOiIiLCJzZWNyZXQiOiIiLCJzZWN1cml0eSI6Im5vbmUiLCJzZXJ2aWNlIjoiIiwic2hvcnRJRCI6IiIsInNuaSI6IiIsInNwaWRlclgiOiIvIiwidXNlciI6IiIsInZsZXNzRW5jcnlwdCI6Im5vbmUiLCJ2bWVzc0FsdGVySWQiOiIwIiwidm1lc3NTZWN1cml0eSI6ImF1dG8iLCJ3Z0tlZXBBbGl2ZSI6IiIsIndnTG9jYWxBZGRyIjoiIiwid2dNdHUiOiIiLCJ3Z1ByZVNoYXJlZEtleSI6IiJ9"
        const val WIREGUARD_SUNRAY = "sunray://eyJhZGRyZXNzIjoid2cuZXhhbXBsZS5jb20iLCJhbGxvd0luc2VjdXJlIjpmYWxzZSwiYWxwbiI6IiIsImZpbmdlcnByaW50IjoiY2hyb21lIiwiZmxvdyI6IiIsImZvcm1hdCI6InN1bnJheS8xIiwiZnJlZWRvbURvbWFpblN0cmF0ZWd5IjoiIiwiaG9zdCI6IiIsImluYm91bmRUYWciOiIiLCJtZXRob2QiOiJhZXMtMjU2LWdjbSIsIm5hbWUiOiJXRyIsIm5ldHdvcmsiOiJ0Y3AiLCJwYXNzIjoiIiwicGF0aCI6IiIsInBlZXJLZXkiOiJwZWVyIiwicG9ydCI6IjUxODIwIiwicHJvdG9jb2wiOiJ3aXJlZ3VhcmQiLCJwdWJsaWNLZXkiOiIiLCJyZW1vdGVETlMiOiIiLCJzZWNyZXQiOiIiLCJzZWN1cml0eSI6Im5vbmUiLCJzZXJ2aWNlIjoiIiwic2hvcnRJRCI6IiIsInNuaSI6IiIsInNwaWRlclgiOiIvIiwidXNlciI6IiIsInZsZXNzRW5jcnlwdCI6Im5vbmUiLCJ2bWVzc0FsdGVySWQiOiIwIiwidm1lc3NTZWN1cml0eSI6ImF1dG8iLCJ3Z0tlZXBBbGl2ZSI6IjI1Iiwid2dMb2NhbEFkZHIiOiIxMC4wLjAuMi8zMiIsIndnTXR1IjoiMTQyMCIsIndnUHJlU2hhcmVkS2V5IjoicHNrIn0"
        // IPv6 样例刻意锁定现状行为：linkHost 先加一层 []，net.JoinHostPort 又加一层，
        // 输出 [[2001:db8::1]]。这是用户当前看到的文本，重构不得「顺手修掉」。
        const val IPV6_VLESS = "vless://uuid-ipv6@[[2001:db8::1]]:443?encryption=none&fp=chrome&security=none&spx=%2F&type=tcp#IPv6%20%E8%8A%82%E7%82%B9"
        // userinfo 转义：Go 保留 `$ & + , ; =` 字面量，只把 `@ / ? :` 和空格转成 %XX / %20。
        const val VLESS_SPECIAL = "vless://a\$b&c+d,e;f=g%40h%2Fi%3Fj%3Ak%20l@example.com:443?encryption=none&fp=chrome&security=none&spx=%2F&type=tcp#Special"
        const val TROJAN_SPECIAL = "trojan://pw\$&+,;=@trojan.example.com:443?encryption=none&fp=chrome&security=tls&spx=%2F&type=tcp#Trojan"
        const val SOCKS_SPECIAL = "socks://u\$&+,;=:p%40%2F%3A%3F%20x@127.0.0.1:1080?encryption=none&fp=chrome&security=none&spx=%2F&type=tcp#Socks"
    }

    // ------------------------------------------------------------------
    // 固定样例（字段值与 Kotlin ServerConfig 默认值一致，除显式覆盖项）
    // ------------------------------------------------------------------
    private fun vlessFull() = ServerConfig(
        id = "id1", subscriptionId = "sub1", name = "节点 A",
        address = "example.com", secret = "uuid-1111",
        flow = "xtls-rprx-vision", network = "ws", path = "/ws",
        host = "cdn.example.com", security = "tls", sni = "sni.example.com",
        alpn = "h2,http/1.1", allowInsecure = true,
        publicKey = "pk", shortId = "sid", spiderX = "/sx",
    )

    private fun vmessBasic() = ServerConfig(
        id = "id2", name = "VMess Node", protocol = "vmess",
        address = "1.2.3.4", port = "80", secret = "uuid-2222",
    )

    private fun trojanBasic() = ServerConfig(
        id = "id3", name = "Trojan", protocol = "trojan",
        address = "trojan.example.com", secret = "pwd",
        security = "tls", sni = "tls.example.com",
    )

    private fun ssBasic() = ServerConfig(
        id = "id4", name = "SS", protocol = "shadowsocks",
        address = "ss.example.com", port = "8388", secret = "s3cr3t",
    )

    private fun hysteriaBasic() = ServerConfig(
        id = "id5", name = "Hy2", protocol = "hysteria",
        address = "hy.example.com", secret = "hysecret",
        security = "tls", sni = "hy.example.com",
    )

    private fun socksWithAuth() = ServerConfig(
        id = "id6", name = "Socks", protocol = "socks",
        address = "127.0.0.1", port = "1080", user = "u", pass = "p",
    )

    private fun httpUserOnly() = ServerConfig(
        id = "id7", name = "HTTP", protocol = "http",
        address = "proxy.example.com", port = "8080", user = "u",
    )

    private fun freedomSunray() = ServerConfig(id = "id8", name = "直连", protocol = "freedom")

    private fun wireguardSunray() = ServerConfig(
        id = "id9", name = "WG", protocol = "wireguard",
        address = "wg.example.com", port = "51820", peerKey = "peer",
        wgPreSharedKey = "psk", wgKeepAlive = "25", wgMtu = "1420",
        wgLocalAddr = "10.0.0.2/32",
    )

    private fun ipv6Vless() = ServerConfig(
        id = "id10", name = "IPv6 节点", address = "2001:db8::1", secret = "uuid-ipv6",
    )

    private fun invalidVless() = ServerConfig(
        id = "id11", name = "Bad", address = "example.com", secret = "",
    )

    private fun vlessSpecial() = ServerConfig(
        id = "id12", name = "Special", address = "example.com",
        secret = "a\$b&c+d,e;f=g@h/i?j:k l",
    )

    private fun trojanSpecial() = ServerConfig(
        id = "id13", name = "Trojan", protocol = "trojan",
        address = "trojan.example.com", secret = "pw\$&+,;=", security = "tls",
    )

    private fun socksSpecial() = ServerConfig(
        id = "id14", name = "Socks", protocol = "socks",
        address = "127.0.0.1", port = "1080", user = "u\$&+,;=", pass = "p@/:? x",
    )

    // ------------------------------------------------------------------
    // 被测入口：直接调用生产实现
    // ------------------------------------------------------------------
    private fun shareServerUnderTest(server: ServerConfig): String =
        ShareFormatter.shareServer(server)

    private fun shareServersUnderTest(servers: List<ServerConfig>): String =
        ShareFormatter.shareServers(servers)

    private fun exportSubscriptionUrl(sub: SubscriptionConfig): String =
        ExportFormatter.subscriptionUrl(sub)

    // ------------------------------------------------------------------
    // 1. shareServer：单节点分享链接（节点编辑页 / 列表左滑）
    // ------------------------------------------------------------------
    @Test fun shareServer_vless_full_query_order_and_escaping() =
        assertEquals(VLESS_FULL, shareServerUnderTest(vlessFull()))

    @Test fun shareServer_vmess_base64_json() =
        assertEquals(VMESS_BASIC, shareServerUnderTest(vmessBasic()))

    @Test fun shareServer_trojan() =
        assertEquals(TROJAN_BASIC, shareServerUnderTest(trojanBasic()))

    @Test fun shareServer_shadowsocks() =
        assertEquals(SS_BASIC, shareServerUnderTest(ssBasic()))

    @Test fun shareServer_hysteria_uses_hysteria2_scheme() =
        assertEquals(HYSTERIA_BASIC, shareServerUnderTest(hysteriaBasic()))

    @Test fun shareServer_socks_with_auth() =
        assertEquals(SOCKS_WITH_AUTH, shareServerUnderTest(socksWithAuth()))

    @Test fun shareServer_http_without_password() =
        assertEquals(HTTP_USER_ONLY, shareServerUnderTest(httpUserOnly()))

    @Test fun shareServer_freedom_uses_sunray_format() =
        assertEquals(FREEDOM_SUNRAY, shareServerUnderTest(freedomSunray()))

    @Test fun shareServer_wireguard_uses_sunray_format() =
        assertEquals(WIREGUARD_SUNRAY, shareServerUnderTest(wireguardSunray()))

    @Test fun shareServer_ipv6_double_bracket_behavior_is_frozen() =
        assertEquals(IPV6_VLESS, shareServerUnderTest(ipv6Vless()))

    @Test fun shareServer_vless_userinfo_escaping_matches_go() =
        assertEquals(VLESS_SPECIAL, shareServerUnderTest(vlessSpecial()))

    @Test fun shareServer_trojan_userinfo_escaping_matches_go() =
        assertEquals(TROJAN_SPECIAL, shareServerUnderTest(trojanSpecial()))

    @Test fun shareServer_socks_userinfo_escaping_matches_go() =
        assertEquals(SOCKS_SPECIAL, shareServerUnderTest(socksSpecial()))

    @Test fun shareServer_invalid_node_yields_empty_string() =
        assertEquals("", shareServerUnderTest(invalidVless()))

    // ------------------------------------------------------------------
    // 2. shareServers：批量分享链接（列表菜单「复制选中节点分享链接（N）」）
    // ------------------------------------------------------------------
    @Test fun shareServers_joins_links_with_single_newline() {
        val text = shareServersUnderTest(listOf(trojanBasic(), ssBasic(), hysteriaBasic()))
        assertEquals("$TROJAN_BASIC\n$SS_BASIC\n$HYSTERIA_BASIC", text)
    }

    @Test fun shareServers_keeps_empty_line_for_invalid_node() {
        // 坏节点产出空串，但占一行——用户复制后仍保留节点顺序与位置。
        val text = shareServersUnderTest(listOf(trojanBasic(), invalidVless(), ssBasic()))
        assertEquals("$TROJAN_BASIC\n\n$SS_BASIC", text)
    }

    @Test fun shareServers_empty_list_yields_empty_string() =
        assertEquals("", shareServersUnderTest(emptyList()))

    // ------------------------------------------------------------------
    // 3. 订阅地址：ExportFormatter.subscriptionUrl，不做脱敏/归一化
    // ------------------------------------------------------------------
    @Test fun subscriptionUrl_export_is_raw_url() {
        val raw = "https://sub.example.com/api/v1?token=abc123#frag"
        val sub = SubscriptionConfig(id = "sub-1", name = "测试订阅", url = raw)
        assertEquals(raw, exportSubscriptionUrl(sub))
    }

    @Test fun subscriptionUrl_export_keeps_credentials_and_query() {
        // 列表 caption 会脱敏（redactSubscriptionUrl），但复制出来必须是原文。
        val raw = "https://user:pass@sub.example.com/path?a=1&b=2"
        assertEquals(raw, exportSubscriptionUrl(SubscriptionConfig(url = raw)))
    }

    @Test fun subscriptionUrl_export_empty_is_empty() =
        assertEquals("", exportSubscriptionUrl(SubscriptionConfig()))

    // ------------------------------------------------------------------
    // 4. 规则 JSON：ExportFormatter.policyJson（策略编辑页「复制规则 JSON」）
    // ------------------------------------------------------------------
    @Test fun policyJson_default_draft_encodes_defaults_off() {
        // 默认 Json 的 encodeDefaults=false，全默认字段的草稿得到 {}。
        assertEquals("{}", ExportFormatter.policyJson(PolicyConfig()))
    }

    @Test fun policyJson_custom_draft_field_order_and_utf8() {
        val draft = PolicyConfig(type = "domain", value = "广告.example.com", action = "block")
        assertEquals("{\"value\":\"广告.example.com\",\"action\":\"block\"}", ExportFormatter.policyJson(draft))
    }

    @Test fun policyJson_full_ip_rule() {
        val draft = PolicyConfig(type = "ip", value = "1.2.3.4", action = "direct")
        assertEquals("{\"type\":\"ip\",\"value\":\"1.2.3.4\"}", ExportFormatter.policyJson(draft))
    }

    // ------------------------------------------------------------------
    // 5. 日志文本：ExportFormatter.logText（日志页「复制全部日志」）
    // ------------------------------------------------------------------
    @Test fun logText_joins_every_line_with_newline() {
        val logs = listOf(
            "12:00:01  服务已启动",
            "12:00:02  节点测速：12 ms",
            "12:00:03  订阅「测试」更新 3 个节点",
        )
        assertEquals(
            "12:00:01  服务已启动\n12:00:02  节点测速：12 ms\n12:00:03  订阅「测试」更新 3 个节点",
            ExportFormatter.logText(logs),
        )
    }

    @Test fun logText_empty_returns_empty() =
        assertEquals("", ExportFormatter.logText(emptyList()))

    @Test fun logText_single_line_has_no_trailing_newline() =
        assertEquals("12:34:56  导入失败：无法识别的内容", ExportFormatter.logText(listOf("12:34:56  导入失败：无法识别的内容")))
}
