package com.lightpeak.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.lightpeak.app.data.ServerConfig
import com.lightpeak.app.data.defaultServer
import com.lightpeak.app.data.newId
import com.lightpeak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoButton
import io.github.robinpcrd.cupertino.CupertinoButtonDefaults
import io.github.robinpcrd.cupertino.CupertinoIcon
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.icons.CupertinoIcons
import io.github.robinpcrd.cupertino.icons.outlined.Checkmark
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun ServerScreen(vm: MainViewModel) {
    val config by vm.config.collectAsState()
    val servers = config.servers
    val activeId = config.activeId
    val clipboard = LocalClipboardManager.current

    var editing by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf(defaultServer()) }
    var formError by remember { mutableStateOf<String?>(null) }

    fun startNew() {
        draft = ServerConfig(id = newId(), protocol = "vless", port = "443")
        editingId = null
        formError = null
        editing = true
    }

    fun startEdit(server: ServerConfig) {
        draft = server
        editingId = server.id
        formError = null
        editing = true
    }

    fun save() {
        val protocol = draft.protocol.trim().ifBlank { "vless" }
        val address = draft.address.trim()
        val port = draft.port.trim().toIntOrNull()
        formError = when {
            protocol != "freedom" && address.isBlank() -> "非直连协议必须填写地址"
            port == null || port !in 1..65535 -> "端口必须是 1–65535 的数字"
            else -> null
        }
        if (formError != null) return
        val ready = draft.copy(protocol = protocol, address = address, port = port.toString())
        if (editingId != null) vm.updateServer(ready) else vm.addServer(ready)
        editing = false
        editingId = null
    }

    LazyColumn(modifier = Modifier.fillMaxSize(), overscrollEffect = rememberCupertinoOverscrollEffect()) {
        section {
            actionRow("新增服务器") { startNew() }
            actionRow("从剪贴板导入节点 / 分享链接") {
                clipboard.getText()?.text?.let { text ->
                    if (text.isNotBlank()) vm.importText(text)
                }
            }
            servers.firstOrNull { it.id == activeId }?.let { active ->
                actionRow("编辑当前节点") { startEdit(active) }
                actionRow("删除当前节点") { vm.removeServer(active.id) }
                actionRow("测试当前节点延迟") { vm.testLatency(active) }
                actionRow("复制当前节点分享链接") {
                    clipboard.setText(AnnotatedString(vm.shareServer(active)))
                }
            }
        }

        if (editing) {
            section(title = { CupertinoText("编辑服务器".sectionTitle()) }) {
                item { padding ->
                    Row(
                        modifier = Modifier.padding(padding).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CupertinoButton(
                            onClick = { editing = false },
                            colors = CupertinoButtonDefaults.plainButtonColors(),
                        ) { CupertinoText("取消") }
                        CupertinoButton(onClick = { save() }) { CupertinoText("保存") }
                    }
                }
                labeledField("名称", draft.name) { draft = draft.copy(name = it) }
                labeledField("协议", draft.protocol) { draft = draft.copy(protocol = it.trim()) }
                labeledField("地址", draft.address) { draft = draft.copy(address = it.trim()) }
                labeledField("端口", draft.port) { draft = draft.copy(port = it.trim()) }
                labeledField("UUID / 密码", draft.secret, sensitive = true) {
                    draft = draft.copy(secret = it.trim())
                }
                labeledField("传输", draft.network) { draft = draft.copy(network = it.trim()) }
                labeledField("安全", draft.security) { draft = draft.copy(security = it.trim()) }
                if (formError != null) labeledRow("错误", formError ?: "")
            }
        }

        section(title = { CupertinoText("节点 · ${servers.size}".sectionTitle()) }) {
            if (servers.isEmpty()) {
                labeledRow("列表", "还没有服务器")
            } else {
                servers.forEach { server ->
                    val active = server.id == activeId
                    link(
                        onClick = { startEdit(server) },
                        title = {
                            CupertinoText(
                                server.name.ifBlank {
                                    "${server.protocol} · ${server.address.ifBlank { "未命名" }}"
                                },
                            )
                        },
                        caption = { CupertinoText("${server.protocol.uppercase()} ${server.address}:${server.port}") },
                        trailingIcon = {
                            if (active) {
                                CupertinoIcon(
                                    imageVector = CupertinoIcons.Outlined.Checkmark,
                                    contentDescription = "当前节点",
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}
