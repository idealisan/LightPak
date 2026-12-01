package com.lightpak.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.lightpak.app.data.ServerConfig
import com.lightpak.app.ui.ios.IosIcon
import com.lightpak.app.ui.ios.IosIconName
import com.lightpak.app.ui.ios.IosLargeTitle
import com.lightpak.app.ui.ios.IosRow
import com.lightpak.app.ui.ios.IosSection
import com.lightpak.app.ui.ios.IosSheet
import com.lightpak.app.ui.ios.IosTopBar
import com.lightpak.app.ui.ios.IosTypography
import com.lightpak.app.ui.ios.LocalIosColors
import com.lightpak.app.ui.ios.Text
import com.lightpak.app.ui.ios.iosClickable
import com.lightpak.app.vm.MainViewModel

@Composable
fun ServerScreen(vm: MainViewModel) {
    val colors = LocalIosColors.current
    val listState = rememberLazyListState()
    val collapsed = listState.firstVisibleItemScrollOffset > 30
    var showSheet by remember { mutableStateOf(false) }
    var draftName by remember { mutableStateOf("") }
    var draftAddress by remember { mutableStateOf("") }
    val servers = vm.config.value.servers

    Column(modifier = Modifier.fillMaxSize()) {
        IosTopBar(title = "服务器", collapsed = collapsed) {
            IosIcon(
                IosIconName.Plus,
                colors.blue,
                Modifier.size(22.dp).iosClickable { showSheet = true },
            )
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            item { IosLargeTitle("服务器") }
            item {
                if (servers.isEmpty()) {
                    Text(
                        text = "还没有服务器，点右上角 + 添加",
                        style = IosTypography.body,
                        color = colors.secondaryLabel,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp),
                    )
                } else {
                    IosSection(title = "节点 · ${servers.size}", footer = "点选节点设为当前；IP 与凭据按密码对待") {
                        servers.forEachIndexed { index, server ->
                            val active = server.id == vm.config.value.activeId
                            IosRow(
                                title = server.name.ifBlank { "${server.protocol} · ${server.address.ifBlank { "未命名" }}" },
                                subtitle = "${server.protocol.uppercase()}  ${server.address}:${server.port}",
                                onClick = { vm.setActive(server.id) },
                                trailing = {
                                    if (active) {
                                        IosIcon(IosIconName.Check, colors.blue, Modifier.size(18.dp))
                                    }
                                },
                                showDisclosure = false,
                                divider = index != servers.lastIndex,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSheet) {
        IosSheet(onDismiss = { showSheet = false }) {
            Text(
                text = "新增服务器",
                style = IosTypography.headline,
                color = colors.label,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            IosSheetField("名称", draftName) { draftName = it }
            IosSheetField("地址", draftAddress) { draftAddress = it }
            Row(modifier = Modifier.fillMaxWidth().height(50.dp)) {
                Box(
                    Modifier.weight(1f).fillMaxSize().iosClickable { showSheet = false },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("取消", IosTypography.body, colors.blue)
                }
                Box(
                    Modifier.weight(1f).fillMaxSize().iosClickable {
                        if (draftAddress.isNotBlank()) {
                            vm.addServer()
                            vm.config.value.servers.lastOrNull()?.let { last ->
                                vm.updateServer(last.copy(name = draftName, address = draftAddress))
                            }
                        }
                        draftName = ""
                        draftAddress = ""
                        showSheet = false
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("完成", IosTypography.headline, colors.blue)
                }
            }
        }
    }
}

@Composable
private fun IosSheetField(label: String, value: String, onValueChange: (String) -> Unit) {
    val colors = LocalIosColors.current
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Text(label, IosTypography.caption1, colors.secondaryLabel)
        Box(
            Modifier
                .fillMaxWidth()
                .height(44.dp)
                .background(colors.secondaryGroupedBackground),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = TextStyle(fontSize = IosTypography.body.fontSize, color = colors.label),
                singleLine = true,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(colors.separator))
    }
}
