package com.lightpeak.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import com.lightpeak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.icons.CupertinoIcons
import io.github.robinpcrd.cupertino.icons.filled.CheckmarkCircle
import io.github.robinpcrd.cupertino.section.LazySectionScope
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun ServerScreen(
    vm: MainViewModel,
    listState: androidx.compose.foundation.lazy.LazyListState,
    bottomPadding: Dp,
    onNavigate: (NavRoute) -> Unit,
    onRegisterActions: (List<MenuActionSpec>) -> Unit,
    onRegisterTopBarActions: (List<TopBarActionSpec>) -> Unit,
) {
    val config by vm.config.collectAsState()
    val servers = config.servers
    val activeId = config.activeId
    val clipboard = LocalClipboardManager.current
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val testStates by vm.testStates.collectAsState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(servers, activeId, selectionMode, selectedIds) {
        onRegisterActions(
            buildList {
                if (selectionMode) {
                    add(MenuActionSpec(if (selectedIds.size == servers.size) "取消全选" else "全选") {
                        selectedIds = if (selectedIds.size == servers.size) {
                            emptySet()
                        } else {
                            servers.map { it.id }.toSet()
                        }
                    })
                    add(MenuActionSpec("测速选中节点（${selectedIds.size}）") {
                        scope.launch {
                            servers.filter { it.id in selectedIds }.forEach { server ->
                                vm.testServer(server)
                            }
                        }
                    })
                    add(MenuActionSpec("复制选中节点分享链接（${selectedIds.size}）") {
                        val text = vm.shareServers(servers.filter { it.id in selectedIds })
                        if (text.isNotBlank()) clipboard.setText(AnnotatedString(text))
                    })
                    add(MenuActionSpec("删除选中节点（${selectedIds.size}）", destructive = true) {
                        vm.removeServers(selectedIds)
                        selectionMode = false
                        selectedIds = emptySet()
                    })
                } else {
                    add(MenuActionSpec("进入多选模式") {
                        selectionMode = true
                        selectedIds = emptySet()
                    })
                    add(MenuActionSpec("一键测速（全部 ${servers.size} 个节点）") {
                        scope.launch {
                            servers.forEach { server ->
                                vm.testServer(server)
                            }
                        }
                    })
                    add(MenuActionSpec("从剪贴板导入节点 / 分享链接") {
                        clipboard.getText()?.text?.let { text ->
                            if (text.isNotBlank()) vm.importText(text)
                        }
                    })
                    servers.firstOrNull { it.id == activeId }?.let { active ->
                        add(MenuActionSpec("编辑当前节点") { onNavigate(NavRoute("server-edit", id = active.id)) })
                        add(MenuActionSpec("测速当前节点") {
                            scope.launch { vm.testServer(active) }
                        })
                        add(MenuActionSpec("复制当前节点分享链接") {
                            clipboard.setText(AnnotatedString(vm.shareServer(active)))
                        })
                        add(MenuActionSpec("删除当前节点", destructive = true) { vm.removeServer(active.id) })
                    }
                }
            },
        )
        onRegisterTopBarActions(
            if (selectionMode) {
                listOf(
                    TopBarActionSpec("完成") {
                        selectionMode = false
                        selectedIds = emptySet()
                    },
                )
            } else {
                emptyList()
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(bottom = bottomPadding),
        overscrollEffect = rememberCupertinoOverscrollEffect(),
    ) {
        section {
            if (servers.isEmpty()) {
                listEmptyStateHint("还没有服务器")
            } else {
                servers.forEach { server ->
                    val active = server.id == activeId
                    val title = server.name.ifBlank {
                        "${server.protocol} · ${server.address.ifBlank { "未命名" }}"
                    }
                    val result = config.results[server.id]
                    val testState = testStates[server.id]
                    val base = "${server.protocol.uppercase()} ${server.address}:${server.port}"
                    val captionText = when {
                        testState?.running == true -> "$base · 测速中…"
                        testState?.failed == true -> "$base · 测速失败"
                        result != null && (result.latencyMs > 0 || result.speedBps > 0) -> {
                            val parts = buildList {
                                if (result.latencyMs > 0) add("${result.latencyMs} ms")
                                if (result.speedBps > 0) add(formatSpeedUi(result.speedBps))
                            }
                            "$base · ${parts.joinToString(" / ")}"
                        }
                        else -> base
                    }
                    if (selectionMode) {
                        selectableRow(
                            title = title,
                            caption = captionText,
                            checked = server.id in selectedIds,
                        ) { checked ->
                            selectedIds = if (checked) selectedIds + server.id else selectedIds - server.id
                        }
                    } else {
                        setActiveOrEditRow(
                            title = title,
                            caption = captionText,
                            active = active,
                            activeIcon = CupertinoIcons.Filled.CheckmarkCircle,
                            onSetActive = { vm.setActive(server.id) },
                            onEdit = { onNavigate(NavRoute("server-edit", id = server.id)) },
                        )
                    }
                }
            }
        }
    }
}

/** 空列表提示：居中的灰色说明文字，视觉上区别于表单字段。三个列表页共用。 */
@OptIn(ExperimentalCupertinoApi::class)
internal fun LazySectionScope.listEmptyStateHint(text: String) {
    item { padding ->
        CupertinoText(
            text = text,
            modifier = Modifier
                .padding(padding)
                .fillMaxWidth(),
            style = CupertinoTheme.typography.body.copy(textAlign = TextAlign.Center),
            color = CupertinoTheme.colorScheme.secondaryLabel,
        )
    }
}

private fun formatSpeedUi(bytesPerSecond: Double): String = when {
    bytesPerSecond < 1024 -> "${bytesPerSecond.toInt()} B/s"
    bytesPerSecond < 1024 * 1024 -> "%.0f KB/s".format(bytesPerSecond / 1024)
    else -> "%.1f MB/s".format(bytesPerSecond / 1024 / 1024)
}
