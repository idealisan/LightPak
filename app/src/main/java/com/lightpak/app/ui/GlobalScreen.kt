package com.lightpak.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.lightpak.app.ui.ios.IosIcon
import com.lightpak.app.ui.ios.IosIconName
import com.lightpak.app.ui.ios.IosLargeTitle
import com.lightpak.app.ui.ios.IosRow
import com.lightpak.app.ui.ios.IosSection
import com.lightpak.app.ui.ios.IosSegmentedControl
import com.lightpak.app.ui.ios.IosSwitch
import com.lightpak.app.ui.ios.IosTopBar
import com.lightpak.app.ui.ios.IosTypography
import com.lightpak.app.ui.ios.LocalIosColors
import com.lightpak.app.ui.ios.Text
import com.lightpak.app.ui.ios.iosClickable
import com.lightpak.app.vm.MainViewModel

@Composable
fun GlobalScreen(vm: MainViewModel) {
    val colors = LocalIosColors.current
    val listState = rememberLazyListState()
    val collapsed = listState.firstVisibleItemScrollOffset > 30
    val global = vm.config.value.global

    Column(modifier = Modifier.fillMaxSize()) {
        IosTopBar(title = "全局", collapsed = collapsed) {
            IosIcon(
                IosIconName.Gear,
                colors.blue,
                Modifier.size(22.dp).iosClickable { },
            )
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            item { IosLargeTitle("全局") }

            item {
                IosSection(title = "连接", footer = "启用后由系统 VPN 接管全部流量") {
                    IosRow(
                        title = "状态",
                        subtitle = if (vm.vpnConnected.value) "已连接 · 流量受保护" else "未连接",
                        trailing = {
                            Box(
                                Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(if (vm.vpnConnected.value) colors.green else colors.tertiaryLabel),
                            )
                        },
                    )
                    IosRow(
                        title = "启用 VPN",
                        trailing = { IosSwitch(vm.vpnConnected.value, { vm.toggleVpn() }) },
                        divider = false,
                    )
                }
            }

            item {
                IosSection(title = "实时流量") {
                    IosRow(
                        title = "上传",
                        subtitle = formatBytes(vm.upBytes.value),
                        divider = true,
                    )
                    IosRow(
                        title = "下载",
                        subtitle = formatBytes(vm.downBytes.value),
                        divider = false,
                    )
                }
            }

            item {
                IosSection(title = "路由") {
                    IosRow(
                        title = "绕过大陆",
                        subtitle = "geosite:cn / geoip:cn 直连",
                        trailing = {
                            IosSwitch(global.routeCn, { vm.updateGlobal { it.copy(routeCn = it.routeCn.not()) } })
                        },
                    )
                    IosRow(
                        title = "屏蔽广告",
                        trailing = {
                            IosSwitch(global.routeAds, { vm.updateGlobal { it.copy(routeAds = it.routeAds.not()) } })
                        },
                    )
                    IosRow(
                        title = "域名策略",
                        subtitle = if (global.domainStrategy == "asis") "AsIs（不解析列表外域名）" else "IPIfNonMatch",
                        onClick = {
                            val next = if (global.domainStrategy == "asis") "ipifnonmatch" else "asis"
                            vm.updateGlobal { it.copy(domainStrategy = next) }
                        },
                        showDisclosure = true,
                        divider = false,
                    )
                }
            }

            item {
                IosSection(title = "DNS 预设") {
                    IosSegmentedControl(
                        items = listOf("系统", "阿里", "CF"),
                        selectedIndex = when (global.dnsPreset) {
                            "ali", "ali-doh" -> 1
                            "cf", "cf-doh" -> 2
                            else -> 0
                        },
                        onSelect = { index ->
                            val preset = when (index) { 1 -> "ali"; 2 -> "cf"; else -> "system" }
                            vm.updateGlobal { it.copy(dnsPreset = preset) }
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }

            item {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp)) {
                    Text(
                        text = "LightPak · 参考 sun-ray 构建的原生安卓 VPN 客户端",
                        style = IosTypography.caption1,
                        color = colors.secondaryLabel,
                    )
                }
            }
        }
    }
}

private fun formatBytes(value: Long): String {
    if (value <= 0) return "0 B"
    val units = listOf("B", "KB", "MB", "GB")
    var amount = value.toDouble()
    var unit = 0
    while (amount >= 1024 && unit < units.lastIndex) {
        amount /= 1024
        unit++
    }
    return "%.1f %s".format(amount, units[unit])
}
