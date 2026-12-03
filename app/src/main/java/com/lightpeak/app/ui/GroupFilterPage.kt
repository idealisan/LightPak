package com.lightpeak.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.lightpeak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoIcon
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.icons.CupertinoIcons
import io.github.robinpcrd.cupertino.icons.outlined.Checkmark
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

/**
 * Multi-select page for the subscription groups shown in the server list.
 *
 * Choices are staged locally: tapping a row only moves the checkmark, the
 * top-right Save button applies them, and Back discards them. The ungrouped
 * row is permanently checked and pinned first, so manually added nodes are
 * never hidden. Drag-to-reorder was removed and is tracked as a deferred
 * requirement in docs/017-DEFERRED_REQUIREMENTS.md.
 */
@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun GroupFilterPage(
    vm: MainViewModel,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onRegisterSave: ((() -> Unit) -> Unit)? = null,
) {
    val config by vm.config.collectAsState()
    val subscriptions = config.subscriptions

    // One stable state object so the registered Save action always reads the
    // latest selection.
    val selectedState = remember { mutableStateOf(config.visibleGroups.toSet()) }

    LaunchedEffect(Unit) {
        onRegisterSave?.invoke {
            vm.setVisibleGroups(selectedState.value)
            onBack()
        }
    }

    val overscroll = rememberCupertinoOverscrollEffect()
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .cupertinoOverscroll(overscroll),
        contentPadding = PaddingValues(bottom = bottomPadding),
        overscrollEffect = overscroll,
    ) {
        section {
            link(
                // Forced row: tapping does nothing, the checkmark stays checked.
                onClick = {},
                title = { CupertinoText("未分组") },
                caption = { CupertinoText("始终显示") },
            )
        }

        section {
            subscriptions.forEach { subscription ->
                val id = subscription.id
                link(
                    onClick = {
                        val current = selectedState.value
                        selectedState.value = if (id in current) current - id else current + id
                    },
                    title = { CupertinoText(subscription.name.ifBlank { "未命名订阅" }) },
                    trailingIcon = {
                        if (id in selectedState.value) {
                            CupertinoIcon(
                                imageVector = CupertinoIcons.Outlined.Checkmark,
                                tint = CupertinoTheme.colorScheme.accent,
                                contentDescription = "已选中",
                            )
                        }
                    },
                )
            }
        }
    }
}
