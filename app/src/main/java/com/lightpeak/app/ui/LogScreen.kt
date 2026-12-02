package com.lightpeak.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.lightpeak.app.BuildConfig
import com.lightpeak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoNavigationTitle
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun LogScreen(vm: MainViewModel, listState: androidx.compose.foundation.lazy.LazyListState, bottomPadding: Dp, onRegisterActions: (List<MenuActionSpec>) -> Unit) {
    val logs = vm.logs
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty() && !listState.canScrollForward) listState.animateScrollToItem(logs.lastIndex)
    }

    LaunchedEffect(Unit) {
        onRegisterActions(
            listOf(
                MenuActionSpec("复制全部日志") {
                    clipboard.setText(AnnotatedString(logs.joinToString("\n")))
                },
                MenuActionSpec("清空日志", destructive = true) { vm.clearLogs() },
            ),
        )
    }

    LazyColumn(modifier = Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = bottomPadding), overscrollEffect = rememberCupertinoOverscrollEffect()) {
        section(title = { CupertinoText("内核输出 · LightPeak ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})".sectionTitle()) }) {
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
