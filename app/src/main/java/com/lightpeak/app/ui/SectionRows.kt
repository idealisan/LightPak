package com.lightpeak.app.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
    item { padding ->
        Row(
            modifier = Modifier
                .padding(padding)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onSetActive),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (active && activeIcon != null) {
                            CupertinoIcon(
                                imageVector = activeIcon,
                                contentDescription = "当前节点",
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        CupertinoText(title, maxLines = 1)
                    }
                    CupertinoText(
                        caption,
                        maxLines = 1,
                        style = CupertinoTheme.typography.body.copy(
                            fontSize = CupertinoTheme.typography.body.fontSize * 2f / 3f,
                        ),
                        color = CupertinoTheme.colorScheme.secondaryLabel,
                    )
                }
            }
            Box(modifier = Modifier.clickable(onClick = onEdit)) {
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

/** A grouped row whose value is chosen from a Cupertino menu, never free text. */
@OptIn(ExperimentalCupertinoApi::class)
fun LazySectionScope.labeledPicker(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    onChange: (String) -> Unit,
) {
    item { padding ->
        var expanded by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier
                .padding(padding)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            CupertinoText(label)
            Box(
                modifier = Modifier
                    .width(FieldValueWidth)
                    .clickable { expanded = true },
                contentAlignment = Alignment.CenterEnd,
            ) {
                CupertinoText(
                    options.firstOrNull { it.second == value }?.first ?: value,
                    color = CupertinoTheme.colorScheme.accent,
                )
                CupertinoDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    modifier = Modifier.border(
                        width = 1.dp,
                        color = CupertinoTheme.colorScheme.separator.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(12.dp),
                    ),
                    elevation = 4.dp,
                ) {
                    options.forEach { (text, raw) ->
                        MenuPickerAction(
                            isSelected = raw == value,
                            onClick = {
                                onChange(raw)
                                expanded = false
                            },
                            selectionIcon = {
                                CupertinoIcon(
                                    imageVector = CupertinoIcons.Outlined.CheckmarkCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp),
                                )
                            },
                            title = { CupertinoText(text) },
                        )
                    }
                }
            }
        }
    }
}

fun LazySectionScope.labeledTextPicker(
    label: String,
    value: String,
    options: List<String>,
    onChange: (String) -> Unit,
) = labeledPicker(label, value, options.map { it to it }, onChange)
