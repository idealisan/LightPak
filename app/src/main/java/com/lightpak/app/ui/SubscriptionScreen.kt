package com.lightpak.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.unit.dp
import com.lightpak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoButton
import io.github.robinpcrd.cupertino.CupertinoButtonDefaults
import io.github.robinpcrd.cupertino.CupertinoText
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
        section(title = { CupertinoText("订阅源".sectionTitle()) }) {
            if (subscriptions.isEmpty()) {
                link(onClick = {}, title = { CupertinoText("还没有订阅") })
            } else {
                subscriptions.forEach { sub ->
                    link(
                        onClick = { vm.updateSubscription(sub.id) },
                        title = { CupertinoText(sub.name) },
                        caption = { CupertinoText(sub.url) },
                    )
                }
            }
        }
    }
}
