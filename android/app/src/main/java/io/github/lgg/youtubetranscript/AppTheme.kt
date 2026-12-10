package io.github.lgg.youtubetranscript

import androidx.compose.material3.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private fun gray(value: Int) = Color(0xFF000000.toInt() or (value shl 16) or (value shl 8) or value)
internal val light = lightColorScheme(
    primary = gray(32), onPrimary = gray(250),
    primaryContainer = gray(231), onPrimaryContainer = gray(25),
    secondary = gray(79), onSecondary = gray(255),
    secondaryContainer = gray(235), onSecondaryContainer = gray(34),
    tertiary = gray(87), onTertiary = gray(255),
    tertiaryContainer = gray(237), onTertiaryContainer = gray(30),
    background = gray(250), onBackground = gray(23),
    surface = gray(250), onSurface = gray(23),
    surfaceVariant = gray(238), onSurfaceVariant = gray(83),
    surfaceContainer = gray(240), surfaceContainerLow = gray(246),
    surfaceContainerHigh = gray(233), surfaceContainerHighest = gray(225),
    surfaceContainerLowest = gray(255), surfaceBright = gray(255), surfaceDim = gray(221),
    inverseSurface = gray(43), inverseOnSurface = gray(245), inversePrimary = gray(224),
    surfaceTint = gray(32), outline = gray(112), outlineVariant = gray(211),
    error = Color(0xFFA1262D), onError = Color.White,
    errorContainer = Color(0xFFFFE6E4), onErrorContainer = Color(0xFF70191F)
)
internal val dark = darkColorScheme(
    primary = gray(220), onPrimary = gray(25),
    primaryContainer = gray(53), onPrimaryContainer = gray(241),
    secondary = gray(188), onSecondary = gray(31),
    secondaryContainer = gray(53), onSecondaryContainer = gray(232),
    tertiary = gray(179), onTertiary = gray(30),
    tertiaryContainer = gray(57), onTertiaryContainer = gray(231),
    background = gray(27), onBackground = gray(236),
    surface = gray(27), onSurface = gray(236),
    surfaceVariant = gray(49), onSurfaceVariant = gray(186),
    surfaceContainer = gray(36), surfaceContainerLow = gray(32),
    surfaceContainerHigh = gray(45), surfaceContainerHighest = gray(57),
    surfaceContainerLowest = gray(23), surfaceBright = gray(58), surfaceDim = gray(27),
    inverseSurface = gray(226), inverseOnSurface = gray(34), inversePrimary = gray(40),
    surfaceTint = gray(220), outline = gray(141), outlineVariant = gray(65),
    error = Color(0xFFFFB4AB), onError = Color(0xFF65161D),
    errorContainer = Color(0xFF69282B), onErrorContainer = Color(0xFFFFDDD9)
)
internal val appShapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(16.dp))
