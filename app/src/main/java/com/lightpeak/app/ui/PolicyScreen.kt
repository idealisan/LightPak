package com.lightpeak.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.lightpeak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoNavigationTitle
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun PolicyScreen(vm: MainViewModel, listState: androidx.compose.foundation.lazy.LazyListState, bottomPadding: Dp, onNavigate: (NavRoute) -> Unit, onRegisterActions: (List<MenuActionSpec>) -> Unit) {
    val config by vm.config.collectAsState()
    val policies = config.global.policies

    LaunchedEffect(policies) {
        onRegisterActions(
            listOf(MenuActionSpec("新增规则") { onNavigate(NavRoute("policy-edit", index = -1)) }),
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(bottom = bottomPadding),
        overscrollEffect = rememberCupertinoOverscrollEffect(),
    ) {
        item { CupertinoNavigationTitle { CupertinoText("策略") } }
        section(title = { CupertinoText("规则（按顺序匹配）".sectionTitle()) }) {
            if (policies.isEmpty()) {
                labeledRow("列表", "还没有自定义策略")
            } else {
                policies.forEachIndexed { index, policy ->
                    link(
                        onClick = { onNavigate(NavRoute("policy-edit", index = index)) },
                        title = { CupertinoText(policy.value.ifBlank { "未命名规则" }) },
                        caption = { CupertinoText("${policy.type.uppercase()} · ${policy.action.uppercase()}") },
                    )
                    actionRow("删除第 ${index + 1} 条规则") { vm.removePolicy(index) }
                }
            }
        }
    }
}
