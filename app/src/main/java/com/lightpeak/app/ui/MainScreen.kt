package com.lightpeak.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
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
import io.github.robinpcrd.cupertino.MenuSection
import io.github.robinpcrd.cupertino.cancel
import io.github.robinpcrd.cupertino.destructive
import io.github.robinpcrd.cupertino.icons.CupertinoIcons
import io.github.robinpcrd.cupertino.icons.filled.Bell
import io.github.robinpcrd.cupertino.icons.filled.House
import io.github.robinpcrd.cupertino.icons.filled.PersonCropSquare
import io.github.robinpcrd.cupertino.icons.outlined.ChevronBackward
import io.github.robinpcrd.cupertino.icons.outlined.Ellipsis
import io.github.robinpcrd.cupertino.icons.outlined.ListBullet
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

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun MainScreen(vm: MainViewModel, onToggleVpn: () -> Unit) {
    val titles = listOf("全局", "服务器", "订阅", "策略", "日志")
    val icons = listOf(
        CupertinoIcons.Filled.House,
        CupertinoIcons.Filled.PersonCropSquare,
        CupertinoIcons.Filled.Bell,
        CupertinoIcons.Outlined.WrenchAndScrewdriver,
        CupertinoIcons.Outlined.ListBullet,
    )
    var route by remember { mutableStateOf(NavRoute()) }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var menuActions by remember { mutableStateOf<List<MenuActionSpec>>(emptyList()) }
    var menuExpanded by remember { mutableStateOf(false) }
    var editSaveAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingDestructive by remember { mutableStateOf<MenuActionSpec?>(null) }
    val back: () -> Unit = { route = NavRoute() }
    val title = when (route.kind) {
        "" -> titles[vm.selectedTab.value]
        "domain" -> "域名策略"
        "dns" -> "DNS 预设"
        "server-edit" -> "编辑服务器"
        "subscription-edit" -> "编辑订阅"
        "policy-edit" -> "编辑规则"
        else -> titles[vm.selectedTab.value]
    }

    val glassColor = CupertinoTheme.colorScheme.tertiarySystemBackground.copy(alpha = 0.72f)
    val hazeState = rememberHazeState()

    CupertinoScaffold(
        modifier = Modifier.hazeSource(hazeState),
        containerColor = CupertinoTheme.colorScheme.secondarySystemBackground,
        appBarsBlurAlpha = 0.3f,
        hasNavigationTitle = true,
        topBar = {
            CupertinoTopAppBar(
                title = { CupertinoText(title) },
                navigationIcon = {
                    if (route.kind.isNotEmpty()) {
                        CupertinoNavigateBackButton(onClick = back) {
                            CupertinoText(titles[vm.selectedTab.value])
                        }
                    }
                },
                isTranslucent = false,
                isTransparent = false,
                divider = {},
                colors = CupertinoTopAppBarDefaults.topAppBarColors(containerColor = glassColor),
                actions = {
                    if (route.kind in listOf("server-edit", "subscription-edit", "policy-edit") &&
                        editSaveAction != null
                    ) {
                        CupertinoButton(
                            onClick = { editSaveAction?.invoke() },
                            colors = CupertinoButtonDefaults.plainButtonColors(),
                        ) { CupertinoText("保存") }
                    } else if (route.kind.isEmpty()) {
                        Box {
                            Row {
                                if (vm.selectedTab.value in 1..4 && menuActions.isNotEmpty()) {
                                    CupertinoIconButton(onClick = { menuExpanded = true }) {
                                        CupertinoIcon(
                                            imageVector = CupertinoIcons.Outlined.Ellipsis,
                                            contentDescription = "更多操作",
                                        )
                                    }
                                }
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
                            CupertinoDropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                            ) {
                                MenuSection(title = { CupertinoText("操作") }) {
                                    menuActions.filter { !it.destructive }.forEach { spec ->
                                        val click = {
                                            spec.onClick()
                                            menuExpanded = false
                                        }
                                        if (spec.selected != null) {
                                            MenuPickerAction(
                                                isSelected = spec.selected!!,
                                                onClick = click,
                                                title = { CupertinoText(spec.label) },
                                            )
                                        } else {
                                            MenuAction(onClick = click, title = { CupertinoText(spec.label) })
                                        }
                                    }
                                }
                                val destructive = menuActions.filter { it.destructive }
                                if (destructive.isNotEmpty()) {
                                    MenuSection(title = { CupertinoText("危险操作") }) {
                                        destructive.forEach { spec ->
                                            MenuAction(
                                                onClick = {
                                                    pendingDestructive = spec
                                                    menuExpanded = false
                                                },
                                                contentColor = Color(0xFFFF3B30),
                                                title = { CupertinoText(spec.label) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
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
                            coroutineScope.launch { listState.scrollToItem(0) }
                            editSaveAction = null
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
                        1 -> ServerScreen(vm, listState, bottomPadding, { nav -> route = nav }) { menuActions = it }
                        2 -> SubscriptionScreen(vm, listState, bottomPadding, { nav -> route = nav }) { menuActions = it }
                        3 -> PolicyScreen(vm, listState, bottomPadding, { nav -> route = nav }) { menuActions = it }
                        4 -> LogScreen(vm, listState, bottomPadding) { menuActions = it }
                    }
                    "domain", "dns" -> GlobalScreen(vm, onToggleVpn, current.kind, listState, bottomPadding) { route = NavRoute(it) }
                    "server-edit" -> ServerEditScreen(vm, current.id ?: "", bottomPadding, back) { editSaveAction = it }
                    "subscription-edit" -> SubscriptionEditScreen(vm, current.id ?: "", bottomPadding, back) { editSaveAction = it }
                    "policy-edit" -> PolicyEditScreen(vm, current.index, bottomPadding, back) { editSaveAction = it }
                    else -> GlobalScreen(vm, onToggleVpn, "", listState, bottomPadding) { route = NavRoute(it) }
                }
            }
        }
    }
}
