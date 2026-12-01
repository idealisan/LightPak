package com.lightpeak.app.ui

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import com.lightpeak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun LogScreen(vm: MainViewModel) {
    val logs = vm.logs
    val listState = rememberLazyListState()
    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) listState.animateScrollToItem(logs.lastIndex)
    }

    LazyColumn(modifier = Modifier, state = listState, overscrollEffect = rememberCupertinoOverscrollEffect()) {
        section {
            actionRow("清空日志") { vm.clearLogs() }
        }
        section(title = { CupertinoText("内核输出".sectionTitle()) }) {
            if (logs.isEmpty()) {
                labeledRow("状态", "暂无日志")
            } else {
                logs.forEach { line ->
                    plainTextRow(line)
                }
            }
        }
    }
}
