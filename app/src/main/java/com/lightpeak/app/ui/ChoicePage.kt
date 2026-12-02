package com.lightpeak.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.robinpcrd.cupertino.CupertinoButton
import io.github.robinpcrd.cupertino.CupertinoButtonDefaults
import io.github.robinpcrd.cupertino.CupertinoIcon
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.icons.CupertinoIcons
import io.github.robinpcrd.cupertino.icons.outlined.CheckmarkCircle
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

/**
 * Full-screen overlay for choosing one enum value. It is drawn on top of the
 * editing screen so the editor's draft state stays in the composition and is
 * never lost while picking. Mirrors the domain/DNS choice page style.
 */
@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun ChoicePage(
    spec: ChoiceSpec,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CupertinoTheme.colorScheme.systemGroupedBackground),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CupertinoButton(
                onClick = onDismiss,
                colors = CupertinoButtonDefaults.plainButtonColors(),
            ) { CupertinoText("返回") }
            CupertinoText(spec.title)
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f),
            contentPadding = PaddingValues(bottom = bottomPadding),
            overscrollEffect = rememberCupertinoOverscrollEffect(),
        ) {
            section(title = { CupertinoText("选择一项".sectionTitle()) }) {
                spec.options.forEach { (label, value) ->
                    link(
                        onClick = {
                            spec.onSelect(value)
                            onDismiss()
                        },
                        title = { CupertinoText(label) },
                        trailingIcon = {
                            if (spec.current == value) {
                                CupertinoIcon(
                                    imageVector = CupertinoIcons.Outlined.CheckmarkCircle,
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
}
