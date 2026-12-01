package com.lightpak.app.ui.ios

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private fun <T> iosSpring(): SpringSpec<T> = spring(dampingRatio = 0.82f, stiffness = 420f)

/** iOS-like press feedback: no Material ripple, just a subtle tint. */
@Composable
fun Modifier.iosClickable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    var pressed by remember { mutableStateOf(false) }
    val colors = LocalIosColors.current
    return this
        .pointerInput(enabled) {
            detectTapGestures(
                onPress = {
                    if (!enabled) return@detectTapGestures
                    pressed = true
                    val released = tryAwaitRelease()
                    pressed = false
                    if (released) onClick()
                },
            )
        }
        .drawBehind {
            if (pressed) drawRect(colors.fill)
        }
}

/** UISwitch look: 51x31 track, 27 thumb, green when on, spring animation. */
@Composable
fun IosSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIosColors.current
    val track by animateColorAsState(
        targetValue = if (checked) colors.green else colors.switchOff,
        animationSpec = iosSpring<Color>(),
        label = "switch-track",
    )
    val thumbX by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = iosSpring<androidx.compose.ui.unit.Dp>(),
        label = "switch-thumb",
    )
    Box(
        modifier = modifier
            .size(51.dp, 31.dp)
            .clip(CircleShape)
            .background(track)
            .iosClickable(enabled) { onCheckedChange(!checked) },
    ) {
        Box(
            modifier = Modifier
                .padding(start = thumbX, top = 2.dp)
                .size(27.dp)
                .clip(CircleShape)
                .background(Color.White)
                .drawBehind {
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.12f),
                        radius = 14.dp.toPx(),
                        center = Offset(size.width / 2, size.height / 2 + 1.dp.toPx()),
                    )
                },
        )
    }
}

/** A grouped table section: uppercase header, inset rounded card, footer. */
@Composable
fun IosSection(
    title: String? = null,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalIosColors.current
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        if (title != null) {
            Text(
                text = title.uppercase(),
                style = IosTypography.footnote,
                color = colors.secondaryLabel,
                modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 6.dp),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colors.secondaryGroupedBackground),
            content = content,
        )
        if (footer != null) {
            Text(
                text = footer,
                style = IosTypography.caption1,
                color = colors.secondaryLabel,
                modifier = Modifier.padding(start = 16.dp, top = 6.dp, bottom = 4.dp),
            )
        }
    }
}

/** One row of a grouped list. Set divider=false on the last row. */
@Composable
fun IosRow(
    title: String,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    showDisclosure: Boolean = false,
    enabled: Boolean = true,
    divider: Boolean = true,
) {
    val colors = LocalIosColors.current
    val height = if (subtitle == null) 44.dp else 56.dp
    var modifier = Modifier
        .fillMaxWidth()
        .height(height)
        .background(colors.secondaryGroupedBackground)
    if (onClick != null) modifier = modifier.iosClickable(enabled, onClick)
    Row(
        modifier = modifier.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                text = title,
                style = IosTypography.body,
                color = if (enabled) colors.label else colors.tertiaryLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = IosTypography.footnote,
                    color = colors.secondaryLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
        if (showDisclosure) {
            Spacer(Modifier.width(6.dp))
            IosIcon(IosIconName.ChevronRight, colors.tertiaryLabel, Modifier.size(16.dp))
        }
    }
    if (divider) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .padding(start = 16.dp)
                .background(colors.separator),
        )
    }
}

/** Text helper used everywhere in the iOS design system. */
@Composable
fun Text(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    BasicText(
        text = text,
        style = style.copy(color = color),
        modifier = modifier,
        maxLines = maxLines,
        overflow = overflow,
    )
}

/** Top toolbar with a compact title; pair with [IosLargeTitle] in scroll content. */
@Composable
fun IosTopBar(
    title: String,
    collapsed: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = LocalIosColors.current
    Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .background(colors.barBackground)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (collapsed) {
                Text(text = title, style = IosTypography.headline, color = colors.label)
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically, content = actions)
        }
        if (collapsed) {
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(colors.separator))
        }
    }
}

@Composable
fun IosLargeTitle(title: String) {
    Text(
        text = title,
        style = IosTypography.largeTitle,
        color = LocalIosColors.current.label,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
    )
}

data class IosTabItem(val title: String, val icon: IosIconName, val badge: Int = 0)

