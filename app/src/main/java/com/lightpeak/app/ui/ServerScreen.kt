package com.lightpeak.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.lightpeak.app.data.newId
import com.lightpeak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoIcon
import io.github.robinpcrd.cupertino.section.CupertinoSectionDefaults
import io.github.robinpcrd.cupertino.CupertinoNavigationTitle
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.icons.CupertinoIcons
import io.github.robinpcrd.cupertino.icons.outlined.Checkmark
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun ServerScreen(vm: MainViewModel, listState: androidx.compose.foundation.lazy.LazyListState, bottomPadding: Dp, onNavigate: (NavRoute) -> Unit, onRegisterActions: (List<MenuActionSpec>) -> Unit) {
    val config by vm.config.collectAsState()
    val servers = config.servers
    val activeId = config.activeId
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(servers, activeId) {
        onRegisterActions(
            buildList {
                add(MenuActionSpec("新增服务器") { onNavigate(NavRoute("server-edit", id = newId())) })
                add(MenuActionSpec("从剪贴板导入节点 / 分享链接") {
                    clipboard.getText()?.text?.let { text ->
                        if (text.isNotBlank()) vm.importText(text)
                    }
                })
                servers.forEach { server ->
                    add(
                        MenuActionSpec(
                            "设为当前节点：${server.name.ifBlank { server.protocol }}",
                            selected = server.id == activeId,
                        ) { vm.setActive(server.id) },
                    )
                }
                servers.firstOrNull { it.id == activeId }?.let { active ->
                    add(MenuActionSpec("编辑当前节点") { onNavigate(NavRoute("server-edit", id = active.id)) })
                    add(MenuActionSpec("测试当前节点延迟") { vm.testLatency(active) })
                    add(MenuActionSpec("复制当前节点分享链接") {
                        clipboard.setText(AnnotatedString(vm.shareServer(active)))
                    })
                    add(MenuActionSpec("删除当前节点", destructive = true) { vm.removeServer(active.id) })
                }
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(bottom = bottomPadding),
        overscrollEffect = rememberCupertinoOverscrollEffect(),
    ) {
        item { CupertinoNavigationTitle { CupertinoText("服务器") } }
        section(title = { CupertinoText("节点 · ${servers.size}".sectionTitle()) }) {
            if (servers.isEmpty()) {
                labeledRow("列表", "还没有服务器")
            } else {
                servers.forEach { server ->
                    val active = server.id == activeId
                    link(
                        onClick = { onNavigate(NavRoute("server-edit", id = server.id)) },
                        title = {
                            CupertinoText(
                                server.name.ifBlank {
                                    "${server.protocol} · ${server.address.ifBlank { "未命名" }}"
                                },
                            )
                        },
                        caption = {
                            val latency = config.results[server.id]?.latencyMs
                            val base = "${server.protocol.uppercase()} ${server.address}:${server.port}"
                            CupertinoText(if (latency != null && latency > 0) "$base · ${latency} ms" else base)
                        },
                        trailingIcon = {
                            if (active) {
                                CupertinoIcon(
                                    imageVector = CupertinoIcons.Outlined.Checkmark,
                                    contentDescription = "当前节点",
                                )
                            } else {
                                CupertinoSectionDefaults.LabelChevron()
                            }
                        },
                    )
                }
            }
        }
    }
}
