package com.lightpeak.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.lightpeak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun PolicyScreen(
    vm: MainViewModel,
    listState: androidx.compose.foundation.lazy.LazyListState,
    bottomPadding: Dp,
    onNavigate: (NavRoute) -> Unit,
    onRegisterActions: (List<MenuActionSpec>) -> Unit,
    onRegisterTopBarActions: (List<TopBarActionSpec>) -> Unit,
) {
    val config by vm.config.collectAsState()
    val policies = config.global.policies
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }

    LaunchedEffect(policies, selectionMode, selectedIndices) {
        onRegisterActions(
            buildList {
                if (selectionMode) {
                    add(MenuActionSpec(if (selectedIndices.size == policies.size) "取消全选" else "全选") {
                        selectedIndices = if (selectedIndices.size == policies.size) {
                            emptySet()
                        } else {
                            policies.indices.toSet()
                        }
                    })
                    add(MenuActionSpec("删除选中规则（${selectedIndices.size}）", destructive = true) {
                        vm.removePolicies(selectedIndices)
                        selectionMode = false
                        selectedIndices = emptySet()
                    })
                } else {
                    add(MenuActionSpec("进入多选模式") {
                        selectionMode = true
                        selectedIndices = emptySet()
                    })
                }
            },
        )
        onRegisterTopBarActions(
            if (selectionMode) {
                listOf(
                    TopBarActionSpec("完成") {
                        selectionMode = false
                        selectedIndices = emptySet()
                    },
                )
            } else {
                emptyList()
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(bottom = bottomPadding),
        overscrollEffect = rememberCupertinoOverscrollEffect(),
    ) {
        section(title = { CupertinoText("规则（按顺序匹配）".sectionTitle()) }) {
            if (policies.isEmpty()) {
                listEmptyStateHint("还没有自定义策略")
            } else {
                policies.forEachIndexed { index, policy ->
                    val captionText = "${policyTypeLabel(policy.type)} · ${policyActionLabel(policy.action)}"
                    if (selectionMode) {
                        selectableRow(
                            title = policy.value.ifBlank { "未命名规则" },
                            caption = captionText,
                            checked = index in selectedIndices,
                        ) { checked ->
                            selectedIndices = if (checked) selectedIndices + index else selectedIndices - index
                        }
                    } else {
                        link(
                            onClick = { onNavigate(NavRoute("policy-edit", index = index)) },
                            title = { CupertinoText(policy.value.ifBlank { "未命名规则" }) },
                            caption = { CupertinoText(captionText) },
                        )
                    }
                }
            }
        }
    }
}

private fun policyTypeLabel(type: String): String = when (type) {
    "domain" -> "域名（含子域）"
    "full" -> "域名（精确）"
    "ip" -> "IP·CIDR"
    else -> type.uppercase()
}

private fun policyActionLabel(action: String): String = when (action) {
    "direct" -> "直连"
    "proxy" -> "代理"
    "block" -> "拦截"
    else -> action.uppercase()
}
