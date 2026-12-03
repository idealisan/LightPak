package com.lightpeak.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.lightpeak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.CupertinoIcon
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.icons.CupertinoIcons
import io.github.robinpcrd.cupertino.icons.outlined.Checkmark
import io.github.robinpcrd.cupertino.icons.outlined.ListBullet
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.theme.CupertinoTheme
import kotlin.math.roundToInt

/** Drag bookkeeping kept outside composition so the gesture lambda reads a stable object. */
private class GroupDragMeta(val id: String, val startIndex: Int, val rowHeightPx: Float)

/**
 * Multi-select page for the subscription groups shown in the server list.
 *
 * The user's choices are staged locally: tapping a row only moves the
 * checkmark, dragging the handle only moves the row, and the top-right Save
 * button applies both at once; Back discards them. The ungrouped row is
 * permanently checked and pinned, so manually added nodes are never hidden.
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
    val savedOrder = remember(subscriptions, config.groupOrder) {
        MainViewModel.orderSubscriptionIds(subscriptions, config.groupOrder)
    }

    // Single stable state objects for the lifetime of the page so the
    // registered Save action and the drag gestures always see the latest data.
    val selectedState = remember { mutableStateOf(config.visibleGroups.toSet()) }
    var orderIds by remember { mutableStateOf(savedOrder) }
    val currentOrder by rememberUpdatedState(orderIds)
    var dragMeta by remember { mutableStateOf<GroupDragMeta?>(null) }
    var dragDeltaY by remember { mutableFloatStateOf(0f) }

    // External config changes (e.g. a subscription added while this page is
    // open) are picked up, but a local reorder is never silently reverted.
    LaunchedEffect(savedOrder) {
        if (dragMeta == null) orderIds = savedOrder
    }

    val haptic = rememberSwitchHaptic()
    val density = LocalDensity.current
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        onRegisterSave?.invoke {
            vm.setGroupFilter(selectedState.value, orderIds)
            onBack()
        }
    }

    val overscroll = rememberCupertinoOverscrollEffect()
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .cupertinoOverscroll(overscroll),
        state = listState,
        contentPadding = PaddingValues(bottom = bottomPadding),
        overscrollEffect = overscroll,
    ) {
        section {
            link(
                // Forced row: tapping does nothing, the checkmark stays checked,
                // and there is no drag handle because this row cannot move.
                onClick = {},
                title = { CupertinoText("未分组") },
                caption = { CupertinoText("始终显示") },
                trailingIcon = {
                    CupertinoIcon(
                        imageVector = CupertinoIcons.Outlined.Checkmark,
                        tint = CupertinoTheme.colorScheme.accent,
                        contentDescription = "已选中",
                    )
                },
            )
        }

        section {
            val draggingIndex = dragMeta?.startIndex ?: -1
            val targetIndex = dragMeta?.let { meta ->
                (meta.startIndex + (dragDeltaY / meta.rowHeightPx).roundToInt())
                    .coerceIn(0, orderIds.lastIndex)
            } ?: -1

            orderIds.forEachIndexed { index, id ->
                val subscription = subscriptions.firstOrNull { it.id == id } ?: return@forEachIndexed
                item(key = "group-$id") { padding ->
                    val isDragging = draggingIndex == index
                    val meta = dragMeta
                    val shiftPx = when {
                        isDragging || meta == null -> 0f
                        draggingIndex < targetIndex && index in (draggingIndex + 1)..targetIndex ->
                            -meta.rowHeightPx
                        draggingIndex > targetIndex && index in targetIndex until draggingIndex ->
                            meta.rowHeightPx
                        else -> 0f
                    }
                    val shift by animateFloatAsState(targetValue = shiftPx, label = "group-shift")

                    Row(
                        modifier = Modifier
                            .padding(padding)
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer {
                                translationY = if (isDragging) dragDeltaY else shift
                                shadowElevation = if (isDragging) 8f else 0f
                                val scale = if (isDragging) 1.02f else 1f
                                scaleX = scale
                                scaleY = scale
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .pointerInput(id) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            haptic()
                                            val measured = listState.layoutInfo.visibleItemsInfo
                                                .firstOrNull { it.key == "group-$id" }
                                                ?.size?.toFloat()
                                                ?: with(density) { 52.dp.toPx() }
                                            dragMeta = GroupDragMeta(
                                                id = id,
                                                startIndex = currentOrder.indexOf(id),
                                                rowHeightPx = measured,
                                            )
                                            dragDeltaY = 0f
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragDeltaY += amount.y
                                        },
                                        onDragEnd = {
                                            val meta = dragMeta
                                            if (meta != null && meta.id == id) {
                                                val dest = (
                                                    meta.startIndex +
                                                        (dragDeltaY / meta.rowHeightPx).roundToInt()
                                                    ).coerceIn(0, currentOrder.lastIndex)
                                                if (dest != meta.startIndex) {
                                                    orderIds = currentOrder.toMutableList().apply {
                                                        add(dest, removeAt(meta.startIndex))
                                                    }
                                                    haptic()
                                                }
                                            }
                                            dragMeta = null
                                            dragDeltaY = 0f
                                        },
                                        onDragCancel = {
                                            dragMeta = null
                                            dragDeltaY = 0f
                                        },
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            CupertinoIcon(
                                imageVector = CupertinoIcons.Outlined.ListBullet,
                                tint = CupertinoTheme.colorScheme.secondaryLabel,
                                contentDescription = "拖动排序",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    val current = selectedState.value
                                    selectedState.value = if (id in current) {
                                        current - id
                                    } else {
                                        current + id
                                    }
                                },
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            CupertinoText(
                                subscription.name.ifBlank { "未命名订阅" },
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                            if (id in selectedState.value) {
                                CupertinoIcon(
                                    imageVector = CupertinoIcons.Outlined.Checkmark,
                                    tint = CupertinoTheme.colorScheme.accent,
                                    contentDescription = "已选中",
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
