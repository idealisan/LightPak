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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.lightpeak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoCheckBox
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section

/**
 * Multi-select page for the subscription groups shown in the server list.
 *
 * The user's choices are staged locally: tapping a row only moves the
 * checkbox, the top-right Save button applies them, and Back discards them.
 * The ungrouped row is permanently checked so manually added nodes are never
 * hidden.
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
    // Keep one stable state object for the lifetime of the page so the
    // registered Save action always reads the latest selection.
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
            config.subscriptions.forEach { subscription ->
                link(
                    onClick = {
                        val current = selectedState.value
                        selectedState.value = if (subscription.id in current) {
                            current - subscription.id
                        } else {
                            current + subscription.id
                        }
                    },
                    title = { CupertinoText(subscription.name.ifBlank { "未命名订阅" }) },
                    trailingIcon = {
                        CupertinoCheckBox(
                            checked = subscription.id in selectedState.value,
                            onCheckedChange = null,
                        )
                    },
                )
            }
            link(
                // Forced row: tapping does nothing, the checkbox stays checked.
                onClick = {},
                title = { CupertinoText("未分组") },
                caption = { CupertinoText("始终显示") },
                trailingIcon = {
                    CupertinoCheckBox(checked = true, onCheckedChange = null)
                },
            )
        }
    }
}
