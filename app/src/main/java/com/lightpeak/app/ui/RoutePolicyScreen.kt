package com.lightpeak.app.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lightpeak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoIcon
import io.github.robinpcrd.cupertino.CupertinoSearchTextField
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.icons.CupertinoIcons
import io.github.robinpcrd.cupertino.icons.outlined.Checkmark
import io.github.robinpcrd.cupertino.section.LazySectionScope
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle
import io.github.robinpcrd.cupertino.section.switch
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

private data class AppEntry(val label: String, val packageName: String)

private val ROUTE_MODES = listOf(
    "按目标地址白名单走代理" to "dest-whitelist",
    "按目标地址黑名单不走代理" to "dest-blacklist",
    "按 APP 白名单走代理" to "app-whitelist",
    "按 APP 黑名单不走代理" to "app-blacklist",
)

private val DOMAIN_RESOLUTIONS = listOf(
    "不做域名解析" to "none",
    "尝试解析为 IP" to "resolve",
)

/** Launcher apps only; package visibility may need a <queries> entry in the manifest. */
private fun loadInstalledApps(context: Context): List<AppEntry> {
    val pm = context.packageManager
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(launcher, 0)
        .map { info -> AppEntry(info.loadLabel(pm).toString(), info.activityInfo.packageName) }
        .distinctBy { it.packageName }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
}

/** A single-choice row with the iOS checkmark on the trailing edge. */
@OptIn(ExperimentalCupertinoApi::class)
private fun LazySectionScope.radioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    link(
        onClick = onClick,
        title = { CupertinoText(label) },
        trailingIcon = {
            if (selected) {
                CupertinoIcon(
                    imageVector = CupertinoIcons.Outlined.Checkmark,
                    tint = CupertinoTheme.colorScheme.accent,
                    contentDescription = "已选中",
                )
            }
        },
    )
}

/**
 * Routing policy editor. Every option is edited in place; nothing is applied
 * until the top-right Save button invokes the callback registered through
 * [onRegisterSave]. Back/系统返回 discards all staged changes.
 */
@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun RoutePolicyPage(
    vm: MainViewModel,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onRegisterSave: ((() -> Unit) -> Unit)? = null,
) {
    val config by vm.config.collectAsState()
    val context = LocalContext.current
    val haptic = rememberSwitchHaptic()

    // Staged values: the persisted config is untouched until Save.
    var routeMode by remember { mutableStateOf(config.routeMode) }
    var domainResolution by remember { mutableStateOf(config.domainResolution) }
    var whitelist by remember { mutableStateOf(config.appWhitelist) }
    var blacklist by remember { mutableStateOf(config.appBlacklist) }
    var routeAds by remember { mutableStateOf(config.global.routeAds) }
    var query by remember { mutableStateOf("") }

    val apps = remember(context) { loadInstalledApps(context) }
    val destMode = routeMode == "dest-whitelist" || routeMode == "dest-blacklist"
    val selectedApps = if (routeMode == "app-whitelist") whitelist else blacklist
    val visibleApps = remember(apps, query) {
        if (query.isBlank()) {
            apps
        } else {
            val keyword = query.trim()
            apps.filter {
                it.label.contains(keyword, ignoreCase = true) ||
                    it.packageName.contains(keyword, ignoreCase = true)
            }
        }
    }

    fun save() {
        vm.setRouteMode(routeMode)
        vm.setDomainResolution(domainResolution)
        vm.setAppWhitelist(whitelist)
        vm.setAppBlacklist(blacklist)
        vm.updateGlobal { it.copy(routeAds = routeAds) }
        onBack()
    }

    LaunchedEffect(Unit) { onRegisterSave?.invoke({ save() }) }

    val overscroll = rememberCupertinoOverscrollEffect()
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .cupertinoOverscroll(overscroll),
        contentPadding = PaddingValues(bottom = bottomPadding),
        overscrollEffect = overscroll,
    ) {
        if (!destMode) {
            item {
                CupertinoSearchTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { CupertinoText("搜索应用") },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        section(title = { CupertinoText("路由模式".sectionTitle()) }) {
            ROUTE_MODES.forEach { (label, value) ->
                radioRow(label = label, selected = routeMode == value) { routeMode = value }
            }
        }

        if (destMode) {
            section(title = { CupertinoText("目标地址配置".sectionTitle()) }) {
                item { padding ->
                    CupertinoText(
                        "域名解析策略",
                        modifier = Modifier.padding(padding),
                        style = CupertinoTheme.typography.body.copy(
                            color = CupertinoTheme.colorScheme.secondaryLabel,
                        ),
                    )
                }
                DOMAIN_RESOLUTIONS.forEach { (label, value) ->
                    radioRow(label = label, selected = domainResolution == value) {
                        domainResolution = value
                    }
                }
            }
            section {
                switch(
                    checked = routeAds,
                    onCheckedChange = { haptic(); routeAds = it },
                    title = { CupertinoText("去广告") },
                )
            }
        } else {
            val listTitle = if (routeMode == "app-whitelist") "APP 白名单" else "APP 黑名单"
            section(title = { CupertinoText("$listTitle（已选 ${selectedApps.size}）".sectionTitle()) }) {
                visibleApps.forEach { app ->
                    selectableRow(
                        title = app.label,
                        caption = app.packageName,
                        checked = app.packageName in selectedApps,
                        onCheckedChange = { checked ->
                            val next = if (checked) selectedApps + app.packageName else selectedApps - app.packageName
                            if (routeMode == "app-whitelist") whitelist = next else blacklist = next
                        },
                    )
                }
            }
        }
    }
}
