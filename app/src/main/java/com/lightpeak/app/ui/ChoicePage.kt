package com.lightpeak.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.robinpcrd.cupertino.CupertinoIcon
import io.github.robinpcrd.cupertino.CupertinoIconButton
import io.github.robinpcrd.cupertino.CupertinoText
import io.github.robinpcrd.cupertino.ExperimentalCupertinoApi
import io.github.robinpcrd.cupertino.icons.CupertinoIcons
import io.github.robinpcrd.cupertino.icons.outlined.Checkmark
import io.github.robinpcrd.cupertino.icons.outlined.ChevronForward
import io.github.robinpcrd.cupertino.icons.outlined.Plus
import io.github.robinpcrd.cupertino.section.link
import io.github.robinpcrd.cupertino.section.section
import io.github.robinpcrd.cupertino.section.sectionTitle
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

/** A full-width action bar rendered between the options and any extra sections. */
data class ChoiceBarAction(val label: String, val onClick: () -> Unit)

/** An extra row: tap the label to select, tap the chevron to open its detail page. */
data class ChoiceExtraRow(
    val label: String,
    val caption: String? = null,
    val selected: Boolean = false,
    val onClick: () -> Unit,
    val onTrailingClick: (() -> Unit)? = null,
)

/** Optional additions shared by every choice-style page. All fields default to no-op. */
data class ChoiceExtras(
    val barAction: ChoiceBarAction? = null,
    val extraSections: List<Pair<String, List<ChoiceExtraRow>>> = emptyList(),
    val footerLines: List<String> = emptyList(),
)

/**
 * A note outside any card. 36dp/2dp is measured on device so the ink lines up
 * with the text inside cupertino section cards on the same screen.
 */
@OptIn(ExperimentalCupertinoApi::class)
fun LazyListScope.groupNote(text: String) {
    item {
        CupertinoText(
            text,
            // Measured: section card text starts 102px from the screen edge;
            // this inset puts footnote ink at the same edge.
            modifier = Modifier.padding(horizontal = 36.dp, vertical = 2.dp),
            style = CupertinoTheme.typography.footnote.copy(
                color = CupertinoTheme.colorScheme.secondaryLabel,
            ),
        )
    }
}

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
    bottomPadding: Dp,
    onPendingChange: (String) -> Unit,
    extras: ChoiceExtras = ChoiceExtras(),
) {
    val overscroll = rememberCupertinoOverscrollEffect()
    val footerLines = extras.footerLines.ifEmpty { defaultFooterFor(spec) }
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

        extras.barAction?.let { action ->
            section {
                item { padding ->
                    Row(
                        modifier = Modifier
                            .padding(padding)
                            .fillMaxWidth()
                            .clickable(onClick = action.onClick),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CupertinoIcon(
                            imageVector = CupertinoIcons.Outlined.Plus,
                            tint = CupertinoTheme.colorScheme.accent,
                            contentDescription = null,
                        )
                        Spacer(Modifier.size(8.dp))
                        CupertinoText(action.label)
                    }
                }
            }
        }

        extras.extraSections.forEach { (title, rows) ->
            section(title = { CupertinoText(title.sectionTitle()) }) {
                rows.forEach { row ->
                    item { padding ->
                        Row(
                            modifier = Modifier.padding(padding).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ColumnWithCaption(row) { row.onClick() }
                            if (row.selected) {
                                CupertinoIcon(
                                    imageVector = CupertinoIcons.Outlined.Checkmark,
                                    tint = CupertinoTheme.colorScheme.accent,
                                    contentDescription = "已选中",
                                )
                            }
                            if (row.onTrailingClick != null) {
                                CupertinoIconButton(onClick = row.onTrailingClick!!) {
                                    CupertinoIcon(
                                        imageVector = CupertinoIcons.Outlined.ChevronForward,
                                        contentDescription = "编辑",
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        footerLines.forEach { groupNote(it) }
    }
}

@Composable
private fun RowScope.ColumnWithCaption(row: ChoiceExtraRow, onClick: () -> Unit) {
    androidx.compose.foundation.layout.Column(
        modifier = Modifier.weight(1f).clickable(onClick = onClick),
    ) {
        CupertinoText(row.label)
        if (row.caption != null) {
            CupertinoText(
                row.caption,
                style = CupertinoTheme.typography.caption1.copy(
                    color = CupertinoTheme.colorScheme.secondaryLabel,
                ),
            )
        }
    }
}

/** Fixed Chinese notes for the policy type/action pages; empty for every other spec. */
private fun defaultFooterFor(spec: ChoiceSpec): List<String> = when (spec.options.map { it.second }.toSet()) {
    setOf("domain", "full", "ip") -> listOf(
        "域名（含子域）：example.com 匹配该域名及其所有子域。",
        "域名（精确）：example.com 只匹配域名本身。",
        "IP / CIDR：填 IP 或 CIDR 段，如 1.2.3.4、10.0.0.0/8。",
    )
    setOf("direct", "proxy", "block") -> listOf(
        "直连：流量不走代理。",
        "代理：流量走代理。",
        "拦截：流量被阻断。",
    )
    else -> emptyList()
}
