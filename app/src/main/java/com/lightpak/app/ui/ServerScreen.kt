package com.lightpak.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lightpak.app.vm.MainViewModel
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
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun ServerScreen(vm: MainViewModel) {
    val servers = vm.config.value.servers
    val activeId = vm.config.value.activeId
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
                onClick = { vm.addServer() },
                colors = CupertinoButtonDefaults.filledButtonColors(),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                CupertinoText("新增服务器")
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
    }
}
