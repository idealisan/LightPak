package com.lightpak.app.ui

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
import androidx.compose.ui.unit.dp
import com.lightpak.app.data.ServerConfig
import com.lightpak.app.data.newId
import com.lightpak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoButton
import io.github.robinpcrd.cupertino.CupertinoButtonDefaults
import io.github.robinpcrd.cupertino.CupertinoIcon
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.CupertinoTextField
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.icons.CupertinoIcons
import io.github.robinpcrd.cupertino.icons.outlined.Checkmark
import io.github.robinpcrd.cupertino.section.LazySectionScope
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun ServerScreen(vm: MainViewModel) {
    val config by vm.config.collectAsState()
    val servers = config.servers
    val activeId = config.activeId
    val clipboard = LocalClipboardManager.current

    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(ServerConfig(id = newId())) }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            CupertinoText(
                text = "服务器",
                style = CupertinoTheme.typography.largeTitle,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        item {
            CupertinoButton(
                onClick = {
                    draft = ServerConfig(id = newId(), name = "", protocol = "vless", port = "443")
                    editing = true
                },
                colors = CupertinoButtonDefaults.filledButtonColors(),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                CupertinoText("新增服务器")
            }
            CupertinoButton(
                onClick = {
                    clipboard.getText()?.text?.let { text ->
                        if (text.isNotBlank()) vm.importText(text)
                    }
                },
                colors = CupertinoButtonDefaults.plainButtonColors(),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            ) {
                CupertinoText("从剪贴板导入节点 / 分享链接")
            }
        }

        if (editing) {
            section(title = { CupertinoText("编辑服务器".sectionTitle()) }) {
                field("名称", draft.name) { draft = draft.copy(name = it) }
                field("协议 (vless/vmess/trojan/freedom…)", draft.protocol) {
                    draft = draft.copy(protocol = it.trim())
                }
                field("地址", draft.address) { draft = draft.copy(address = it.trim()) }
                field("端口", draft.port) { draft = draft.copy(port = it.trim()) }
                field("UUID / 密码", draft.secret) { draft = draft.copy(secret = it.trim()) }
                field("传输 (tcp/ws/grpc)", draft.network) { draft = draft.copy(network = it.trim()) }
                field("安全 (none/tls/reality)", draft.security) {
                    draft = draft.copy(security = it.trim())
                }
                item {
                    CupertinoButton(
                        onClick = {
                            if (draft.name.isBlank() && draft.address.isBlank()) {
                                draft = draft.copy(name = "未命名节点", protocol = "freedom")
                            }
                            vm.addServer(draft)
                            editing = false
                        },
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    ) {
                        CupertinoText("保存服务器")
                    }
                    CupertinoButton(
                        onClick = { editing = false },
                        colors = CupertinoButtonDefaults.plainButtonColors(),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    ) {
                        CupertinoText("取消")
                    }
                }
            }
        }

        section(title = { CupertinoText("节点 · ${servers.size}".sectionTitle()) }) {
            servers.forEach { server ->
                val active = server.id == activeId
                link(
                    onClick = { vm.setActive(server.id) },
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
        item {
            CupertinoButton(
                onClick = {
                    servers.firstOrNull { it.id == activeId }?.let { vm.removeServer(it.id) }
                },
                colors = CupertinoButtonDefaults.plainButtonColors(),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            ) {
                CupertinoText("删除当前节点")
            }
        }
    }
}

@OptIn(ExperimentalCupertinoApi::class)
private fun LazySectionScope.field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
) {
    item {
        CupertinoTextField(
            value = value,
            onValueChange = onChange,
            placeholder = { CupertinoText(label) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
}
