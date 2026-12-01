package com.lightpak.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lightpak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun SubscriptionScreen(vm: MainViewModel) {
    val subscriptions = vm.config.value.subscriptions
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            CupertinoText(
                text = "订阅",
                style = CupertinoTheme.typography.largeTitle,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        section(title = { CupertinoText("订阅源".sectionTitle()) }) {
            if (subscriptions.isEmpty()) {
                link(
                    onClick = {},
                    title = { CupertinoText("还没有订阅") },
                    caption = { CupertinoText("订阅解析将在后续阶段接入") },
                )
            } else {
                subscriptions.forEach { sub ->
                    link(
                        onClick = {},
                        title = { CupertinoText(sub.name) },
                        caption = { CupertinoText(sub.url) },
                    )
                }
            }
        }
    }
}
