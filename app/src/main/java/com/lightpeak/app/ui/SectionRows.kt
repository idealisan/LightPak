package com.lightpeak.app.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.robinpcrd.cupertino.CupertinoCheckBox
import io.github.robinpcrd.cupertino.CupertinoDropdownMenu
import io.github.robinpcrd.cupertino.CupertinoIcon
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.MenuPickerAction
import io.github.robinpcrd.cupertino.section.CupertinoSectionDefaults
import io.github.robinpcrd.cupertino.icons.CupertinoIcons
import io.github.robinpcrd.cupertino.icons.outlined.CheckmarkCircle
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
            CupertinoText(label)
            CupertinoText(value)
        }
    }
}

/** A grouped row with a persistent label and a right-aligned editable field. */
@OptIn(ExperimentalCupertinoApi::class)
fun LazySectionScope.labeledField(
    label: String,
    value: String,
    sensitive: Boolean = false,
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
                visualTransformation = if (sensitive) {
                    PasswordVisualTransformation()
                } else {
                    VisualTransformation.None
                },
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
 * Server row: tapping the main area selects the server as the active node,
 * while tapping the chevron on the right opens its edit page. Keeps the same
 * two-line visual as the other rows.
 */
@OptIn(ExperimentalCupertinoApi::class)
fun LazySectionScope.setActiveOrEditRow(
    title: String,
    caption: String,
    active: Boolean,
    activeIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onSetActive: () -> Unit,
    onEdit: () -> Unit,
) {
    // Same geometry as a subscription item: section padding (8dp each side)
    // plus 36dp of content (20dp title + 16dp caption) = 143px. Both text
    // lines are pinned to fixed heights so Latin/CJK glyph metrics cannot
    // change the layout; the caption is centred in its box, reproducing the
    // visual gap the CJK subscription captions get from taller glyphs.
    item { padding ->
        Row(
            modifier = Modifier
                .padding(padding)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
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
                Row(
                    modifier = Modifier.height(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (active && activeIcon != null) {
                        Box(modifier = Modifier.width(16.dp)) {
                            CupertinoIcon(
                                imageVector = activeIcon,
                                tint = CupertinoTheme.colorScheme.accent,
                                contentDescription = "当前节点",
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                    CupertinoText(title, maxLines = 1)
                }
                Box(
                    modifier = Modifier.height(16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    CupertinoText(
                        caption,
                        modifier = Modifier.offset(y = 2.dp),
                        maxLines = 1,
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
                CupertinoText(title)
                if (caption != null) CupertinoText(caption)
            }
            CupertinoCheckBox(checked = checked, onCheckedChange = null)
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
        caption = { CupertinoText(options.firstOrNull { it.second == value }?.first ?: value) },
    )
}

fun LazySectionScope.labeledTextPicker(
    label: String,
    value: String,
    options: List<String>,
    onChange: (String) -> Unit,
    onPick: (ChoiceSpec) -> Unit,
) = labeledPicker(label, value, options.map { it to it }, onChange, onPick)
