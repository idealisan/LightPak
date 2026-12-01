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
import com.lightpak.app.data.PolicyConfig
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
fun PolicyScreen(vm: MainViewModel) {
    val colors = LocalIosColors.current
    val listState = rememberLazyListState()
    val collapsed = listState.firstVisibleItemScrollOffset > 30
    val policies = vm.config.value.global.policies

    Column(modifier = Modifier.fillMaxSize()) {
        IosTopBar(title = "策略", collapsed = collapsed) {
            IosIcon(IosIconName.Plus, colors.blue, Modifier.size(22.dp).iosClickable {
                vm.updateGlobal {
                    it.copy(policies = it.policies + PolicyConfig(value = "example.com"))
                }
            })
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            item { IosLargeTitle("策略") }
            item {
                if (policies.isEmpty()) {
                    Text(
                        text = "还没有自定义策略。点右上角 + 添加一条规则。",
                        style = IosTypography.body,
                        color = colors.secondaryLabel,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp),
                    )
                } else {
                    IosSection(title = "规则（按顺序匹配）", footer = "自定义规则优先于内置预设") {
                        policies.forEachIndexed { index, policy ->
                            IosRow(
                                title = policy.value.ifBlank { "未命名规则" },
                                subtitle = "${policy.type.uppercase()} · ${policy.action.uppercase()}",
                                showDisclosure = true,
                                divider = index != policies.lastIndex,
                            )
                        }
                    }
                }
            }
        }
    }
}
