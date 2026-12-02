package com.lightpeak.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lightpeak.app.BuildConfig
import com.lightpeak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi

@OptIn(ExperimentalCupertinoApi::class)
@Composable
@Suppress("UNUSED_PARAMETER")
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
    // 仅当用户已经停在底部附近时才自动跟随新日志，避免上翻历史时被拽回底部。
    val atBottom by remember {
        derivedStateOf {
            scrollState.maxValue == 0 || scrollState.value >= scrollState.maxValue - 200
        }
    }

    LaunchedEffect(text.length) {
        if (atBottom) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState, overscrollEffect = rememberCupertinoOverscrollEffect())
            .padding(horizontal = 18.dp, vertical = 8.dp)
            .padding(bottom = bottomPadding),
    ) {
        CupertinoText(text = text)
    }
}
