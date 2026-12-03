package com.lightpeak.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.robinpcrd.cupertino.CupertinoDropdownMenu
import io.github.robinpcrd.cupertino.CupertinoIcon
import io.github.robinpcrd.cupertino.CupertinoSwipeBox
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.InternalCupertinoApi
import io.github.robinpcrd.cupertino.MenuPickerAction
import io.github.robinpcrd.cupertino.section.CupertinoSectionDefaults
import io.github.robinpcrd.cupertino.swipebox.CupertinoSwipeBoxItem
import io.github.robinpcrd.cupertino.swipebox.rememberCupertinoSwipeBoxState
import io.github.robinpcrd.cupertino.icons.CupertinoIcons
import io.github.robinpcrd.cupertino.icons.outlined.Checkmark
import io.github.robinpcrd.cupertino.section.LazySectionScope
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

/** Shared width for the right-hand value area of every edit row, so all values end on the same line. */
private val FieldValueWidth = 220.dp

/** A static grouped row: label on the left, read-only value on the right. */
@OptIn(ExperimentalCupertinoApi::class)
fun LazySectionScope.labeledRow(label: String, value: String) {
    item { padding ->
        Row(
            modifier = Modifier
                .padding(padding)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            CupertinoText(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            CupertinoText(
                value,
                color = CupertinoTheme.colorScheme.label,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A grouped row with a persistent label and a right-aligned editable field. */
@OptIn(ExperimentalCupertinoApi::class)
fun LazySectionScope.labeledField(
    label: String,
    value: String,
    placeholder: String? = null,
    onChange: (String) -> Unit,
) {
    item { padding ->
        Row(
            modifier = Modifier
                .padding(padding)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            CupertinoText(label)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = CupertinoTheme.typography.body.copy(
                    color = CupertinoTheme.colorScheme.label,
                    textAlign = TextAlign.End,
                ),
                cursorBrush = SolidColor(CupertinoTheme.colorScheme.accent),
                modifier = Modifier.width(FieldValueWidth),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterEnd) {
                        if (value.isEmpty() && placeholder != null) {
                            CupertinoText(
                                placeholder,
                                style = CupertinoTheme.typography.body.copy(
                                    textAlign = TextAlign.End,
                                ),
                                color = CupertinoTheme.colorScheme.secondaryLabel,
                            )
                        }
                        innerTextField()
                    }
                },
            )
        }
    }
}

/** A grouped row that performs an action, without the misleading chevron. */
@OptIn(ExperimentalCupertinoApi::class)
fun LazySectionScope.actionRow(
    label: String,
    caption: String? = null,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    link(
        onClick = onClick,
        title = {
            CupertinoText(
                text = label,
                color = if (destructive) Color(0xFFFF3B30) else CupertinoTheme.colorScheme.accent,
            )
        },
        caption = if (caption != null) {
            { CupertinoText(caption) }
        } else {
            {}
        },
        trailingIcon = {},
    )
}

/**
 * Visual content of a server row: the left area activates the server as the
 * active node, the chevron on the right opens its edit page.
 */
@OptIn(ExperimentalCupertinoApi::class)
@Composable
private fun ServerRowContent(
    title: String,
    caption: String,
    active: Boolean,
    activeIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    modifier: Modifier = Modifier,
    // When set, the fixed leading slot shows a check instead of the active marker.
    checked: Boolean? = null,
    onSetActive: () -> Unit,
    onEdit: () -> Unit,
) {
    // Same geometry as a subscription item: section padding (8dp each side)
    // plus 36dp of content (20dp title + 16dp caption) = 143px. Both text
    // lines are pinned to fixed heights so Latin/CJK glyph metrics cannot
    // change the layout; the caption is centred in its box, reproducing the
    // visual gap the CJK subscription captions get from taller glyphs.
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Fixed leading slot: always occupies the same width so multi-select
        // checkmarks never shift the text. It holds the current-node marker in
        // normal mode and the checkmark in selection mode.
        Box(modifier = Modifier.width(20.dp), contentAlignment = Alignment.CenterStart) {
            if (checked != null) {
                if (checked) {
                    CupertinoIcon(
                        imageVector = CupertinoIcons.Outlined.Checkmark,
                        tint = CupertinoTheme.colorScheme.accent,
                        contentDescription = "已选中",
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else if (active && activeIcon != null) {
                CupertinoIcon(
                    imageVector = activeIcon,
                    tint = CupertinoTheme.colorScheme.accent,
                    contentDescription = "当前节点",
                    modifier = Modifier.size(12.dp),
                )
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                // No ripple: the default indication draws a rounded
                // highlight box around just the two text lines.
                .clickable(
                    interactionSource = null,
                    indication = null,
                    onClick = onSetActive,
                ),
        ) {
            Box(
                modifier = Modifier.height(20.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                CupertinoText(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(
                modifier = Modifier.height(16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                CupertinoText(
                    caption,
                    modifier = Modifier.offset(y = 2.dp),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    style = CupertinoTheme.typography.body.copy(
                        fontSize = CupertinoTheme.typography.body.fontSize * 2f / 3f,
                    ),
                    color = CupertinoTheme.colorScheme.secondaryLabel,
                )
            }
        }
        Box(
            modifier = Modifier
                .size(32.dp)
                .clickable(
                    interactionSource = null,
                    indication = null,
                    onClick = onEdit,
                ),
            contentAlignment = Alignment.CenterEnd,
        ) {
            CupertinoSectionDefaults.LabelChevron()
        }
    }
}

/** Server row without swipe actions (used before the group-filter feature). */
@OptIn(ExperimentalCupertinoApi::class)
fun LazySectionScope.setActiveOrEditRow(
    title: String,
    caption: String,
    active: Boolean,
    activeIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onSetActive: () -> Unit,
    onEdit: () -> Unit,
) {
    item { padding ->
        ServerRowContent(
            title = title,
            caption = caption,
            active = active,
            activeIcon = activeIcon,
            modifier = Modifier.padding(padding),
            onSetActive = onSetActive,
            onEdit = onEdit,
        )
    }
}

/**
 * Server row with iOS-style trailing swipe actions: 测速 / 分享 / 删除.
 * Editing is deliberately not a swipe action — it stays on the chevron.
 *
 * @param scrollableState the enclosing list state, so only one row can be
 *   swiped open at a time and scrolling dismisses it.
 */
@OptIn(
    ExperimentalFoundationApi::class,
    ExperimentalCupertinoApi::class,
    InternalCupertinoApi::class,
)
fun LazySectionScope.swipeableServerRow(
    title: String,
    caption: String,
    active: Boolean,
    activeIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    itemKey: Any? = null,
    scrollableState: ScrollableState? = null,
    onSetActive: () -> Unit,
    onEdit: () -> Unit,
    onTest: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    item(key = itemKey) {
        val swipeState = rememberCupertinoSwipeBoxState(
            key = itemKey ?: title,
            scrollableState = scrollableState,
        )
        CupertinoSwipeBox(
            state = swipeState,
            itemWidth = 72.dp,
            height = 52.dp,
            // A full swipe would trigger delete/share by accident; only tap
            // on an exposed action button performs the operation.
            startToEndFullSwipeEnabled = false,
            endToStartFullSwipeEnabled = false,
            actionItemBuilder = {
                end(key = "test", onClick = onTest) {
                    CupertinoSwipeBoxItem(
                        color = CupertinoTheme.colorScheme.accent,
                        onClick = onTest,
                        label = "测速",
                    )
                }
                end(key = "share", onClick = onShare) {
                    CupertinoSwipeBoxItem(
                        color = Color(0xFF8E8E93),
                        onClick = onShare,
                        label = "分享",
                    )
                }
                end(key = "delete", onClick = onDelete) {
                    CupertinoSwipeBoxItem(
                        color = Color(0xFFFF3B30),
                        onClick = onDelete,
                        label = "删除",
                    )
                }
            },
        ) {
            ServerRowContent(
                title = title,
                caption = caption,
                active = active,
                activeIcon = activeIcon,
                modifier = Modifier.fillMaxSize(),
                onSetActive = onSetActive,
                onEdit = onEdit,
            )
        }
    }
}

/** Subscription row with iOS-style trailing swipe actions: 分享 / 删除.
 * Editing stays on the trailing chevron. */
@OptIn(
    ExperimentalFoundationApi::class,
    ExperimentalCupertinoApi::class,
    InternalCupertinoApi::class,
)
fun LazySectionScope.swipeableSubscriptionRow(
    title: String,
    caption: String,
    itemKey: Any? = null,
    scrollableState: ScrollableState? = null,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    item(key = itemKey) {
        val swipeState = rememberCupertinoSwipeBoxState(
            key = itemKey ?: title,
            scrollableState = scrollableState,
        )
        CupertinoSwipeBox(
            state = swipeState,
            itemWidth = 72.dp,
            height = 52.dp,
            startToEndFullSwipeEnabled = false,
            endToStartFullSwipeEnabled = false,
            actionItemBuilder = {
                end(key = "share", onClick = onShare) {
                    CupertinoSwipeBoxItem(
                        color = CupertinoTheme.colorScheme.accent,
                        onClick = onShare,
                        label = "分享",
                    )
                }
                end(key = "delete", onClick = onDelete) {
                    CupertinoSwipeBoxItem(
                        color = Color(0xFFFF3B30),
                        onClick = onDelete,
                        label = "删除",
                    )
                }
            },
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = null,
                            indication = null,
                            onClick = onEdit,
                        ),
                ) {
                    CupertinoText(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    CupertinoText(
                        caption,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        style = CupertinoTheme.typography.body.copy(
                            fontSize = CupertinoTheme.typography.body.fontSize * 2f / 3f,
                        ),
                        color = CupertinoTheme.colorScheme.secondaryLabel,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clickable(
                            interactionSource = null,
                            indication = null,
                            onClick = onEdit,
                        ),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    CupertinoSectionDefaults.LabelChevron()
                }
            }
        }
    }
}

/** Server row in multi-select mode: checkmark lives in the same fixed leading
 * slot as the current-node marker, so switching modes never shifts the text. */
@OptIn(ExperimentalCupertinoApi::class)
fun LazySectionScope.selectableServerRow(
    title: String,
    caption: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    item { padding ->
        ServerRowContent(
            title = title,
            caption = caption,
            active = false,
            checked = checked,
            modifier = Modifier.padding(padding),
            // Single click handler: both text and chevron toggle the same item.
            onSetActive = { onCheckedChange(!checked) },
            onEdit = { onCheckedChange(!checked) },
        )
    }
}

/** A row used in multi-select mode: whole row toggles, checkbox reflects the state. */
@OptIn(ExperimentalCupertinoApi::class)
fun LazySectionScope.selectableRow(
    title: String,
    caption: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    item { padding ->
        Row(
            modifier = Modifier
                .padding(padding)
                .fillMaxWidth()
                .clickable { onCheckedChange(!checked) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                CupertinoText(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (caption != null) {
                    CupertinoText(
                        caption,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (checked) {
                CupertinoIcon(
                    imageVector = CupertinoIcons.Outlined.Checkmark,
                    tint = CupertinoTheme.colorScheme.accent,
                    contentDescription = "已选中",
                )
            }
        }
    }
}

/** A plain text row with section padding, for log lines. */
@OptIn(ExperimentalCupertinoApi::class)
fun LazySectionScope.plainTextRow(text: String) {
    item { padding ->
        CupertinoText(text = text, modifier = Modifier.padding(padding))
    }
}

/** A request to pick one enum value on a dedicated full-screen choice page. */
data class ChoiceSpec(
    val title: String,
    val options: List<Pair<String, String>>,
    val current: String,
    val onSelect: (String) -> Unit,
)

/** A grouped row that opens a dedicated choice page instead of an inline menu. */
@OptIn(ExperimentalCupertinoApi::class)
fun LazySectionScope.labeledPicker(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    onChange: (String) -> Unit,
    onPick: (ChoiceSpec) -> Unit,
) {
    link(
        onClick = { onPick(ChoiceSpec(label, options, value, onChange)) },
        title = { CupertinoText(label) },
        caption = {
            CupertinoText(
                options.firstOrNull { it.second == value }?.first ?: value,
                color = CupertinoTheme.colorScheme.label,
            )
        },
    )
}

fun LazySectionScope.labeledTextPicker(
    label: String,
    value: String,
    options: List<String>,
    onChange: (String) -> Unit,
    onPick: (ChoiceSpec) -> Unit,
) = labeledPicker(label, value, options.map { it to it }, onChange, onPick)
