package com.lightpeak.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lightpeak.app.BuildConfig
import com.lightpeak.app.data.ExportFormatter
import com.lightpeak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi

@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun LogScreen(
    vm: MainViewModel,
    listState: androidx.compose.foundation.lazy.LazyListState,
    bottomPadding: Dp,
    onRegisterActions: (List<MenuActionSpec>) -> Unit,
) {
    val logs = vm.logs
    val clipboard = LocalClipboardManager.current
    val text = buildString {
        append("内核输出 · LightPeak ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n")
        if (logs.isEmpty()) append("暂无日志") else append(logs.joinToString("\n"))
    }
    val scrollState = rememberScrollState()
    val overscroll = rememberCupertinoOverscrollEffect()
    // Only follow new logs while the user is already at the bottom; scrolling
    // back to read history must not be yanked down by the next log line.
    var followBottom by remember { mutableStateOf(true) }
    var autoScrolling by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        snapshotFlow { scrollState.value to scrollState.maxValue }
            .collect { (value, max) ->
                if (scrollState.isScrollInProgress && !autoScrolling) {
                    followBottom = max <= 0 || value >= max - 16
                }
            }
    }
    LaunchedEffect(text.length) {
        if (followBottom) {
            autoScrolling = true
            scrollState.animateScrollTo(scrollState.maxValue)
            autoScrolling = false
        }
    }

    LaunchedEffect(Unit) {
        onRegisterActions(
            listOf(
                MenuActionSpec("复制全部日志") {
                    clipboard.setText(AnnotatedString(ExportFormatter.logText(logs)))
                },
                MenuActionSpec("清空日志", destructive = true) { vm.clearLogs() },
            ),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .cupertinoOverscroll(overscroll)
            .verticalScroll(scrollState, overscrollEffect = overscroll)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .padding(bottom = bottomPadding),
    ) {
        CupertinoText(text = text)
    }
}
