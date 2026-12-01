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
import com.lightpak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoButton
import io.github.robinpcrd.cupertino.CupertinoButtonDefaults
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.CupertinoTextField
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun SubscriptionScreen(vm: MainViewModel) {
    val config by vm.config.collectAsState()
    val subscriptions = config.subscriptions
    val clipboard = LocalClipboardManager.current

    var editingId by remember { mutableStateOf<String?>(null) }
    var draftName by remember { mutableStateOf("") }
    var draftUrl by remember { mutableStateOf("") }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            CupertinoText(
                text = "订阅",
                style = CupertinoTheme.typography.largeTitle,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        item {
            CupertinoButton(
                onClick = {
                    clipboard.getText()?.text?.let { text ->
                        if (text.isNotBlank()) vm.importText(text)
                    }
                },
                colors = CupertinoButtonDefaults.filledButtonColors(),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                CupertinoText("粘贴订阅内容")
            }
            CupertinoButton(
                onClick = {
                    clipboard.getText()?.text?.let { url ->
                        if (url.isNotBlank()) vm.addSubscription("新订阅", url.trim())
                    }
                },
                colors = CupertinoButtonDefaults.plainButtonColors(),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            ) {
                CupertinoText("粘贴订阅地址")
            }
        }

        editingId?.let { id ->
            section(title = { CupertinoText("编辑订阅".sectionTitle()) }) {
                item {
                    CupertinoTextField(
                        value = draftName,
                        onValueChange = { draftName = it },
                        placeholder = { CupertinoText("名称") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                    CupertinoTextField(
                        value = draftUrl,
                        onValueChange = { draftUrl = it },
                        placeholder = { CupertinoText("地址") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
                item {
                    CupertinoButton(
                        onClick = {
                            vm.updateSubscriptionInfo(id, draftName.trim(), draftUrl.trim())
                            editingId = null
                        },
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    ) {
                        CupertinoText("保存订阅")
                    }
                    CupertinoButton(
                        onClick = { vm.updateSubscription(id) },
                        colors = CupertinoButtonDefaults.plainButtonColors(),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    ) {
                        CupertinoText("刷新该订阅")
                    }
                    CupertinoButton(
                        onClick = {
                            vm.removeSubscription(id)
                            editingId = null
                        },
                        colors = CupertinoButtonDefaults.plainButtonColors(),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    ) {
                        CupertinoText("删除订阅")
                    }
                    CupertinoButton(
                        onClick = { editingId = null },
                        colors = CupertinoButtonDefaults.plainButtonColors(),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    ) {
                        CupertinoText("取消")
                    }
                }
            }
        }

        section(title = { CupertinoText("订阅源".sectionTitle()) }) {
            if (subscriptions.isEmpty()) {
                link(onClick = {}, title = { CupertinoText("还没有订阅") })
            } else {
                subscriptions.forEach { sub ->
                    link(
                        onClick = {
                            editingId = sub.id
                            draftName = sub.name
                            draftUrl = sub.url
                        },
                        title = { CupertinoText(sub.name) },
                        caption = { CupertinoText(redactSubscriptionUrl(sub.url)) },
                    )
                }
            }
        }
    }
}

/** 只保留 scheme://host[/第一段路径]，避免把 token 显示在列表里。 */
private fun redactSubscriptionUrl(url: String): String {
    val withoutFragment = url.trim().substringBefore("#")
    val schemeEnd = withoutFragment.indexOf("://")
    if (schemeEnd <= 0) return withoutFragment.substringBefore("?")

    val scheme = withoutFragment.substring(0, schemeEnd)
    val rest = withoutFragment.substring(schemeEnd + 3)
    val authority = rest.substringBefore("/")
    val hostPart = authority.substringAfterLast('@')
    val host = if (hostPart.startsWith("[")) {
        hostPart.substringBefore("]") + "]"
    } else {
        hostPart.substringBefore(":")
    }
    val firstSegment = rest.substringAfter("/", "").substringBefore("/").substringBefore("?")
    return buildString {
        append(scheme).append("://").append(host)
        if (firstSegment.isNotBlank()) append('/').append(firstSegment)
    }
}
