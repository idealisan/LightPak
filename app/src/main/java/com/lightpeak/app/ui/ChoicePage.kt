package com.lightpeak.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.robinpcrd.cupertino.CupertinoIcon
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.icons.CupertinoIcons
import io.github.robinpcrd.cupertino.icons.outlined.Checkmark
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

/**
 * Full-screen choice page for one enum value. Rendered as a real navigation
 * route so it gets the standard top app bar and slide transition, matching
 * the domain/DNS choice pages.
 */
@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun ChoicePage(
    spec: ChoiceSpec,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onSelected: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPadding),
        overscrollEffect = rememberCupertinoOverscrollEffect(),
    ) {
        section(title = { CupertinoText("选择一项".sectionTitle()) }) {
            spec.options.forEach { (label, value) ->
                link(
                    onClick = { onSelected(value) },
                    title = { CupertinoText(label) },
                    trailingIcon = {
                        if (spec.current == value) {
                            CupertinoIcon(
                                imageVector = CupertinoIcons.Outlined.Checkmark,
                                tint = CupertinoTheme.colorScheme.accent,
                                contentDescription = "已选中",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                )
            }
        }
    }
}
