package com.lightpeak.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.lightpeak.app.vm.MainViewModel
import com.lightpeak.app.vpn.VpnState
import io.github.robinpcrd.cupertino.CupertinoIcon
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.icons.CupertinoIcons
import io.github.robinpcrd.cupertino.icons.outlined.Checkmark
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle
import io.github.robinpcrd.cupertino.section.switch

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun GlobalScreen(
    vm: MainViewModel,
    onToggleVpn: () -> Unit,
    subPage: String?,
    onNavigate: (String?) -> Unit,
) {
    if (subPage != null) {
        ChoicePage(subPage, vm, onNavigate)
        return
    }

    val config by vm.config.collectAsState()
    val global = config.global
    val error by VpnState.lastError.collectAsState()
    val configError = vm.configError.value
    val proxyConnected by com.lightpeak.app.vpn.VpnState.proxyConnected.collectAsState()
    val context = LocalContext.current
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            vm.updateGlobal { cfg -> cfg.copy(speedNotification = true) }
        } else {
            vm.appendLog("通知权限未授予，无法显示速度通知")
        }
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), overscrollEffect = rememberCupertinoOverscrollEffect()) {
        section(title = { CupertinoText("连接".sectionTitle()) }) {
            labeledRow(
                "状态",
                error ?: when {
                    vm.vpnConnected.value -> "已连接"
                    proxyConnected -> "端口代理已连接"
                    else -> "未连接"
                },
            )
            labeledRow("上传", formatBytes(vm.upBytes.value))
            labeledRow("下载", formatBytes(vm.downBytes.value))
        }

        if (!configError.isNullOrBlank()) {
            section(title = { CupertinoText("配置错误".sectionTitle()) }) {
                labeledRow("详情", configError)
            }
        }

        section {
            switch(
                checked = vm.vpnConnected.value,
                onCheckedChange = { onToggleVpn() },
                title = { CupertinoText("启用 VPN") },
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
                onClick = { onNavigate("domain") },
                title = { CupertinoText("域名策略") },
                caption = {
                    CupertinoText(if (global.domainStrategy == "ipifnonmatch") "IPIfNonMatch" else "AsIs")
                },
            )
            link(
                onClick = { onNavigate("dns") },
                title = { CupertinoText("DNS 预设") },
                caption = {
                    CupertinoText(
                        when (global.dnsPreset) {
                            "ali", "ali-doh" -> "阿里"
                            "cf", "cf-doh" -> "Cloudflare"
                            else -> "系统"
                        },
                    )
                },
            )
        }

        section(title = { CupertinoText("共享与状态".sectionTitle()) }) {
            switch(
                checked = global.proxyEnabled,
                onCheckedChange = { checked -> vm.setProxyEnabled(checked) },
                title = { CupertinoText("端口代理") },
            )
            switch(
                checked = global.allowLan,
                onCheckedChange = { checked -> vm.setAllowLan(checked) },
                enabled = global.proxyEnabled,
                title = { CupertinoText("共享给局域网") },
            )
            labeledRow("代理端口", global.listenPort)
            switch(
                checked = global.speedNotification,
                onCheckedChange = { checked ->
                    val needsPermission = checked &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ) != PackageManager.PERMISSION_GRANTED
                    if (needsPermission) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        vm.updateGlobal { cfg -> cfg.copy(speedNotification = checked) }
                    }
                },
                title = { CupertinoText("状态栏速度通知") },
            )
        }
    }
}

@OptIn(ExperimentalCupertinoApi::class)
@Composable
private fun ChoicePage(which: String, vm: MainViewModel, onNavigate: (String?) -> Unit) {
    val config by vm.config.collectAsState()
    val options: List<Pair<String, String>> = when (which) {
        "domain" -> listOf("AsIs" to "asis", "IPIfNonMatch" to "ipifnonmatch")
        else -> listOf("系统" to "system", "阿里" to "ali", "Cloudflare" to "cf")
    }
    val current = when (which) {
        "domain" -> config.global.domainStrategy
        else -> config.global.dnsPreset
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), overscrollEffect = rememberCupertinoOverscrollEffect()) {
        section(title = { CupertinoText("选择一项".sectionTitle()) }) {
            options.forEach { (label, value) ->
                link(
                    onClick = {
                        if (which == "domain") {
                            vm.updateGlobal { cfg -> cfg.copy(domainStrategy = value) }
                        } else {
                            vm.updateGlobal { cfg -> cfg.copy(dnsPreset = value) }
                        }
                        onNavigate(null)
                    },
                    title = { CupertinoText(label) },
                    trailingIcon = {
                        if (current == value) {
                            CupertinoIcon(
                                imageVector = CupertinoIcons.Outlined.Checkmark,
                                contentDescription = "已选中",
                            )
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
