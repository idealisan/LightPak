package com.lightpak.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lightpak.app.vm.MainViewModel
import com.lightpak.app.vpn.VpnState
import io.github.robinpcrd.cupertino.CupertinoSegmentedControl
import io.github.robinpcrd.cupertino.CupertinoSegmentedControlTab
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle
import io.github.robinpcrd.cupertino.section.switch
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun GlobalScreen(vm: MainViewModel, onToggleVpn: () -> Unit) {
    val config by vm.config.collectAsState()
    val global = config.global
    val error by VpnState.lastError.collectAsState()
    val configError = vm.configError.value
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            CupertinoText(
                text = "全局",
                style = CupertinoTheme.typography.largeTitle,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }

        section(title = { CupertinoText("连接".sectionTitle()) }) {
            link(
                onClick = {},
                title = { CupertinoText("状态") },
                caption = {
                    CupertinoText(
                        error ?: if (vm.vpnConnected.value) "已连接" else "未连接",
                    )
                },
            )
            switch(
                checked = vm.vpnConnected.value,
                onCheckedChange = { onToggleVpn() },
                title = { CupertinoText("启用 VPN") },
            )
        }

        if (!configError.isNullOrBlank()) {
            section(title = { CupertinoText("配置错误".sectionTitle()) }) {
                item {
                    CupertinoText(
                        text = configError,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
            }
        }

        section(title = { CupertinoText("实时流量".sectionTitle()) }) {
            link(
                onClick = {},
                title = { CupertinoText("上传") },
                caption = { CupertinoText(formatBytes(vm.upBytes.value)) },
            )
            link(
                onClick = {},
                title = { CupertinoText("下载") },
                caption = { CupertinoText(formatBytes(vm.downBytes.value)) },
            )
        }

        section(title = { CupertinoText("路由".sectionTitle()) }) {
            switch(
                checked = global.routeCn,
                onCheckedChange = { checked -> vm.updateGlobal { cfg -> cfg.copy(routeCn = checked) } },
                title = { CupertinoText("绕过大陆") },
            )
            switch(
                checked = global.routeAds,
                onCheckedChange = { checked -> vm.updateGlobal { cfg -> cfg.copy(routeAds = checked) } },
                title = { CupertinoText("屏蔽广告") },
            )
            link(
                onClick = {
                    val next = if (global.domainStrategy == "asis") "ipifnonmatch" else "asis"
                    vm.updateGlobal { cfg -> cfg.copy(domainStrategy = next) }
                },
                title = { CupertinoText("域名策略") },
                caption = {
                    CupertinoText(if (global.domainStrategy == "asis") "AsIs" else "IPIfNonMatch")
                },
            )
        }

        section(title = { CupertinoText("DNS 预设".sectionTitle()) }) {
            item {
                val presets = listOf("系统", "阿里", "CF")
                val selected = when (global.dnsPreset) {
                    "ali", "ali-doh" -> 1
                    "cf", "cf-doh" -> 2
                    else -> 0
                }
                CupertinoSegmentedControl(
                    selectedTabIndex = selected,
                    tabs = {
                        presets.forEachIndexed { index, label ->
                            CupertinoSegmentedControlTab(
                                onClick = {
                                    val value = when (index) { 1 -> "ali"; 2 -> "cf"; else -> "system" }
                                    vm.updateGlobal { cfg -> cfg.copy(dnsPreset = value) }
                                },
                                isSelected = index == selected,
                            ) {
                                CupertinoText(label)
                            }
                        }
                    },
                )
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
