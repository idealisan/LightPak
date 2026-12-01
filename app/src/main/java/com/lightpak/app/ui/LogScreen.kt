package com.lightpak.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lightpak.app.ui.ios.IosLargeTitle
import com.lightpak.app.ui.ios.IosTopBar
import com.lightpak.app.ui.ios.IosTypography
import com.lightpak.app.ui.ios.LocalIosColors
import com.lightpak.app.ui.ios.Text
import com.lightpak.app.ui.ios.iosClickable
import com.lightpak.app.vm.MainViewModel

@Composable
fun LogScreen(vm: MainViewModel) {
    val colors = LocalIosColors.current
    val listState = rememberLazyListState()
    val collapsed = listState.firstVisibleItemScrollOffset > 30
    val logs = vm.logs

    Column(modifier = Modifier.fillMaxSize()) {
        IosTopBar(title = "日志", collapsed = collapsed) {
            Box(
                Modifier
                    .height(44.dp)
                    .padding(horizontal = 8.dp)
                    .iosClickable { vm.clearLogs() },
                contentAlignment = Alignment.Center,
            ) {
                Text("清空", IosTypography.body, colors.blue)
            }
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            item { IosLargeTitle("日志") }
            if (logs.isEmpty()) {
                item {
                    Text(
                        text = "暂无日志。连接 VPN 后这里会显示内核输出。",
                        style = IosTypography.body,
                        color = colors.secondaryLabel,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp),
                    )
                }
            } else {
                itemsIndexed(logs) { _, line ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(colors.secondaryGroupedBackground)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(line, IosTypography.caption1, colors.label)
                    }
                    Box(Modifier.fillMaxWidth().height(0.5.dp).background(colors.separator))
                }
            }
        }
    }
}
