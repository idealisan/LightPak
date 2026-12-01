package com.lightpak.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lightpak.app.data.PolicyConfig
import com.lightpak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoButton
import io.github.robinpcrd.cupertino.CupertinoButtonDefaults
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.CupertinoTextField
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.section.LazySectionScope
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun PolicyScreen(vm: MainViewModel) {
    val config by vm.config.collectAsState()
    val policies = config.global.policies

    var editingIndex by remember { mutableStateOf(-1) }
    var draft by remember { mutableStateOf(PolicyConfig()) }
    var formError by remember { mutableStateOf<String?>(null) }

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
                    draft = PolicyConfig()
                    formError = null
                    editingIndex = -2
                },
                colors = CupertinoButtonDefaults.filledButtonColors(),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                CupertinoText("新增规则")
            }
        }

        if (editingIndex == -2) {
            section(title = { CupertinoText("新增规则".sectionTitle()) }) {
                ruleFields(draft) { draft = it }
                formError?.let { message ->
                    item {
                        CupertinoText(
                            text = message,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                }
                item {
                    CupertinoButton(
                        onClick = {
                            val error = validatePolicy(draft)
                            formError = error
                            if (error == null) {
                                vm.addPolicy(draft)
                                editingIndex = -1
                            }
                        },
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    ) {
                        CupertinoText("保存规则")
                    }
                    CupertinoButton(
                        onClick = {
                            editingIndex = -1
                            formError = null
                        },
                        colors = CupertinoButtonDefaults.plainButtonColors(),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    ) {
                        CupertinoText("取消")
                    }
                }
            }
        } else if (editingIndex in policies.indices) {
            val index = editingIndex
            section(title = { CupertinoText("编辑规则".sectionTitle()) }) {
                ruleFields(draft) { draft = it }
                formError?.let { message ->
                    item {
                        CupertinoText(
                            text = message,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                }
                item {
                    CupertinoButton(
                        onClick = {
                            val error = validatePolicy(draft)
                            formError = error
                            if (error == null) {
                                vm.updatePolicy(index, draft)
                                editingIndex = -1
                            }
                        },
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    ) {
                        CupertinoText("保存修改")
                    }
                    CupertinoButton(
                        onClick = {
                            editingIndex = -1
                            formError = null
                        },
                        colors = CupertinoButtonDefaults.plainButtonColors(),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    ) {
                        CupertinoText("取消")
                    }
                }
            }
        }

        section(title = { CupertinoText("规则（按顺序匹配）".sectionTitle()) }) {
            if (policies.isEmpty()) {
                link(onClick = {}, title = { CupertinoText("还没有自定义策略") })
            } else {
                policies.forEachIndexed { index, policy ->
                    link(
                        onClick = {
                            draft = policy
                            formError = null
                            editingIndex = index
                        },
                        title = { CupertinoText(policy.value.ifBlank { "未命名规则" }) },
                        caption = { CupertinoText("${policy.type.uppercase()} · ${policy.action.uppercase()}") },
                    )
                    item {
                        CupertinoButton(
                            onClick = {
                                vm.removePolicy(index)
                                if (editingIndex >= index) editingIndex = -1
                                formError = null
                            },
                            colors = CupertinoButtonDefaults.plainButtonColors(),
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                        ) {
                            CupertinoText("删除第 ${index + 1} 条规则")
                        }
                    }
                }
            }
        }
    }
}

private fun validatePolicy(policy: PolicyConfig): String? =
    if (policy.value.isBlank()) "规则值不能为空" else null

@OptIn(ExperimentalCupertinoApi::class)
private fun LazySectionScope.ruleFields(
    draft: PolicyConfig,
    onChange: (PolicyConfig) -> Unit,
) {
    policyField("类型 (domain/ip)", draft.type) { onChange(draft.copy(type = it.trim())) }
    policyField("值 (域名 / IP / CIDR)", draft.value) { onChange(draft.copy(value = it.trim())) }
    policyField("动作 (direct/proxy/block)", draft.action) { onChange(draft.copy(action = it.trim())) }
}

@OptIn(ExperimentalCupertinoApi::class)
private fun LazySectionScope.policyField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
) {
    item {
        CupertinoTextField(
            value = value,
            onValueChange = onChange,
            placeholder = { CupertinoText(label) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
}
