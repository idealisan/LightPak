package com.lightpeak.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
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
import com.lightpeak.app.data.PolicyConfig
import com.lightpeak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoButton
import io.github.robinpcrd.cupertino.CupertinoButtonDefaults
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun PolicyScreen(vm: MainViewModel) {
    val config by vm.config.collectAsState()
    val policies = config.global.policies

    var editingIndex by remember { mutableStateOf(-2) }
    var draft by remember { mutableStateOf(PolicyConfig()) }
    var formError by remember { mutableStateOf<String?>(null) }

    fun save() {
        if (draft.value.isBlank()) {
            formError = "规则值不能为空"
            return
        }
        formError = null
        if (editingIndex in policies.indices) vm.updatePolicy(editingIndex, draft) else vm.addPolicy(draft)
        editingIndex = -2
    }

    LazyColumn(modifier = Modifier.fillMaxSize(), overscrollEffect = rememberCupertinoOverscrollEffect()) {
        section {
            actionRow("新增规则") {
                draft = PolicyConfig()
                editingIndex = -1
                formError = null
            }
        }

        if (editingIndex >= -1) {
            section(
                title = {
                    CupertinoText(
                        if (editingIndex in policies.indices) "编辑规则".sectionTitle()
                        else "新增规则".sectionTitle(),
                    )
                },
            ) {
                item { padding ->
                    Row(
                        modifier = Modifier.padding(padding).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CupertinoButton(
                            onClick = { editingIndex = -2 },
                            colors = CupertinoButtonDefaults.plainButtonColors(),
                        ) { CupertinoText("取消") }
                        CupertinoButton(onClick = { save() }) { CupertinoText("保存") }
                    }
                }
                labeledField("类型", draft.type) { draft = draft.copy(type = it.trim()) }
                labeledField("值", draft.value) { draft = draft.copy(value = it.trim()) }
                labeledField("动作", draft.action) { draft = draft.copy(action = it.trim()) }
                if (formError != null) labeledRow("错误", formError ?: "")
            }
        }

        section(title = { CupertinoText("规则（按顺序匹配）".sectionTitle()) }) {
            if (policies.isEmpty()) {
                labeledRow("列表", "还没有自定义策略")
            } else {
                policies.forEachIndexed { index, policy ->
                    link(
                        onClick = {
                            draft = policy
                            editingIndex = index
                            formError = null
                        },
                        title = { CupertinoText(policy.value.ifBlank { "未命名规则" }) },
                        caption = { CupertinoText("${policy.type.uppercase()} · ${policy.action.uppercase()}") },
                    )
                    actionRow("删除第 ${index + 1} 条规则") {
                        vm.removePolicy(index)
                        if (editingIndex == index) editingIndex = -2
                    }
                }
            }
        }
    }
}
