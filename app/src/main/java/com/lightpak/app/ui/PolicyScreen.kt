package com.lightpak.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lightpak.app.data.PolicyConfig
import com.lightpak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoButton
import io.github.robinpcrd.cupertino.CupertinoButtonDefaults
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun PolicyScreen(vm: MainViewModel) {
    val policies = vm.config.value.global.policies
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            CupertinoText(
                text = "策略",
                style = CupertinoTheme.typography.largeTitle,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        item {
            CupertinoButton(
                onClick = {
                    vm.updateGlobal { cfg ->
                        cfg.copy(policies = cfg.policies + PolicyConfig(value = "example.com"))
                    }
                },
                colors = CupertinoButtonDefaults.filledButtonColors(),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                CupertinoText("新增规则")
            }
        }
        item {
            CupertinoButton(
                onClick = {
                    vm.updateGlobal { cfg ->
                        cfg.copy(policies = cfg.policies.dropLast(1))
                    }
                },
                colors = CupertinoButtonDefaults.plainButtonColors(),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            ) {
                CupertinoText("删除最后一条规则")
            }
        }
        section(title = { CupertinoText("规则（按顺序匹配）".sectionTitle()) }) {
            if (policies.isEmpty()) {
                link(onClick = {}, title = { CupertinoText("还没有自定义策略") })
            } else {
                policies.forEachIndexed { index, policy ->
                    link(
                        onClick = {
                            val nextAction = when (policy.action) {
                                "direct" -> "proxy"
                                "proxy" -> "block"
                                else -> "direct"
                            }
                            vm.updateGlobal { cfg ->
                                cfg.copy(
                                    policies = cfg.policies.mapIndexed { i, p ->
                                        if (i == index) p.copy(action = nextAction) else p
                                    },
                                )
                            }
                        },
                        title = { CupertinoText(policy.value.ifBlank { "未命名规则" }) },
                        caption = { CupertinoText("${policy.type.uppercase()} · ${policy.action.uppercase()}") },
                    )
                }
            }
        }
    }
}
