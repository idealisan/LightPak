package com.lightpeak.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.robinpcrd.cupertino.CupertinoButton
import io.github.robinpcrd.cupertino.CupertinoButtonDefaults
import io.github.robinpcrd.cupertino.CupertinoDropdownMenu
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.CupertinoTextField
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.MenuPickerAction
import io.github.robinpcrd.cupertino.section.LazySectionScope
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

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

/** A grouped row with a persistent label and an editable field. */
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
            CupertinoTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = CupertinoTheme.typography.body.copy(textAlign = TextAlign.End),
                visualTransformation = if (sensitive) {
                    PasswordVisualTransformation()
                } else {
                    VisualTransformation.None
                },
                modifier = Modifier.width(220.dp),
            )
        }
    }
}

/** A grouped row that performs an action, without the misleading chevron. */
@OptIn(ExperimentalCupertinoApi::class)
fun LazySectionScope.actionRow(
    label: String,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    link(
        onClick = onClick,
        title = {
            CupertinoText(
                text = label,
                color = if (destructive) Color(0xFFFF3B30) else Color.Unspecified,
            )
        },
        trailingIcon = {},
    )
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
            Box {
                CupertinoButton(
                    onClick = { expanded = true },
                    colors = CupertinoButtonDefaults.plainButtonColors(),
                ) {
                    CupertinoText(options.firstOrNull { it.second == value }?.first ?: value)
                }
                CupertinoDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                ) {
                    options.forEach { (text, raw) ->
                        MenuPickerAction(
                            isSelected = raw == value,
                            onClick = {
                                onChange(raw)
                                expanded = false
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
