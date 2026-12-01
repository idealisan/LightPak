package com.lightpak.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.lightpak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoIcon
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

    CupertinoScaffold(
        topBar = {
            CupertinoTopAppBar(
                title = { CupertinoText(titles[vm.selectedTab.value]) },
            )
        },
        bottomBar = {
            CupertinoNavigationBar {
                titles.forEachIndexed { index, title ->
                    CupertinoNavigationBarItem(
                        selected = vm.selectedTab.value == index,
                        onClick = { vm.selectedTab.value = index },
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
                0 -> GlobalScreen(vm, onToggleVpn)
                1 -> ServerScreen(vm)
                2 -> SubscriptionScreen(vm)
                3 -> PolicyScreen(vm)
                4 -> LogScreen(vm)
            }
        }
    }
}
