package com.lightpeak.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
 * Full-screen choice page for one value. Selecting a row only updates the
 * pending value shown by the checkmark — it never navigates away. The user
 * leaves via the top-right Save button (apply) or the back button (discard),
 * so the selection stays on screen long enough to be reviewed.
 */
@OptIn(ExperimentalCupertinoApi::class)
@Composable
fun ChoicePage(
    spec: ChoiceSpec,
    pending: String,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onPendingChange: (String) -> Unit,
) {
    val overscroll = rememberCupertinoOverscrollEffect()
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .cupertinoOverscroll(overscroll),
        contentPadding = PaddingValues(bottom = bottomPadding),
        overscrollEffect = overscroll,
    ) {
        section(title = { CupertinoText("选择一项".sectionTitle()) }) {
            spec.options.forEach { (label, value) ->
                link(
                    onClick = { onPendingChange(value) },
                    title = { CupertinoText(label) },
                    trailingIcon = {
                        if (pending == value) {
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
