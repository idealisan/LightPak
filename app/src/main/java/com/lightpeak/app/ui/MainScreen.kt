package com.lightpeak.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.lightpeak.app.data.DnsProviderConfig
import com.lightpeak.app.data.newId
import com.lightpeak.app.vm.MainViewModel
import kotlinx.coroutines.launch
import io.github.robinpcrd.cupertino.CupertinoScaffold
import io.github.robinpcrd.cupertino.CupertinoAlertDialog
import io.github.robinpcrd.cupertino.CupertinoButton
import io.github.robinpcrd.cupertino.CupertinoButtonDefaults
import io.github.robinpcrd.cupertino.CupertinoDropdownMenu
import io.github.robinpcrd.cupertino.CupertinoDropdownMenuDefaults
import io.github.robinpcrd.cupertino.CupertinoIcon
import io.github.robinpcrd.cupertino.CupertinoIconButton
import io.github.robinpcrd.cupertino.CupertinoNavigateBackButton
import io.github.robinpcrd.cupertino.CupertinoNavigationBar
import io.github.robinpcrd.cupertino.CupertinoNavigationBarItem
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.CupertinoTopAppBar
import io.github.robinpcrd.cupertino.CupertinoTopAppBarDefaults
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.MenuAction
import io.github.robinpcrd.cupertino.MenuPickerAction
import io.github.robinpcrd.cupertino.cancel
import io.github.robinpcrd.cupertino.default
import io.github.robinpcrd.cupertino.destructive
import io.github.robinpcrd.cupertino.icons.CupertinoIcons
import io.github.robinpcrd.cupertino.icons.filled.Bell
import io.github.robinpcrd.cupertino.icons.outlined.Checkmark
import io.github.robinpcrd.cupertino.icons.filled.House
import io.github.robinpcrd.cupertino.icons.filled.PersonCropSquare
import io.github.robinpcrd.cupertino.icons.outlined.ChevronBackward
import io.github.robinpcrd.cupertino.icons.outlined.Ellipsis
import io.github.robinpcrd.cupertino.icons.outlined.Plus
import io.github.robinpcrd.cupertino.icons.outlined.WrenchAndScrewdriver
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

data class NavRoute(
    val kind: String = "",
    val id: String? = null,
    val index: Int = -1,
    // Choice pages carry their spec in the route itself so a single stack is the
    // only source of truth for navigation depth and back destinations.
    val choice: ChoiceSpec? = null,
)

private data class NavEntry(val route: NavRoute, val depth: Int)

data class MenuActionSpec(
    val label: String,
    val selected: Boolean? = null,
    val destructive: Boolean = false,
    // The action already shows its own alert (e.g. active-node deletion).
    val skipConfirm: Boolean = false,
    val onClick: () -> Unit,
)

