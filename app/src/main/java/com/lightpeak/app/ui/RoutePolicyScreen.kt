package com.lightpeak.app.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lightpeak.app.data.DnsProviderConfig
import com.lightpeak.app.data.GlobalConfig
import com.lightpeak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoIcon
import io.github.robinpcrd.cupertino.CupertinoIconButton
import io.github.robinpcrd.cupertino.CupertinoSearchTextField
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.CupertinoTextField
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.icons.CupertinoIcons
import io.github.robinpcrd.cupertino.icons.outlined.Checkmark
import io.github.robinpcrd.cupertino.icons.outlined.Trash
import io.github.robinpcrd.cupertino.section.LazySectionScope
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle
import io.github.robinpcrd.cupertino.section.switch
import io.github.robinpcrd.cupertino.theme.CupertinoTheme
import java.text.Collator
import java.util.Locale

private data class AppEntry(
    val label: String,
    val packageName: String,
    val icon: ImageBitmap?,
    val isSystem: Boolean,
)

/** Staged route-policy state, lifted to MainScreen so child-page visits never discard it. */
data class RoutePolicyDraft(
    val routeMode: String,
    val domainResolution: String,
    val whitelist: Set<String>,
    val blacklist: Set<String>,
    val routeAds: Boolean,
    val query: String = "",
    val showAndroidSystemApps: Boolean = false,
)

private val ROUTE_MODES = listOf(
    "按目标地址白名单走代理" to "dest-whitelist",
    "按目标地址黑名单不走代理" to "dest-blacklist",
    "按 App 白名单走代理" to "app-whitelist",
    "按 App 黑名单不走代理" to "app-blacklist",
)

private val DOMAIN_RESOLUTIONS = listOf(
    "不做域名解析" to "none",
    "尝试解析为 IP" to "resolve",
)

private val DNS_PROVIDER_TYPES = listOf(
    "普通 DNS" to "normal",
    "加密 DNS（DoH）" to "doh",
)

private fun Drawable.toImageBitmap(): ImageBitmap {
    val bitmap = Bitmap.createBitmap(
        intrinsicWidth.coerceAtLeast(1),
        intrinsicHeight.coerceAtLeast(1),
        Bitmap.Config.ARGB_8888,
    )
    val canvas = Canvas(bitmap)
    bounds = Rect(0, 0, bitmap.width, bitmap.height)
    draw(canvas)
    return bitmap.asImageBitmap()
}

/** All installed packages, including those without a launcher entry or any GUI. */
private fun loadInstalledApps(context: Context): List<AppEntry> {
    val pm = context.packageManager
    // Collator under zh_CN sorts Chinese by pinyin and interleaves Latin letters.
    val collator = Collator.getInstance(Locale.CHINA).apply { strength = Collator.SECONDARY }
    return pm.getInstalledPackages(0)
        .mapNotNull { info ->
            val app = info.applicationInfo ?: return@mapNotNull null
            val label = app.loadLabel(pm).toString().ifBlank { info.packageName }
            val icon = try {
                app.loadIcon(pm).toImageBitmap()
            } catch (_: Exception) {
                null
            }
            AppEntry(
                label = label,
                packageName = info.packageName,
                icon = icon,
                isSystem = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            )
        }
        // The VPN already excludes itself via addDisallowedApplication; listing
        // it here would conflict with that bypass.
        .filter { it.packageName != context.packageName }
        .distinctBy { it.packageName }
        .sortedWith(compareBy(collator) { it.label })
}

