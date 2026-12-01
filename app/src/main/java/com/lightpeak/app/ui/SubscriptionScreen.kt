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
import com.lightpeak.app.data.newId
import com.lightpeak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoNavigationTitle
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun SubscriptionScreen(vm: MainViewModel, listState: androidx.compose.foundation.lazy.LazyListState, bottomPadding: Dp, onNavigate: (NavRoute) -> Unit, onRegisterActions: (List<MenuActionSpec>) -> Unit) {
    val config by vm.config.collectAsState()
    val subscriptions = config.subscriptions
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(subscriptions) {
        onRegisterActions(
            listOf(
                MenuActionSpec("新增订阅") { onNavigate(NavRoute("subscription-edit", id = newId())) },
                MenuActionSpec("刷新全部订阅") { vm.refreshAllSubscriptions() },
                MenuActionSpec("粘贴订阅内容") {
                    clipboard.getText()?.text?.let { text ->
                        if (text.isNotBlank()) vm.importText(text)
                    }
                },
                MenuActionSpec("粘贴订阅地址") {
                    clipboard.getText()?.text?.let { text ->
                        if (text.isNotBlank()) vm.addSubscription("新订阅", text.trim())
                    }
                },
            ),
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(bottom = bottomPadding),
        overscrollEffect = rememberCupertinoOverscrollEffect(),
    ) {
        item { CupertinoNavigationTitle { CupertinoText("订阅") } }
        section(title = { CupertinoText("订阅源".sectionTitle()) }) {
            if (subscriptions.isEmpty()) {
                labeledRow("列表", "还没有订阅")
            } else {
                subscriptions.forEach { sub ->
                    link(
                        onClick = { onNavigate(NavRoute("subscription-edit", id = sub.id)) },
                        title = { CupertinoText(sub.name) },
                        caption = {
                            CupertinoText(
                                if (sub.lastError.isNotBlank()) "错误：${sanitizeImportedError(sub.lastError)}"
                                else "${sub.serverCount} 个节点 · ${redactSubscriptionUrl(sub.url)}",
                            )
                        },
                    )
                    actionRow("刷新「${sub.name}」") { vm.updateSubscription(sub.id) }
                    actionRow("删除「${sub.name}」") { vm.removeSubscription(sub.id) }
                }
            }
        }
    }
}

private fun sanitizeImportedError(raw: String): String =
    raw.replace(Regex("(https?)://[^\\s，,;；]+")) { match ->
        runCatching { redactSubscriptionUrl(match.value) }.getOrDefault("已脱敏地址")
    }

fun redactSubscriptionUrl(raw: String): String {
    if (raw.isBlank()) return "未设置地址"
    return runCatching {
        val url = java.net.URL(raw)
        listOf(url.protocol, "://", url.host).joinToString("")
    }.getOrDefault("无效地址")
}