/** A text button rendered directly in the top app bar (e.g. select-all / done). */
data class TopBarActionSpec(
    val label: String,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun MainScreen(vm: MainViewModel, onToggleVpn: () -> Unit) {
    // Room's first emission is async; don't render list screens with an empty
    // config on the very first frame (that flashes "还没有服务器/订阅").
    val configLoaded by vm.configLoaded.collectAsState()
    val titles = listOf("全局", "服务器", "订阅", "策略")
    val icons = listOf(
        CupertinoIcons.Filled.House,
        CupertinoIcons.Filled.PersonCropSquare,
        CupertinoIcons.Filled.Bell,
        CupertinoIcons.Outlined.WrenchAndScrewdriver,
    )
    // Explicit back stack: the last entry is the visible page, previous entries
    // are exactly where every "back" affordance must return to. No separate
    // return-route variables, no screen-specific back behaviour.
    var stack by remember { mutableStateOf(listOf(NavRoute())) }
    val route = stack.last()
    fun titleFor(entry: NavRoute): String = when (entry.kind) {
        "" -> titles[vm.selectedTab.value]
        "logs" -> "日志"
        "group-filter" -> "订阅分组"
        "route-policy" -> "路由策略"
        "domain" -> "域名策略"
        "dns" -> "DNS 预设"
        "dns-edit" -> "编辑自定义 DNS"
        "server-edit" -> "编辑服务器"
        "subscription-edit" -> "编辑订阅"
        "policy-edit" -> "编辑规则"
        "choice" -> entry.choice?.title ?: "选择"
        else -> titles[vm.selectedTab.value]
    }
    val title = titleFor(route)
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var menuActions by remember { mutableStateOf<List<MenuActionSpec>>(emptyList()) }
    var menuExpanded by remember { mutableStateOf(false) }
    var editSaveAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var topBarActions by remember { mutableStateOf<List<TopBarActionSpec>>(emptyList()) }
    var pendingDestructive by remember { mutableStateOf<MenuActionSpec?>(null) }
    // Drafts live in MainScreen so they survive the edit page leaving the
    // composition when a choice page is pushed on top.
    var serverDraft by remember { mutableStateOf<com.lightpeak.app.data.ServerConfig?>(null) }
    var policyDraft by remember { mutableStateOf<com.lightpeak.app.data.PolicyConfig?>(null) }
    var dnsProviderDraft by remember { mutableStateOf<DnsProviderConfig?>(null) }
    var routePolicyDraft by remember { mutableStateOf<RoutePolicyDraft?>(null) }
    // Selection is staged here: rows only move the checkmark, the top-bar Save
    // button applies it. Back discards it.
    var choicePending by remember { mutableStateOf<String?>(null) }
    fun choiceSpecFor(kind: String): ChoiceSpec = when (kind) {
        "domain" -> ChoiceSpec(
            title = "域名策略",
            options = listOf("原样使用" to "asis", "未匹配时解析为 IP" to "ipifnonmatch"),
            // domainResolution is the single source of truth; domainStrategy is
            // derived from it in the VM (qa-vm).
            current = if (vm.config.value.domainResolution == "resolve") "ipifnonmatch" else "asis",
            onSelect = { value -> vm.setDomainResolution(if (value == "ipifnonmatch") "resolve" else "none") },
        )
        "dns" -> ChoiceSpec(
            title = "DNS 预设",
            options = listOf(
                "系统" to "system",
                "阿里" to "ali",
                "阿里 DoH" to "ali-doh",
                "Cloudflare" to "cf",
                "Cloudflare DoH" to "cf-doh",
            ),
            current = vm.config.value.global.dnsPreset,
            onSelect = { value -> vm.updateGlobal { cfg -> cfg.copy(dnsPreset = value) } },
        )
        else -> ChoiceSpec("选择", emptyList(), "") {}
    }

    fun push(next: NavRoute) {
        stack = stack + next
        menuExpanded = false
        pendingDestructive = null
        topBarActions = emptyList()
    }

    /** Pop exactly one level. All back affordances (top bar, system) use this. */
    fun pop() {
        if (stack.size <= 1) return
        stack = stack.dropLast(1)
        menuExpanded = false
        pendingDestructive = null
        topBarActions = emptyList()
        choicePending = null
        if (stack.size == 1) {
            editSaveAction = null
            menuActions = emptyList()
            serverDraft = null
            policyDraft = null
            dnsProviderDraft = null
            routePolicyDraft = null
        }
    }

    /** Discard the whole stack, e.g. after saving/deleting or switching tabs. */
    fun popToRoot() {
        stack = listOf(NavRoute())
        menuActions = emptyList()
        menuExpanded = false
        editSaveAction = null
        topBarActions = emptyList()
        pendingDestructive = null
        serverDraft = null
        policyDraft = null
        dnsProviderDraft = null
        routePolicyDraft = null
        choicePending = null
    }

    /** Apply the staged DNS selection. Custom ids carry the "custom:" prefix. */
    fun applyDnsSelection(value: String) {
        if (value.startsWith("custom:")) {
            val id = value.removePrefix("custom:")
            val provider = vm.config.value.global.dnsProviders.firstOrNull { it.id == id }
            if (provider != null) {
                vm.updateGlobal { g ->
                    g.copy(
                        dnsPreset = "custom",
                        dnsProviderId = id,
                        dnsCustom = provider.addresses.joinToString(","),
                    )
                }
            }
        } else {
            vm.updateGlobal { g ->
                g.copy(dnsPreset = value, dnsProviderId = "", dnsCustom = "")
            }
        }
    }

    fun saveDnsProvider(provider: DnsProviderConfig) {
        val staged = choicePending
        vm.updateGlobal { g ->
            val updated = if (g.dnsProviders.any { it.id == provider.id }) {
                g.dnsProviders.map { if (it.id == provider.id) provider else it }
            } else {
                g.dnsProviders + provider
            }
            val custom = if (g.dnsProviderId == provider.id) {
                provider.addresses.joinToString(",")
            } else {
                g.dnsCustom
            }
            g.copy(dnsProviders = updated, dnsCustom = custom)
        }
        pop()
        choicePending = staged
    }

    fun deleteDnsProvider(id: String) {
        // pop() clears the staged value, so restore the fallback afterwards.
        val staged = if (choicePending == "custom:$id") "system" else choicePending
        vm.updateGlobal { g ->
            val wasActive = g.dnsProviderId == id
            g.copy(
                dnsProviders = g.dnsProviders.filterNot { it.id == id },
                dnsProviderId = if (wasActive) "" else g.dnsProviderId,
                dnsPreset = if (wasActive) "system" else g.dnsPreset,
                dnsCustom = if (wasActive) "" else g.dnsCustom,
            )
        }
        pop()
        choicePending = staged
    }

    /** DNS preset page extras: add button, custom provider rows with edit chevrons. */
    fun dnsExtras(): ChoiceExtras {
        val global = vm.config.value.global
        val customRows = global.dnsProviders.map { provider ->
            val count = provider.addresses.size
            ChoiceExtraRow(
                label = "${provider.name.ifBlank { "自定义 DNS" }} (${if (count == 1) "1 个地址" else "$count 个地址"})",
                caption = when (provider.type) {
                    "doh" -> "DoH"
                    else -> "普通 DNS"
                },
                selected = choicePending == "custom:${provider.id}",
                onClick = { choicePending = "custom:${provider.id}" },
                onTrailingClick = {
                    dnsProviderDraft = provider
                    push(NavRoute("dns-edit", id = provider.id))
                },
            )
        }
        return ChoiceExtras(
            barAction = ChoiceBarAction("添加自定义 DNS 服务商") {
                val provider = DnsProviderConfig(id = newId(), addresses = listOf(""))
                dnsProviderDraft = provider
                push(NavRoute("dns-edit", id = provider.id))
            },
            extraSections = if (customRows.isEmpty()) emptyList() else listOf("自定义" to customRows),
        )
    }

    // Edit screens call this after save/delete/set-active, which ends the edit flow.
    val back: () -> Unit = { popToRoot() }

    // Each route owns its own menu/top-bar state; never let a previous screen's UI leak through.
    LaunchedEffect(route) {
        topBarActions = emptyList()
        menuExpanded = false
        pendingDestructive = null
    }
    // Hardware/system back pops one level instead of exiting the app.
    BackHandler(enabled = pendingDestructive == null && stack.size > 1) {
        pop()
    }

    val glassColor = CupertinoTheme.colorScheme.tertiarySystemBackground.copy(alpha = 0.72f)

    CupertinoScaffold(
        containerColor = CupertinoTheme.colorScheme.secondarySystemBackground,
        appBarsBlurAlpha = 0.3f,
        // The library's LocalNavigationTitleVisible gets stuck when a LazyColumn recycles
        // the large-title item after a long scroll. Large titles are now plain section
        // items and the compact bar title is driven by listState.isTopBarTransparent below.
        hasNavigationTitle = false,
        topBar = {
            @Composable
            fun MoreMenu(modifier: Modifier = Modifier) {
                Box(modifier = modifier) {
                    CupertinoIconButton(onClick = { menuExpanded = true }) {
                        CupertinoIcon(
                            imageVector = CupertinoIcons.Outlined.Ellipsis,
                            contentDescription = "更多操作",
                        )
                    }
                    CupertinoDropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        modifier = Modifier.border(
                            width = 1.dp,
                            color = CupertinoTheme.colorScheme.separator.copy(alpha = 0.25f),
                            shape = RoundedCornerShape(12.dp),
                        ),
                        elevation = 4.dp,
                    ) {
                        menuActions.forEach { spec ->
                            if (spec.selected != null) {
                                MenuPickerAction(
                                    isSelected = spec.selected!!,
                                    onClick = {
                                        spec.onClick()
                                        menuExpanded = false
                                    },
                                    selectionIcon = {
                                        CupertinoIcon(
                                            imageVector = CupertinoIcons.Outlined.Checkmark,
                                            tint = CupertinoTheme.colorScheme.accent,
                                            contentDescription = "已选中",
                                            modifier = Modifier.size(12.dp),
                                        )
                                    },
                                    title = { CupertinoText(spec.label) },
                                )
                            } else {
                                MenuAction(
                                    onClick = {
                                        if (spec.destructive && !spec.skipConfirm) pendingDestructive = spec
                                        else spec.onClick()
                                        menuExpanded = false
                                    },
                                    contentColor = if (spec.destructive) Color(0xFFFF3B30) else Color.Unspecified,
                                    title = { CupertinoText(spec.label) },
                                )
                            }
                        }
                    }
                }
            }

            CupertinoTopAppBar(
                // Plain top bar title (no large title): always visible.
                title = { CupertinoText(title) },
                navigationIcon = {
                    if (stack.size > 1) {
                        CupertinoNavigateBackButton(
                            onClick = { pop() },
                            modifier = Modifier.padding(start = 8.dp),
                        ) {
                            CupertinoText(titleFor(stack[stack.size - 2]))
                        }
                    } else if (menuActions.isNotEmpty()) {
                        MoreMenu(Modifier.padding(start = 8.dp))
                    }
                },
                isTranslucent = false,
                isTransparent = false,
                divider = {},
                colors = CupertinoTopAppBarDefaults.topAppBarColors(containerColor = glassColor),
                actions = {
                    if (topBarActions.isNotEmpty() && route.kind.isEmpty()) {
                        Row {
                            topBarActions.forEach { spec ->
                                CupertinoButton(
                                    onClick = {
                                        if (spec.destructive) {
                                            pendingDestructive = MenuActionSpec(
                                                label = spec.label,
                                                destructive = true,
                                            ) { spec.onClick() }
                                        } else {
                                            spec.onClick()
                                        }
                                    },
                                    colors = CupertinoButtonDefaults.plainButtonColors(),
                                ) { CupertinoText(spec.label) }
                            }
                        }
                    } else if (route.kind in listOf(
                        "server-edit", "subscription-edit", "policy-edit",
                        "group-filter", "route-policy", "dns-edit",
                    ) && editSaveAction != null
                    ) {
                        CupertinoButton(
                            onClick = { editSaveAction?.invoke() },
                            colors = CupertinoButtonDefaults.plainButtonColors(),
                        ) { CupertinoText("保存") }
                    } else if (route.kind in listOf("choice", "domain", "dns") && choicePending != null) {
                        // Saving is the only way to apply a staged selection. Back discards it.
                        CupertinoButton(
                            onClick = {
                                val value = choicePending ?: ""
                                when (route.kind) {
                                    "dns" -> applyDnsSelection(value)
                                    "choice" -> route.choice?.onSelect?.invoke(value)
                                    "domain" -> choiceSpecFor("domain").onSelect(value)
                                }
                                pop()
                            },
                            colors = CupertinoButtonDefaults.plainButtonColors(),
                        ) { CupertinoText("保存") }
                    } else if (route.kind.isEmpty()) {
                        Row {
                            when (vm.selectedTab.value) {
                                1 -> CupertinoIconButton(onClick = { push(NavRoute("server-edit", id = newId())) }) {
                                    CupertinoIcon(CupertinoIcons.Outlined.Plus, contentDescription = "新增服务器")
                                }
                                2 -> CupertinoIconButton(onClick = { push(NavRoute("subscription-edit", id = newId())) }) {
                                    CupertinoIcon(CupertinoIcons.Outlined.Plus, contentDescription = "新增订阅")
                                }
                                3 -> CupertinoIconButton(onClick = { push(NavRoute("policy-edit", index = -1)) }) {
                                    CupertinoIcon(CupertinoIcons.Outlined.Plus, contentDescription = "新增规则")
                                }
                            }
                        }
                    } else if (route.kind == "logs" && menuActions.isNotEmpty()) {
                        MoreMenu()
                    }
                },
            )
        },
        bottomBar = {
            CupertinoNavigationBar(
                isTranslucent = false,
                isTransparent = false,
                divider = {},
                containerColor = glassColor,
            ) {
                titles.forEachIndexed { index, tab ->
                    CupertinoNavigationBarItem(
                        selected = route.kind.isEmpty() && vm.selectedTab.value == index,
                        onClick = {
                            vm.selectedTab.value = index
                            popToRoot()
                            coroutineScope.launch { listState.scrollToItem(0) }
                        },
                        icon = {
                            CupertinoIcon(
                                imageVector = icons[index],
                                contentDescription = null,
                            )
                        },
                        label = { CupertinoText(tab) },
                    )
                }
            }
        },
    ) { padding ->
        val bottomPadding: Dp = 0.dp
        Box(modifier = Modifier.padding(padding)) {
            pendingDestructive?.let { spec ->
                CupertinoAlertDialog(
                    onDismissRequest = { pendingDestructive = null },
                    title = { CupertinoText("确认操作") },
                    message = { CupertinoText(spec.label) },
                ) {
                    destructive(onClick = {
                        spec.onClick()
                        pendingDestructive = null
                    }) { CupertinoText("确认") }
                    cancel(onClick = { pendingDestructive = null }) { CupertinoText("取消") }
                }
            }
            if (vm.noServerAlert.value) {
                CupertinoAlertDialog(
                    onDismissRequest = { vm.noServerAlert.value = false },
                    title = { CupertinoText("没有可用节点") },
                    message = { CupertinoText("请先添加或导入一个节点，再开启 VPN 或端口代理。") },
                ) {
                    default(onClick = { vm.noServerAlert.value = false }) { CupertinoText("知道了") }
                }
            }
            if (vm.pendingServerDeleteIds.value.isNotEmpty()) {
                CupertinoAlertDialog(
                    onDismissRequest = { vm.cancelRemoveServers() },
                    title = { CupertinoText("删除当前节点") },
                    message = { CupertinoText("删除活跃节点会同时关闭 VPN 和端口代理。确认删除？") },
                ) {
                    destructive(onClick = {
                        vm.confirmRemoveServers()
                        popToRoot()
                    }) { CupertinoText("删除") }
                    cancel(onClick = { vm.cancelRemoveServers() }) { CupertinoText("取消") }
                }
            }
            if (vm.pendingSubscriptionDeleteIds.value.isNotEmpty()) {
                CupertinoAlertDialog(
                    onDismissRequest = { vm.cancelRemoveSubscriptions() },
                    title = { CupertinoText("删除订阅") },
                    message = { CupertinoText("删除订阅会同时移除其导入的节点，VPN 和端口代理将关闭。确认删除？") },
                ) {
                    destructive(onClick = {
                        vm.confirmRemoveSubscriptions()
                        popToRoot()
                    }) { CupertinoText("删除") }
                    cancel(onClick = { vm.cancelRemoveSubscriptions() }) { CupertinoText("取消") }
                }
            }
            // Room's first emission is still pending; skip list rendering.
            if (!configLoaded) return@Box
            AnimatedContent(
                targetState = NavEntry(route, stack.size),
                transitionSpec = {
                    // Direction comes from stack depth so popping from a choice
                    // page back to an edit page animates like a real pop.
                    val pushing = targetState.depth > initialState.depth
                    val enter = slideInHorizontally(animationSpec = tween(350)) { fullWidth ->
                        if (pushing) fullWidth else -fullWidth / 4
                    } + fadeIn(animationSpec = tween(350))
                    val exit = slideOutHorizontally(animationSpec = tween(350)) { fullWidth ->
                        if (pushing) -fullWidth / 4 else fullWidth
                    } + fadeOut(animationSpec = tween(350))
                    enter togetherWith exit
                },
            ) { entry ->
                val current = entry.route
                when (current.kind) {
                    "" -> when (vm.selectedTab.value) {
                        0 -> GlobalScreen(vm, onToggleVpn, listState, bottomPadding) { name ->
                            if (name == "domain" || name == "dns") {
                                val g = vm.config.value.global
                                choicePending = if (name == "dns" && g.dnsProviderId.isNotBlank()) {
                                    "custom:${g.dnsProviderId}"
                                } else {
                                    choiceSpecFor(name).current
                                }
                            }
                            push(NavRoute(name))
                        }
                        1 -> ServerScreen(vm, listState, bottomPadding, { nav -> push(nav) }, { menuActions = it }) { topBarActions = it }
                        2 -> SubscriptionScreen(vm, listState, bottomPadding, { nav -> push(nav) }, { menuActions = it }) { topBarActions = it }
                        3 -> PolicyScreen(vm, listState, bottomPadding, { nav -> push(nav) }, { menuActions = it }) { topBarActions = it }
                    }
                    "logs" -> LogScreen(vm, listState, bottomPadding) { menuActions = it }
                    "group-filter" -> GroupFilterPage(vm, bottomPadding, { pop() }) { editSaveAction = it }
                    "route-policy" -> RoutePolicyPage(
                        vm, bottomPadding, { pop() },
                        draft = routePolicyDraft,
                        onDraftChange = { routePolicyDraft = it },
                        onNavigate = { name ->
                            if (name == "dns") {
                                val g = vm.config.value.global
                                choicePending = if (g.dnsProviderId.isNotBlank()) {
                                    "custom:${g.dnsProviderId}"
                                } else {
                                    g.dnsPreset
                                }
                            }
                            push(NavRoute(name))
                        },
                    ) { editSaveAction = it }
                    "domain" -> {
                        val spec = choiceSpecFor("domain")
                        ChoicePage(spec, choicePending ?: spec.current, bottomPadding, onPendingChange = { choicePending = it })
                    }
                    "dns" -> {
                        val spec = choiceSpecFor("dns")
                        ChoicePage(
                            spec, choicePending ?: spec.current, bottomPadding,
                            onPendingChange = { choicePending = it },
                            extras = dnsExtras(),
                        )
                    }
                    "dns-edit" -> DnsProviderEditPage(
                        dnsProviderDraft ?: DnsProviderConfig(),
                        bottomPadding,
                        { dnsProviderDraft = it },
                        { saveDnsProvider(it) },
                        { current.id?.let { id ->
                            val inUse = vm.config.value.global.dnsProviderId == id
                            pendingDestructive = MenuActionSpec(
                                label = if (inUse) {
                                    "该服务商正在使用，删除后将恢复为系统 DNS。确认删除？"
                                } else {
                                    "确认删除该 DNS 服务商？"
                                },
                                destructive = true,
                            ) { deleteDnsProvider(id) }
                        } },
                    ) { editSaveAction = it }
                    "server-edit" -> ServerEditScreen(
                        vm, current.id ?: "", serverDraft, { serverDraft = it }, bottomPadding, back,
                        { editSaveAction = it },
                        { spec -> choicePending = spec.current; push(NavRoute("choice", choice = spec)) },
                    )
                    "subscription-edit" -> SubscriptionEditScreen(vm, current.id ?: "", bottomPadding, back) { editSaveAction = it }
                    "policy-edit" -> PolicyEditScreen(
                        vm, current.index, policyDraft, { policyDraft = it }, bottomPadding, back,
                        { editSaveAction = it },
                        { spec -> choicePending = spec.current; push(NavRoute("choice", choice = spec)) },
                    )
                    "choice" -> current.choice?.let { spec ->
                        ChoicePage(spec, choicePending ?: spec.current, bottomPadding, onPendingChange = { choicePending = it })
                    }
                    else -> GlobalScreen(vm, onToggleVpn, listState, bottomPadding) { push(NavRoute(it)) }
                }
            }
        }
    }
}
