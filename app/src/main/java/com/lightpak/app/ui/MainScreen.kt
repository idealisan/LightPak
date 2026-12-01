package com.lightpak.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.lightpak.app.ui.ios.IosIcon
import com.lightpak.app.ui.ios.IosIconName
import com.lightpak.app.ui.ios.IosTabBar
import com.lightpak.app.ui.ios.IosTabItem
import com.lightpak.app.ui.ios.LocalIosColors
import com.lightpak.app.vm.MainViewModel

@Composable
fun MainScreen(vm: MainViewModel) {
    val colors = LocalIosColors.current
    val tabs = listOf(
        IosTabItem("全局", IosIconName.Globe),
        IosTabItem("服务器", IosIconName.Server),
        IosTabItem("订阅", IosIconName.Subscription),
        IosTabItem("策略", IosIconName.Rule),
        IosTabItem("日志", IosIconName.Doc),
    )
    Column(modifier = Modifier.fillMaxSize().background(colors.groupedBackground)) {
        Box(modifier = Modifier.weight(1f)) {
            when (vm.selectedTab.value) {
                0 -> GlobalScreen(vm)
                1 -> ServerScreen(vm)
                2 -> SubscriptionScreen(vm)
                3 -> PolicyScreen(vm)
                4 -> LogScreen(vm)
            }
        }
        Box(modifier = Modifier.navigationBarsPadding()) {
            IosTabBar(
                items = tabs,
                selected = vm.selectedTab.value,
                onSelect = { vm.selectedTab.value = it },
            )
        }
    }
}
