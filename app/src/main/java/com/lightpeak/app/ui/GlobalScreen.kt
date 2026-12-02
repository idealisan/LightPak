package com.lightpeak.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.core.content.ContextCompat
import com.lightpeak.app.vm.MainViewModel
import com.lightpeak.app.vpn.VpnState
import io.github.robinpcrd.cupertino.CupertinoIcon
import io.github.robinpcrd.cupertino.CupertinoBorderedTextField
import io.github.robinpcrd.cupertino.cancel
import io.github.robinpcrd.cupertino.default
import io.github.robinpcrd.cupertino.CupertinoAlertDialog
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.icons.CupertinoIcons
import io.github.robinpcrd.cupertino.icons.outlined.Checkmark
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle
import io.github.robinpcrd.cupertino.section.switch
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun GlobalScreen(
    vm: MainViewModel,
    onToggleVpn: () -> Unit,
    subPage: String,
    listState: androidx.compose.foundation.lazy.LazyListState,
    bottomPadding: Dp,
    onNavigate: (String) -> Unit,
) {
    if (subPage.isNotEmpty()) {
        ChoicePage(subPage, vm, bottomPadding, onNavigate)
        return
    }

    val config by vm.config.collectAsState()
    val global = config.global
    val error by VpnState.lastError.collectAsState()
    val configError = vm.configError.value
    val proxyConnected by com.lightpeak.app.vpn.VpnState.proxyConnected.collectAsState()
    var portDraft by remember(global.listenPort) { mutableStateOf(global.listenPort) }
    var showPortDialog by remember { mutableStateOf(false) }
    var showLanAlert by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            vm.setSpeedNotification(true)
        } else {
            vm.appendLog("通知权限未授予，无法显示速度通知")
        }
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = bottomPadding), overscrollEffect = rememberCupertinoOverscrollEffect()) {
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
            switch(
                checked = vm.vpnConnected.value,
                onCheckedChange = { onToggleVpn() },
                title = { CupertinoText("启用 VPN") },
            )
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
                        vm.setSpeedNotification(checked)
                    }
                },
                enabled = vm.vpnConnected.value || proxyConnected || global.proxyEnabled,
                title = { CupertinoText("状态栏速度通知") },
            )
            if (!vm.vpnConnected.value && !proxyConnected && !global.proxyEnabled) {
                hintRow("需先开启 VPN 或端口代理，才能显示状态栏速度通知")
            }
        }

        if (!configError.isNullOrBlank()) {
            section(title = { CupertinoText("配置错误".sectionTitle()) }) {
                labeledRow("详情", configError)
            }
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

        section(title = { CupertinoText("共享".sectionTitle()) }) {
            switch(
                checked = global.proxyEnabled,
                onCheckedChange = { checked -> vm.setProxyEnabled(checked) },
                title = { CupertinoText("端口代理") },
            )
            switch(
                checked = global.allowLan,
                onCheckedChange = { checked ->
                    if (checked) showLanAlert = true else vm.setAllowLan(false)
                },
                enabled = global.proxyEnabled,
                title = { CupertinoText("共享给局域网") },
            )
            link(
                onClick = {
                    portDraft = global.listenPort
                    showPortDialog = true
                },
                title = { CupertinoText("代理端口") },
                caption = { CupertinoText(global.listenPort) },
            )
        }

        section(title = { CupertinoText("日志".sectionTitle()) }) {
            link(
                onClick = { onNavigate("logs") },
                title = { CupertinoText("查看日志") },
            )
        }
    }

    if (showLanAlert) {
        CupertinoAlertDialog(
            onDismissRequest = { showLanAlert = false },
            title = { CupertinoText("共享给局域网") },
            message = { CupertinoText("开启后，同一局域网内任何设备都可以无密码使用本机代理端口。确定继续吗？") },
            buttons = {
                cancel(onClick = { showLanAlert = false }) { CupertinoText("取消") }
                default(onClick = {
                    vm.setAllowLan(true)
                    showLanAlert = false
                }) { CupertinoText("确定") }
            },
        )
    }

    if (showPortDialog) {
        CupertinoAlertDialog(
            onDismissRequest = { showPortDialog = false },
            title = { CupertinoText("代理端口") },
            message = {
                CupertinoBorderedTextField(
                    value = portDraft,
                    onValueChange = { portDraft = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = CupertinoTheme.typography.body.copy(textAlign = TextAlign.End),
                )
            },
            buttons = {
                cancel(onClick = { showPortDialog = false }) { CupertinoText("取消") }
                default(onClick = {
                    vm.setListenPort(portDraft)
                    showPortDialog = false
                }) { CupertinoText("确定") }
            },
        )
    }
}

@OptIn(ExperimentalCupertinoApi::class)
@Composable
private fun ChoicePage(which: String, vm: MainViewModel, bottomPadding: Dp, onNavigate: (String) -> Unit) {
    val config by vm.config.collectAsState()
    val options: List<Pair<String, String>> = when (which) {
        "domain" -> listOf("AsIs" to "asis", "IPIfNonMatch" to "ipifnonmatch")
        else -> listOf(
            "系统" to "system",
            "阿里" to "ali",
            "阿里 DoH" to "ali-doh",
            "Cloudflare" to "cf",
            "Cloudflare DoH" to "cf-doh",
        )
    }
    val current = when (which) {
        "domain" -> config.global.domainStrategy
        else -> config.global.dnsPreset
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding), overscrollEffect = rememberCupertinoOverscrollEffect()) {
        section(title = { CupertinoText("选择一项".sectionTitle()) }) {
            options.forEach { (label, value) ->
                link(
                    onClick = {
                        if (which == "domain") {
                            vm.updateGlobal { cfg -> cfg.copy(domainStrategy = value) }
                        } else {
                            vm.updateGlobal { cfg -> cfg.copy(dnsPreset = value) }
                        }
                        onNavigate("")
                    },
                    title = { CupertinoText(label) },
                    trailingIcon = {
                        if (current == value) {
                            CupertinoIcon(
                                imageVector = CupertinoIcons.Outlined.Checkmark,
                                tint = CupertinoTheme.colorScheme.accent,
                                contentDescription = "已选中",
                                modifier = Modifier.size(20.dp),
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
