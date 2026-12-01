package com.lightpak.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lightpak.app.ui.ios.IosIcon
import com.lightpak.app.ui.ios.IosIconName
import com.lightpak.app.ui.ios.IosLargeTitle
import com.lightpak.app.ui.ios.IosRow
import com.lightpak.app.ui.ios.IosSection
import com.lightpak.app.ui.ios.IosTopBar
import com.lightpak.app.ui.ios.IosTypography
import com.lightpak.app.ui.ios.LocalIosColors
import com.lightpak.app.ui.ios.Text
import com.lightpak.app.ui.ios.iosClickable
import com.lightpak.app.vm.MainViewModel

@Composable
fun SubscriptionScreen(vm: MainViewModel) {
    val colors = LocalIosColors.current
    val listState = rememberLazyListState()
    val collapsed = listState.firstVisibleItemScrollOffset > 30
    val subscriptions = vm.config.value.subscriptions

    Column(modifier = Modifier.fillMaxSize()) {
        IosTopBar(title = "订阅", collapsed = collapsed) {
            IosIcon(IosIconName.Plus, colors.blue, Modifier.size(22.dp).iosClickable { })
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            item { IosLargeTitle("订阅") }
            item {
                if (subscriptions.isEmpty()) {
                    Text(
                        text = "还没有订阅。订阅解析将在后续阶段接入。",
                        style = IosTypography.body,
                        color = colors.secondaryLabel,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp),
                    )
                } else {
                    IosSection(title = "订阅源") {
                        subscriptions.forEachIndexed { index, sub ->
                            IosRow(
                                title = sub.name,
                                subtitle = sub.url,
                                showDisclosure = true,
                                divider = index != subscriptions.lastIndex,
                            )
                        }
                    }
                }
            }
        }
    }
}