/** Floating bottom tab bar with five monochrome SF-Symbol-like items. */
@Composable
fun IosTabBar(
    items: List<IosTabItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIosColors.current
    Box(modifier = modifier.fillMaxWidth()) {
        Box(
            Modifier
                .matchParentSize()
                .background(colors.barBackground)
                .blur(18.dp),
        )
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(colors.separator))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(49.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                Box(modifier = Modifier.weight(1f).fillMaxSize().iosClickable { onSelect(index) }) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        val tint = if (index == selected) colors.blue else colors.secondaryLabel
                        Box {
                            IosIcon(
                                name = item.icon,
                                tint = tint,
                                filled = index == selected,
                                modifier = Modifier.size(24.dp),
                            )
                            if (item.badge > 0) {
                                Box(
                                    Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(colors.red)
                                        .align(Alignment.TopEnd),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = item.badge.toString(),
                                        style = IosTypography.caption2,
                                        color = Color.White,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = item.title,
                            style = IosTypography.caption2,
                            color = tint,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun IosSegmentedControl(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIosColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.tertiaryGroupedBackground)
            .padding(2.dp),
    ) {
        items.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (selected) colors.secondaryGroupedBackground else Color.Transparent)
                    .iosClickable { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = IosTypography.subhead,
                    color = if (selected) colors.label else colors.secondaryLabel,
                    maxLines = 1,
                )
            }
        }
    }
}

enum class IosButtonStyle { Filled, Tinted, Destructive }

@Composable
fun IosButton(
    text: String,
    onClick: () -> Unit,
    style: IosButtonStyle = IosButtonStyle.Filled,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIosColors.current
    val background = when (style) {
        IosButtonStyle.Filled -> colors.blue
        IosButtonStyle.Tinted, IosButtonStyle.Destructive -> Color.Transparent
    }
    val foreground = when (style) {
        IosButtonStyle.Filled -> Color.White
        IosButtonStyle.Tinted -> colors.blue
        IosButtonStyle.Destructive -> colors.red
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .iosClickable(enabled, onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = IosTypography.headline,
            color = if (enabled) foreground else colors.tertiaryLabel,
        )
    }
}

@Composable
fun IosSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "搜索",
    modifier: Modifier = Modifier,
) {
    val colors = LocalIosColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.tertiaryGroupedBackground)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IosIcon(IosIconName.Search, colors.secondaryLabel, Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = IosTypography.body.copy(color = colors.label),
            singleLine = true,
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(placeholder, IosTypography.body, colors.secondaryLabel)
                }
                inner()
            },
        )
    }
}

/** Bottom sheet with grabber and drag-to-dismiss behavior. */
@Composable
fun IosSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalIosColors.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .iosClickable(onClick = onDismiss),
            verticalArrangement = Arrangement.Bottom,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                    .background(colors.tertiaryGroupedBackground)
                    .iosClickable {},
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(width = 36.dp, height = 5.dp)
                            .clip(CircleShape)
                            .background(colors.tertiaryLabel),
                    )
                }
                content()
            }
        }
    }
}

/** Centered iOS alert. Cancel is leading, default action is trailing. */
@Composable
fun IosAlert(
    title: String,
    message: String? = null,
    onDismiss: () -> Unit,
    cancelLabel: String = "取消",
    confirmLabel: String = "好",
    destructive: Boolean = false,
    onConfirm: () -> Unit,
) {
    val colors = LocalIosColors.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.secondaryGroupedBackground),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                style = IosTypography.headline,
                color = colors.label,
                modifier = Modifier.padding(top = 20.dp, start = 20.dp, end = 20.dp),
            )
            if (message != null) {
                Text(
                    text = message,
                    style = IosTypography.footnote,
                    color = colors.label,
                    modifier = Modifier.padding(top = 8.dp, start = 20.dp, end = 20.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth().height(44.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .iosClickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(cancelLabel, IosTypography.body, colors.blue)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .iosClickable {
                            onConfirm()
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        confirmLabel,
                        IosTypography.headline,
                        if (destructive) colors.red else colors.blue,
                    )
                }
            }
        }
    }
}

enum class IosIconName {
    Globe, Server, Subscription, Rule, Doc, ChevronRight, ChevronLeft,
    Plus, Gear, Check, Search, Stop, Play, Trash,
}

