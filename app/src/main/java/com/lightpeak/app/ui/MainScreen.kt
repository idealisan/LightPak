package com.lightpeak.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.lightpeak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoIcon
import io.github.robinpcrd.cupertino.CupertinoIconButton
import io.github.robinpcrd.cupertino.CupertinoNavigationBar
import io.github.robinpcrd.cupertino.CupertinoNavigationBarItem
import io.github.robinpcrd.cupertino.CupertinoScaffold
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.CupertinoTopAppBar
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.icons.CupertinoIcons
import io.github.robinpcrd.cupertino.icons.filled.Bell
import io.github.robinpcrd.cupertino.icons.filled.House
import io.github.robinpcrd.cupertino.icons.filled.PersonCropSquare
import io.github.robinpcrd.cupertino.icons.outlined.ChevronBackward
import io.github.robinpcrd.cupertino.icons.outlined.ListBullet
import io.github.robinpcrd.cupertino.icons.outlined.WrenchAndScrewdriver

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun MainScreen(vm: MainViewModel, onToggleVpn: () -> Unit) {
    val titles = listOf("全局", "服务器", "订阅", "策略", "日志")
    val icons = listOf(
        CupertinoIcons.Filled.House,
        CupertinoIcons.Filled.PersonCropSquare,
        CupertinoIcons.Filled.Bell,
        CupertinoIcons.Outlined.WrenchAndScrewdriver,
        CupertinoIcons.Outlined.ListBullet,
    )
    var subPage by remember { mutableStateOf<String?>(null) }
    val subPageTitle = when (subPage) {
        "domain" -> "域名策略"
        "dns" -> "DNS 预设"
        else -> titles[vm.selectedTab.value]
    }

    CupertinoScaffold(
        topBar = {
            CupertinoTopAppBar(
                title = { CupertinoText(subPageTitle) },
                isTranslucent = true,
                navigationIcon = {
                    if (subPage != null) {
                        CupertinoIconButton(onClick = { subPage = null }) {
                            CupertinoIcon(
                                imageVector = CupertinoIcons.Outlined.ChevronBackward,
                                contentDescription = "返回",
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            CupertinoNavigationBar(isTranslucent = true) {
                titles.forEachIndexed { index, title ->
                    CupertinoNavigationBarItem(
                        selected = vm.selectedTab.value == index,
                        onClick = {
                            vm.selectedTab.value = index
                            subPage = null
                        },
                        icon = {
                            CupertinoIcon(
                                imageVector = icons[index],
                                contentDescription = null,
                            )
                        },
                        label = { CupertinoText(title) },
                    )
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (vm.selectedTab.value) {
                0 -> GlobalScreen(vm, onToggleVpn, subPage) { subPage = it }
                1 -> ServerScreen(vm)
                2 -> SubscriptionScreen(vm)
                3 -> PolicyScreen(vm)
                4 -> LogScreen(vm)
            }
        }
    }
}
