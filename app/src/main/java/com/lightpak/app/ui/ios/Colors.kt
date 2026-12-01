package com.lightpak.app.ui.ios

import androidx.compose.ui.graphics.Color

/**
 * iOS semantic colors. Values follow Apple's system color palette; light and
 * dark variants are kept together so a component never hard-codes a color.
 */
data class IosColors(
    val groupedBackground: Color,
    val secondaryGroupedBackground: Color,
    val tertiaryGroupedBackground: Color,
    val label: Color,
    val secondaryLabel: Color,
    val tertiaryLabel: Color,
    val separator: Color,
    val blue: Color,
    val green: Color,
    val red: Color,
    val orange: Color,
    val switchOff: Color,
    val barBackground: Color,
    val fill: Color,
)

val LightIosColors = IosColors(
    groupedBackground = Color(0xFFF2F2F7),
    secondaryGroupedBackground = Color(0xFFFFFFFF),
    tertiaryGroupedBackground = Color(0xFFF2F2F7),
    label = Color(0xFF000000),
    secondaryLabel = Color(0x993C3C43),
    tertiaryLabel = Color(0x4D3C3C43),
    separator = Color(0x4A3C3C43),
    blue = Color(0xFF007AFF),
    green = Color(0xFF34C759),
    red = Color(0xFFFF3B30),
    orange = Color(0xFFFF9500),
    switchOff = Color(0x29787880),
    barBackground = Color(0xE6F9F9F9),
    fill = Color(0x1A787880),
)

val DarkIosColors = IosColors(
    groupedBackground = Color(0xFF000000),
    secondaryGroupedBackground = Color(0xFF1C1C1E),
    tertiaryGroupedBackground = Color(0xFF2C2C2E),
    label = Color(0xFFFFFFFF),
    secondaryLabel = Color(0x99EBEBF5),
    tertiaryLabel = Color(0x4DEBEBF5),
    separator = Color(0x66545458),
    blue = Color(0xFF0A84FF),
    green = Color(0xFF30D158),
    red = Color(0xFFFF453A),
    orange = Color(0xFFFF9F0A),
    switchOff = Color(0x5C787880),
    barBackground = Color(0xE61C1C1E),
    fill = Color(0x33787880),
)