/** Monochrome, SF-Symbols-like icons drawn with primitives (no copyrighted assets). */
@Composable
fun IosIcon(
    name: IosIconName,
    tint: Color,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
) {
    androidx.compose.foundation.Canvas(modifier) {
        val u = 1.dp.toPx()
        val stroke = Stroke(width = 1.7f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val center = Offset(size.width / 2, size.height / 2)
        when (name) {
            IosIconName.Globe -> {
                drawCircle(color = tint, radius = 9 * u, center = center, style = stroke)
                drawLine(tint, Offset(center.x, 3 * u), Offset(center.x, 21 * u), 1.7f * u)
                drawLine(tint, Offset(3 * u, center.y), Offset(21 * u, center.y), 1.7f * u)
                drawLine(tint, Offset(6 * u, 7 * u), Offset(18 * u, 7 * u), 1.4f * u)
                drawLine(tint, Offset(6 * u, 17 * u), Offset(18 * u, 17 * u), 1.4f * u)
            }
            IosIconName.Server -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(2 * u, 4 * u),
                    size = Size(20 * u, 16 * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(4 * u),
                    style = stroke,
                )
                drawLine(tint, Offset(6 * u, 10 * u), Offset(18 * u, 10 * u), 1.4f * u)
                drawLine(tint, Offset(6 * u, 14 * u), Offset(14 * u, 14 * u), 1.4f * u)
            }
            IosIconName.Subscription -> {
                repeat(3) { i ->
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(3 * u, (4 + i * 6) * u),
                        size = Size(18 * u, 4 * u),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(2 * u),
                        style = stroke,
                    )
                }
            }
            IosIconName.Rule -> {
                repeat(3) { i ->
                    val y = (6 + i * 6) * u
                    drawCircle(color = tint, radius = 1.4f * u, center = Offset(5 * u, y))
                    drawLine(tint, Offset(9 * u, y), Offset(20 * u, y), 1.7f * u)
                }
            }
            IosIconName.Doc -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(4 * u, 2 * u),
                    size = Size(16 * u, 20 * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3 * u),
                    style = stroke,
                )
                repeat(3) { i ->
                    drawLine(tint, Offset(8 * u, (8 + i * 4) * u), Offset(16 * u, (8 + i * 4) * u), 1.4f * u)
                }
            }
            IosIconName.ChevronRight, IosIconName.ChevronLeft -> {
                val path = Path().apply {
                    if (name == IosIconName.ChevronRight) {
                        moveTo(9 * u, 5 * u)
                        lineTo(16 * u, 12 * u)
                        lineTo(9 * u, 19 * u)
                    } else {
                        moveTo(15 * u, 5 * u)
                        lineTo(8 * u, 12 * u)
                        lineTo(15 * u, 19 * u)
                    }
                }
                drawPath(path, tint, style = stroke)
            }
            IosIconName.Plus -> {
                drawLine(tint, Offset(center.x, 4 * u), Offset(center.x, 20 * u), 2 * u)
                drawLine(tint, Offset(4 * u, center.y), Offset(20 * u, center.y), 2 * u)
            }
            IosIconName.Gear -> {
                drawCircle(color = tint, radius = 6 * u, center = center, style = stroke)
                repeat(8) { i ->
                    val angle = i * Math.PI / 4
                    val x1 = center.x + (7 * u * Math.cos(angle)).toFloat()
                    val y1 = center.y + (7 * u * Math.sin(angle)).toFloat()
                    val x2 = center.x + (10 * u * Math.cos(angle)).toFloat()
                    val y2 = center.y + (10 * u * Math.sin(angle)).toFloat()
                    drawLine(tint, Offset(x1, y1), Offset(x2, y2), 1.7f * u)
                }
            }
            IosIconName.Check -> {
                drawLine(tint, Offset(5 * u, 12 * u), Offset(10 * u, 17 * u), 2.2f * u)
                drawLine(tint, Offset(10 * u, 17 * u), Offset(19 * u, 7 * u), 2.2f * u)
            }
            IosIconName.Search -> {
                drawCircle(color = tint, radius = 6 * u, center = Offset(10 * u, 10 * u), style = stroke)
                drawLine(tint, Offset(14.5f * u, 14.5f * u), Offset(20 * u, 20 * u), 2 * u)
            }
            IosIconName.Play -> {
                val path = Path().apply {
                    moveTo(8 * u, 5 * u)
                    lineTo(19 * u, 12 * u)
                    lineTo(8 * u, 19 * u)
                    close()
                }
                drawPath(path, if (filled) tint else tint.copy(alpha = 0.9f))
            }
            IosIconName.Stop -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(6 * u, 6 * u),
                    size = Size(12 * u, 12 * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2 * u),
                )
            }
            IosIconName.Trash -> {
                drawLine(tint, Offset(5 * u, 7 * u), Offset(19 * u, 7 * u), 1.7f * u)
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(7 * u, 7 * u),
                    size = Size(10 * u, 14 * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2 * u),
                    style = stroke,
                )
            }
        }
    }
}
