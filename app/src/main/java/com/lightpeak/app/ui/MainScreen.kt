package com.lightpeak.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.lightpeak.app.data.newId
import com.lightpeak.app.vm.MainViewModel
import kotlinx.coroutines.launch
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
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
import io.github.robinpcrd.cupertino.destructive
import io.github.robinpcrd.cupertino.icons.CupertinoIcons
import io.github.robinpcrd.cupertino.icons.filled.Bell
import io.github.robinpcrd.cupertino.icons.outlined.CheckmarkCircle
import io.github.robinpcrd.cupertino.icons.filled.House
import io.github.robinpcrd.cupertino.icons.filled.PersonCropSquare
import io.github.robinpcrd.cupertino.icons.outlined.ChevronBackward
import io.github.robinpcrd.cupertino.icons.outlined.Ellipsis
import io.github.robinpcrd.cupertino.icons.outlined.Plus
import io.github.robinpcrd.cupertino.icons.outlined.WrenchAndScrewdriver
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

data class NavRoute(val kind: String = "", val id: String? = null, val index: Int = -1)

data class MenuActionSpec(
    val label: String,
    val selected: Boolean? = null,
    val destructive: Boolean = false,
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
    val titles = listOf("全局", "服务器", "订阅", "策略")
    val icons = listOf(
        CupertinoIcons.Filled.House,
        CupertinoIcons.Filled.PersonCropSquare,
        CupertinoIcons.Filled.Bell,
        CupertinoIcons.Outlined.WrenchAndScrewdriver,
    )
    var route by remember { mutableStateOf(NavRoute()) }
    var choice by remember { mutableStateOf<ChoiceSpec?>(null) }
    val title = when (route.kind) {
        "" -> titles[vm.selectedTab.value]
        "logs" -> "日志"
        "domain" -> "域名策略"
        "dns" -> "DNS 预设"
        "server-edit" -> "编辑服务器"
        "subscription-edit" -> "编辑订阅"
        "policy-edit" -> "编辑规则"
        "choice" -> choice?.title ?: "选择"
        else -> titles[vm.selectedTab.value]
    }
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
    var choiceReturnRoute by remember { mutableStateOf(NavRoute()) }
    // The compact back button shows where we are returning to, not the current tab.
    val backTitle = if (route.kind == "choice") {
        when (choiceReturnRoute.kind) {
            "server-edit" -> "编辑服务器"
            "policy-edit" -> "编辑规则"
            else -> titles[vm.selectedTab.value]
        }
    } else {
        titles[vm.selectedTab.value]
    }
    val back: () -> Unit = {
        route = NavRoute()
        menuActions = emptyList()
        menuExpanded = false
        editSaveAction = null
        topBarActions = emptyList()
        pendingDestructive = null
        choice = null
        serverDraft = null
        policyDraft = null
    }
    // A choice page is a push on top of an edit page: go back to that edit page and
    // keep its draft, instead of unwinding all the way to the tab root.
    val navigateBack: () -> Unit = {
        if (route.kind == "choice") {
            route = choiceReturnRoute
            choice = null
        } else {
            back()
        }
    }
    // Each route owns its own menu/top-bar state; never let a previous screen's UI leak through.
    LaunchedEffect(route) {
        topBarActions = emptyList()
        menuExpanded = false
        pendingDestructive = null
    }
    // Hardware/system back must navigate back from a sub-page instead of exiting the app.
    BackHandler(enabled = pendingDestructive == null && route.kind.isNotEmpty()) {
        navigateBack()
    }

    val glassColor = CupertinoTheme.colorScheme.tertiarySystemBackground.copy(alpha = 0.72f)
    val hazeState = rememberHazeState()

    CupertinoScaffold(
        modifier = Modifier.hazeSource(hazeState),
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
                                            imageVector = CupertinoIcons.Outlined.CheckmarkCircle,
                                            tint = CupertinoTheme.colorScheme.accent,
                                        contentDescription = null,
                                            modifier = Modifier.size(12.dp),
                                        )
                                    },
                                    title = { CupertinoText(spec.label) },
                                )
                            } else {
                                MenuAction(
                                    onClick = {
                                        if (spec.destructive) pendingDestructive = spec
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
                    if (route.kind.isNotEmpty()) {
                        CupertinoNavigateBackButton(
                            onClick = navigateBack,
                            modifier = Modifier.padding(start = 8.dp),
                        ) {
                            CupertinoText(backTitle)
                        }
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
                    } else if (route.kind in listOf("server-edit", "subscription-edit", "policy-edit") &&
                        editSaveAction != null
                    ) {
                        CupertinoButton(
                            onClick = { editSaveAction?.invoke() },
                            colors = CupertinoButtonDefaults.plainButtonColors(),
                        ) { CupertinoText("保存") }
                    } else if (route.kind.isEmpty()) {
                        Row {
                            when (vm.selectedTab.value) {
                                1 -> CupertinoIconButton(onClick = { route = NavRoute("server-edit", id = newId()) }) {
                                    CupertinoIcon(CupertinoIcons.Outlined.Plus, contentDescription = "新增服务器")
                                }
                                2 -> CupertinoIconButton(onClick = { route = NavRoute("subscription-edit", id = newId()) }) {
                                    CupertinoIcon(CupertinoIcons.Outlined.Plus, contentDescription = "新增订阅")
                                }
                                3 -> CupertinoIconButton(onClick = { route = NavRoute("policy-edit", index = -1) }) {
                                    CupertinoIcon(CupertinoIcons.Outlined.Plus, contentDescription = "新增规则")
                                }
                            }
                        }
                    }
                    // The overflow menu always lives at the trailing edge of the bar,
                    // on every screen, so it never jumps between left and right.
                    if (menuActions.isNotEmpty()) {
                        MoreMenu()
                    }
                },
            )
        },
        bottomBar = {
            CupertinoNavigationBar(
                modifier = Modifier.hazeEffect(hazeState) {},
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
                            route = NavRoute()
                            menuActions = emptyList()
                            menuExpanded = false
                            coroutineScope.launch { listState.scrollToItem(0) }
                            editSaveAction = null
                            topBarActions = emptyList()
                            pendingDestructive = null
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
                    message = { CupertinoText("${spec.label}\n此操作不可撤销") },
                ) {
                    destructive(onClick = {
                        spec.onClick()
                        pendingDestructive = null
                    }) { CupertinoText("确认") }
                    cancel(onClick = { pendingDestructive = null }) { CupertinoText("取消") }
                }
            }
            AnimatedContent(
                targetState = route,
                transitionSpec = {
                    val enter = slideInHorizontally(animationSpec = tween(350)) { fullWidth ->
                        if (targetState.kind.isEmpty()) -fullWidth / 4 else fullWidth
                    } + fadeIn(animationSpec = tween(350))
                    val exit = slideOutHorizontally(animationSpec = tween(350)) { fullWidth ->
                        if (targetState.kind.isEmpty()) fullWidth else -fullWidth / 4
                    } + fadeOut(animationSpec = tween(350))
                    enter togetherWith exit
                },
            ) { current ->
                when (current.kind) {
                    "" -> when (vm.selectedTab.value) {
                        0 -> GlobalScreen(vm, onToggleVpn, "", listState, bottomPadding) { route = NavRoute(it) }
                        1 -> ServerScreen(vm, listState, bottomPadding, { nav -> route = nav }, { menuActions = it }) { topBarActions = it }
                        2 -> SubscriptionScreen(vm, listState, bottomPadding, { nav -> route = nav }, { menuActions = it }) { topBarActions = it }
                        3 -> PolicyScreen(vm, listState, bottomPadding, { nav -> route = nav }, { menuActions = it }) { topBarActions = it }
                    }
                    "logs" -> LogScreen(vm, listState, bottomPadding) { menuActions = it }
                    "domain", "dns" -> GlobalScreen(vm, onToggleVpn, current.kind, listState, bottomPadding) { route = NavRoute(it) }
                    "server-edit" -> ServerEditScreen(
                        vm, current.id ?: "", serverDraft, { serverDraft = it }, bottomPadding, back,
                        { editSaveAction = it },
                        { spec -> choice = spec; choiceReturnRoute = current; route = NavRoute("choice") },
                    )
                    "subscription-edit" -> SubscriptionEditScreen(vm, current.id ?: "", bottomPadding, back) { editSaveAction = it }
                    "policy-edit" -> PolicyEditScreen(
                        vm, current.index, policyDraft, { policyDraft = it }, bottomPadding, back,
                        { editSaveAction = it },
                        { spec -> choice = spec; choiceReturnRoute = current; route = NavRoute("choice") },
                    )
                    "choice" -> choice?.let { spec ->
                        ChoicePage(
                            spec, bottomPadding,
                            onSelected = { value ->
                                spec.onSelect(value)
                                route = choiceReturnRoute
                                choice = null
                            },
                        )
                    }
                    else -> GlobalScreen(vm, onToggleVpn, "", listState, bottomPadding) { route = NavRoute(it) }
                }
            }
        }
    }
}
