package com.lightpeak.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.CupertinoTextField
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.section.LazySectionScope
import io.github.robinpcrd.cupertino.section.link

/** A static grouped row: label on the left, read-only value on the right. */
@OptIn(ExperimentalCupertinoApi::class)
fun LazySectionScope.labeledRow(label: String, value: String) {
    item { padding ->
        Row(
            modifier = Modifier
                .padding(padding)
                .fillMaxWidth()
                .heightIn(min = 44.dp),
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
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            CupertinoText(label)
            CupertinoTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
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
fun LazySectionScope.actionRow(label: String, onClick: () -> Unit) {
    link(
        onClick = onClick,
        title = { CupertinoText(label) },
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
