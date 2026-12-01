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
import androidx.compose.ui.unit.dp
import com.lightpeak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoButton
import io.github.robinpcrd.cupertino.CupertinoButtonDefaults
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun SubscriptionScreen(vm: MainViewModel) {
    val config by vm.config.collectAsState()
    val subscriptions = config.subscriptions
    val clipboard = LocalClipboardManager.current

    var editingId by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }

    LazyColumn(modifier = Modifier.fillMaxSize(), overscrollEffect = rememberCupertinoOverscrollEffect()) {
        section {
            actionRow("粘贴订阅内容") {
                clipboard.getText()?.text?.let { text ->
                    if (text.isNotBlank()) vm.importText(text)
                }
            }
            actionRow("刷新全部订阅") { vm.refreshAllSubscriptions() }
            actionRow("粘贴订阅地址") {
                clipboard.getText()?.text?.let { text ->
                    if (text.isNotBlank()) vm.addSubscription("新订阅", text.trim())
                }
            }
        }

        if (editingId != null) {
            section(title = { CupertinoText("编辑订阅".sectionTitle()) }) {
                item { padding ->
                    Row(
                        modifier = Modifier.padding(padding).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CupertinoButton(
                            onClick = { editingId = null },
                            colors = CupertinoButtonDefaults.plainButtonColors(),
                        ) { CupertinoText("取消") }
                        CupertinoButton(
                            onClick = {
                                if (url.isNotBlank()) vm.updateSubscriptionInfo(editingId!!, name, url)
                                editingId = null
                            },
                        ) { CupertinoText("保存") }
                    }
                }
                labeledField("名称", name) { name = it }
                labeledField("地址", url) { url = it }
            }
        }

        section(title = { CupertinoText("订阅源".sectionTitle()) }) {
            if (subscriptions.isEmpty()) {
                labeledRow("列表", "还没有订阅")
            } else {
                subscriptions.forEach { sub ->
                    link(
                        onClick = {
                            editingId = sub.id
                            name = sub.name
                            url = sub.url
                        },
                        title = { CupertinoText(sub.name) },
                        caption = { CupertinoText(redactSubscriptionUrl(sub.url)) },
                    )
                    actionRow("刷新「${sub.name}」") { vm.updateSubscription(sub.id) }
                    actionRow("删除「${sub.name}」") { vm.removeSubscription(sub.id) }
                }
            }
        }
    }
}

private fun redactSubscriptionUrl(raw: String): String {
    if (raw.isBlank()) return "未设置地址"
    return runCatching {
        val url = java.net.URL(raw)
        val path = url.path?.trim('/')?.substringBefore('/') ?: ""
        listOf(url.protocol, "://", url.host).joinToString("") + if (path.isBlank()) "" else "/$path/…"
    }.getOrDefault("无效地址")
}
