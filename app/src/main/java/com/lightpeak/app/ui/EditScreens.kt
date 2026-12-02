package com.lightpeak.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import com.lightpeak.app.data.PolicyConfig
import com.lightpeak.app.data.ServerConfig
import com.lightpeak.app.data.newId
import com.lightpeak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoNavigationTitle
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle
import io.github.robinpcrd.cupertino.section.switch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val PROTOCOLS = listOf(
    "vless", "vmess", "trojan", "shadowsocks", "socks", "http",
    "freedom", "blackhole", "dns", "loopback",
)
private val NETWORKS = listOf("tcp", "ws", "grpc", "httpupgrade")
private val SECURITIES = listOf("none", "tls", "reality")
private val FINGERPRINTS = listOf(
    "chrome", "firefox", "safari", "ios", "android", "edge", "360", "qq", "random", "randomized",
)
private val POLICY_TYPES = listOf("域名（含子域）" to "domain", "域名（精确）" to "full", "IP·CIDR" to "ip")
private val POLICY_ACTIONS = listOf("直连" to "direct", "代理" to "proxy", "拦截" to "block")

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun ServerEditScreen(
    vm: MainViewModel,
    serverId: String,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onRegisterSave: (() -> Unit) -> Unit,
) {
    val config by vm.config.collectAsState()
    val original = config.servers.firstOrNull { it.id == serverId }
    var draft by remember(serverId) {
        mutableStateOf(original ?: ServerConfig(id = newId(), protocol = "vless", port = "443"))
    }
    var error by remember(serverId) { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboardManager.current

    fun save() {
        val protocol = draft.protocol.trim().ifBlank { "vless" }
        val address = draft.address.trim()
        val port = draft.port.trim().toIntOrNull()
        error = when {
            protocol != "freedom" && address.isBlank() -> "非直连协议必须填写地址"
            port == null || port !in 1..65535 -> "端口必须是 1–65535 的数字"
            else -> null
        }
        if (error != null) return
        val ready = draft.copy(protocol = protocol, address = address, port = port.toString())
        if (original != null) vm.updateServer(ready) else vm.addServer(ready)
        onBack()
    }

    LaunchedEffect(draft) { onRegisterSave { save() } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPadding),
        overscrollEffect = rememberCupertinoOverscrollEffect(),
    ) {
        item {
            CupertinoNavigationTitle { CupertinoText("编辑服务器") }
    }
        section(title = { CupertinoText("服务器信息".sectionTitle()) }) {
            labeledField("名称（可选）", draft.name) { draft = draft.copy(name = it) }
            labeledTextPicker("协议", draft.protocol, PROTOCOLS) { draft = draft.copy(protocol = it) }
            labeledField("地址", draft.address) { draft = draft.copy(address = it.trim()) }
            labeledField("端口", draft.port) { draft = draft.copy(port = it.trim()) }
            labeledField("UUID / 密码", draft.secret, sensitive = true) {
                draft = draft.copy(secret = it.trim())
            }
            labeledTextPicker("传输", draft.network, NETWORKS) { draft = draft.copy(network = it) }
            when (draft.network) {
                "ws", "httpupgrade" -> {
                    labeledField("WS Path", draft.path) { draft = draft.copy(path = it.trim()) }
                    labeledField("WS Host", draft.host) { draft = draft.copy(host = it.trim()) }
                }
                "grpc" -> {
                    labeledField("serviceName", draft.service) { draft = draft.copy(service = it.trim()) }
                    labeledField("authority", draft.host) { draft = draft.copy(host = it.trim()) }
                }
            }
            labeledTextPicker("安全", draft.security, SECURITIES) { draft = draft.copy(security = it) }
            labeledTextPicker("uTLS 指纹", draft.fingerprint, FINGERPRINTS) {
                draft = draft.copy(fingerprint = it)
            }
            switch(
                checked = draft.allowInsecure,
                onCheckedChange = { draft = draft.copy(allowInsecure = it) },
                title = { CupertinoText("允许不安全证书") },
            )
            if (error != null) labeledRow("错误", error ?: "")
        }

        section(title = { CupertinoText("分享与链接".sectionTitle()) }) {
            actionRow("复制分享链接") {
                clipboard.setText(AnnotatedString(vm.shareServer(draft)))
            }
        }

        if (original != null) {
            section {
                actionRow("删除节点", destructive = true) {
                    vm.removeServer(original.id)
                    onBack()
                }
            }
        }
    }
}

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun SubscriptionEditScreen(
    vm: MainViewModel,
    subscriptionId: String,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onRegisterSave: (() -> Unit) -> Unit,
) {
    val config by vm.config.collectAsState()
    val original = config.subscriptions.firstOrNull { it.id == subscriptionId }
    var name by remember(subscriptionId) { mutableStateOf(original?.name ?: "") }
    var url by remember(subscriptionId) { mutableStateOf(original?.url ?: "") }
    var error by remember(subscriptionId) { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboardManager.current

    fun save() {
        if (url.isBlank()) {
            error = "订阅地址不能为空"
            return
        }
        if (original != null) vm.updateSubscriptionInfo(subscriptionId, name, url)
        else vm.addSubscription(name.ifBlank { "新订阅" }, url)
        onBack()
    }

    LaunchedEffect(name, url) { onRegisterSave { save() } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPadding),
        overscrollEffect = rememberCupertinoOverscrollEffect(),
    ) {
        item {
            CupertinoNavigationTitle { CupertinoText("编辑订阅") }
    }
        section(title = { CupertinoText("订阅信息".sectionTitle()) }) {
            labeledField("名称", name) { name = it }
            labeledField("地址", url) { url = it.trim() }
            if (error != null) labeledRow("错误", error ?: "")
        }
        section(title = { CupertinoText("分享与链接".sectionTitle()) }) {
            actionRow("复制订阅地址") { clipboard.setText(AnnotatedString(redactSubscriptionUrl(url))) }
        }
        if (original != null) {
            section {
                actionRow("删除订阅", destructive = true) {
                    vm.removeSubscription(subscriptionId)
                    onBack()
                }
            }
        }
    }
}

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun PolicyEditScreen(
    vm: MainViewModel,
    index: Int,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onRegisterSave: (() -> Unit) -> Unit,
) {
    val config by vm.config.collectAsState()
    val original = config.global.policies.getOrNull(index)
    var draft by remember(index) { mutableStateOf(original ?: PolicyConfig()) }
    var error by remember(index) { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboardManager.current

    fun save() {
        if (draft.value.isBlank()) {
            error = "规则值不能为空"
            return
        }
        if (original != null) vm.updatePolicy(index, draft) else vm.addPolicy(draft)
        onBack()
    }

    LaunchedEffect(draft) { onRegisterSave { save() } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPadding),
        overscrollEffect = rememberCupertinoOverscrollEffect(),
    ) {
        item {
            CupertinoNavigationTitle { CupertinoText("编辑规则") }
    }
        section(title = { CupertinoText("规则信息".sectionTitle()) }) {
            labeledPicker("类型", draft.type, POLICY_TYPES) { draft = draft.copy(type = it) }
            labeledField("值", draft.value) { draft = draft.copy(value = it.trim()) }
            labeledPicker("动作", draft.action, POLICY_ACTIONS) { draft = draft.copy(action = it) }
            if (error != null) labeledRow("错误", error ?: "")
        }
        section(title = { CupertinoText("分享与链接".sectionTitle()) }) {
            actionRow("复制规则 JSON") {
                clipboard.setText(AnnotatedString(Json.encodeToString(draft)))
            }
        }
        if (original != null) {
            section {
                actionRow("删除规则", destructive = true) {
                    vm.removePolicy(index)
                    onBack()
                }
            }
        }
    }
}