/** Name shown on the route-policy DNS row: active custom provider or built-in preset. */
private fun activeDnsName(global: GlobalConfig): String {
    if (global.dnsProviderId.isNotBlank()) {
        global.dnsProviders.firstOrNull { it.id == global.dnsProviderId }?.name?.let { return it }
    }
    return when (global.dnsPreset) {
        "ali" -> "阿里"
        "ali-doh" -> "阿里 DoH"
        "cf" -> "Cloudflare"
        "cf-doh" -> "Cloudflare DoH"
        else -> "系统"
    }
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

/** An installed-app row: icon, name, package caption and a trailing checkmark. */
@OptIn(ExperimentalCupertinoApi::class)
private fun LazySectionScope.appRow(
    app: AppEntry,
    maxTextWidth: Dp,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    link(
        onClick = { onCheckedChange(!checked) },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (app.icon != null) {
                    Image(
                        bitmap = app.icon,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                    )
                } else {
                    Spacer(Modifier.size(32.dp))
                }
                Spacer(Modifier.size(10.dp))
                androidx.compose.foundation.layout.Column(
                    Modifier.weight(1f).widthIn(max = maxTextWidth),
                ) {
                    CupertinoText(
                        app.label,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // Two lines so packages sharing a prefix stay distinguishable.
                    CupertinoText(
                        app.packageName,
                        style = CupertinoTheme.typography.caption1.copy(
                            color = CupertinoTheme.colorScheme.secondaryLabel,
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        trailingIcon = {
            // Same footprint whether or not the row is selected, so the text
            // column never shrinks when the checkmark appears.
            Box(Modifier.width(24.dp), contentAlignment = Alignment.CenterEnd) {
                if (checked) {
                    CupertinoIcon(
                        imageVector = CupertinoIcons.Outlined.Checkmark,
                        tint = CupertinoTheme.colorScheme.accent,
                        contentDescription = "已选中",
                    )
                }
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
    draft: RoutePolicyDraft? = null,
    onDraftChange: (RoutePolicyDraft) -> Unit = {},
    onNavigate: (String) -> Unit = {},
    onRegisterSave: ((() -> Unit) -> Unit)? = null,
) {
    val config by vm.config.collectAsState()
    val context = LocalContext.current
    val haptic = rememberSwitchHaptic()

    // Staged values: the persisted config is untouched until Save. They are
    // mirrored to MainScreen so leaving for DNS and coming back keeps them.
    val initial = draft ?: RoutePolicyDraft(
        routeMode = config.routeMode,
        domainResolution = config.domainResolution,
        whitelist = config.appWhitelist,
        blacklist = config.appBlacklist,
        routeAds = config.global.routeAds,
    )
    var routeMode by remember { mutableStateOf(initial.routeMode) }
    var domainResolution by remember { mutableStateOf(initial.domainResolution) }
    var whitelist by remember { mutableStateOf(initial.whitelist) }
    var blacklist by remember { mutableStateOf(initial.blacklist) }
    var routeAds by remember { mutableStateOf(initial.routeAds) }
    var query by remember { mutableStateOf(initial.query) }
    // Display-only preference; not persisted in the config model.
    var showAndroidSystemApps by remember { mutableStateOf(initial.showAndroidSystemApps) }

    LaunchedEffect(routeMode, domainResolution, whitelist, blacklist, routeAds, query, showAndroidSystemApps) {
        onDraftChange(
            RoutePolicyDraft(
                routeMode, domainResolution, whitelist, blacklist, routeAds,
                query, showAndroidSystemApps,
            ),
        )
    }
    // Measured on the AVD: card margin 18dp + row inset 19dp per side. The
    // remaining width is split by the icon, gap and fixed checkmark slot.
    val appTextMaxWidth = LocalConfiguration.current.screenWidthDp.dp -
        18.dp * 2 - 19.dp * 2 - 32.dp - 10.dp - 24.dp

    // Enumerating all packages + loading icons is expensive; do it off the main
    // thread so opening this page stays responsive. The list appears once loaded.
    val apps by produceState(initialValue = emptyList<AppEntry>(), context) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            loadInstalledApps(context)
        }
    }
    val destMode = routeMode == "dest-whitelist" || routeMode == "dest-blacklist"
    val selectedApps = if (routeMode == "app-whitelist") whitelist else blacklist
    val keyword = query.trim()
    fun matches(app: AppEntry) = keyword.isBlank() ||
        app.label.contains(keyword, ignoreCase = true) ||
        app.packageName.contains(keyword, ignoreCase = true)
    val thirdPartyApps = apps.filter { !it.isSystem && matches(it) }
    val systemApps = apps.filter { it.isSystem && matches(it) }

    fun save() {
        vm.saveRoutePolicy(routeMode, domainResolution, whitelist, blacklist, routeAds)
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
                    placeholder = { CupertinoText("搜索 App") },
                    // The field has its own ~18dp inset; no extra horizontal
                    // padding so its edges line up with the section cards.
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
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
                link(
                    onClick = { onNavigate("dns") },
                    title = { CupertinoText("DNS 预设") },
                    caption = { CupertinoText(activeDnsName(config.global)) },
                )
            }
            groupNote("域名解析策略仅对名单外的域名生效；名单内的域名始终不会解析为 IP。")
            section {
                switch(
                    checked = routeAds,
                    onCheckedChange = { haptic(); routeAds = it },
                    title = { CupertinoText("去广告") },
                )
            }
        } else {
            val isWhitelist = routeMode == "app-whitelist"
            val listTitle = if (isWhitelist) {
                "App 白名单 (${selectedApps.size})"
            } else {
                "App 黑名单 (${selectedApps.size})"
            }
            val systemTitle = if (isWhitelist) "白名单 - 系统 App" else "黑名单 - 系统 App"
            // sectionTitle() uppercases "App"; keep the caption text as typed.
            section(title = {
                CupertinoText(
                    listTitle,
                    style = CupertinoTheme.typography.footnote.copy(
                        color = CupertinoTheme.colorScheme.secondaryLabel,
                    ),
                )
            }) {
                thirdPartyApps.forEach { app ->
                    appRow(
                        app = app,
                        maxTextWidth = appTextMaxWidth,
                        checked = app.packageName in selectedApps,
                        onCheckedChange = { checked ->
                            val next = if (checked) selectedApps + app.packageName else selectedApps - app.packageName
                            if (isWhitelist) whitelist = next else blacklist = next
                        },
                    )
                }
            }
            section(title = {
                CupertinoText(
                    systemTitle,
                    style = CupertinoTheme.typography.footnote.copy(
                        color = CupertinoTheme.colorScheme.secondaryLabel,
                    ),
                )
            }) {
                switch(
                    checked = showAndroidSystemApps,
                    onCheckedChange = { checked ->
                        showAndroidSystemApps = checked
                        // AC: only com.android.* packages are hidden by this switch;
                        // clear only those from the selection, not all system apps.
                        if (!checked) {
                            val hiddenPackages = apps
                                .filter { it.packageName.startsWith("com.android.") }
                                .map { it.packageName }
                                .toSet()
                            if (isWhitelist) whitelist = whitelist - hiddenPackages
                            else blacklist = blacklist - hiddenPackages
                        }
                    },
                    title = { CupertinoText("显示安卓系统 App") },
                )
                // AC: the switch hides only packages starting with "com.android.".
                // Other preinstalled system apps (e.g. com.google.*) stay visible.
                systemApps
                    .filter { showAndroidSystemApps || !it.packageName.startsWith("com.android.") }
                    .forEach { app ->
                    appRow(
                        app = app,
                        maxTextWidth = appTextMaxWidth,
                        checked = app.packageName in selectedApps,
                        onCheckedChange = { checked ->
                            val next = if (checked) selectedApps + app.packageName else selectedApps - app.packageName
                            if (isWhitelist) whitelist = next else blacklist = next
                        },
                    )
                }
            }
        }
    }
}

/** An action row without the navigation chevron that `link` adds by default. */
@OptIn(ExperimentalCupertinoApi::class)
private fun LazySectionScope.actionRow(label: String, color: Color = Color.Unspecified, onClick: () -> Unit) {
    item { padding ->
        Row(
            modifier = Modifier
                .padding(padding)
                .fillMaxWidth()
                .clickable(onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CupertinoText(label, color = color)
        }
    }
}

/** Editor for one custom DNS provider. Save/delete are wired by MainScreen. */
@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun DnsProviderEditPage(
    draft: DnsProviderConfig,
    bottomPadding: Dp,
    onDraftChange: (DnsProviderConfig) -> Unit,
    onSave: (DnsProviderConfig) -> Unit,
    onDelete: () -> Unit,
    onRegisterSave: ((() -> Unit) -> Unit)? = null,
) {
    val overscroll = rememberCupertinoOverscrollEffect()
    var error by remember { mutableStateOf<String?>(null) }

    fun save() {
        if (draft.addresses.isEmpty() || draft.addresses.any { it.isBlank() }) {
            error = "请填写至少一个 DNS 地址"
            return
        }
        onSave(draft)
    }

    LaunchedEffect(draft) {
        error = null
        onRegisterSave?.invoke({ save() })
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .cupertinoOverscroll(overscroll),
        contentPadding = PaddingValues(bottom = bottomPadding),
        overscrollEffect = overscroll,
    ) {
        section(title = { CupertinoText("服务商信息".sectionTitle()) }) {
            labeledField("名称", draft.name, placeholder = "自定义 DNS") {
                onDraftChange(draft.copy(name = it))
            }
        }

        section {
            if (error != null) labeledRow("错误", error ?: "")
        }

        section(title = { CupertinoText("类型".sectionTitle()) }) {
            DNS_PROVIDER_TYPES.forEach { (label, value) ->
                radioRow(label = label, selected = draft.type == value) {
                    onDraftChange(draft.copy(type = value))
                }
            }
        }

        section(title = { CupertinoText("地址".sectionTitle()) }) {
            draft.addresses.forEachIndexed { index, address ->
                item { padding ->
                    Row(
                        modifier = Modifier.padding(padding).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CupertinoTextField(
                            value = address,
                            onValueChange = { new ->
                                val next = draft.addresses.toMutableList()
                                next[index] = new
                                onDraftChange(draft.copy(addresses = next))
                            },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                        )
                        CupertinoIconButton(onClick = {
                            onDraftChange(draft.copy(addresses = draft.addresses.filterIndexed { i, _ -> i != index }))
                        }) {
                            CupertinoIcon(
                                imageVector = CupertinoIcons.Outlined.Trash,
                                contentDescription = "删除地址",
                            )
                        }
                    }
                }
            }
            actionRow("添加地址") {
                onDraftChange(draft.copy(addresses = draft.addresses + ""))
            }
        }

        section {
            actionRow("删除服务商", color = Color(0xFFFF3B30), onClick = onDelete)
        }
    }
}
