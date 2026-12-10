package io.github.lgg.youtubetranscript

import androidx.compose.material3.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal val light = lightColorScheme(
    primary = Color(0xFF245A9A), onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE9FC), onPrimaryContainer = Color(0xFF12385F),
    secondary = Color(0xFF4F627B), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E9F2), onSecondaryContainer = Color(0xFF263B53),
    background = Color(0xFFF7F9FC), onBackground = Color(0xFF172331),
    surface = Color(0xFFF7F9FC), onSurface = Color(0xFF172331),
    surfaceVariant = Color(0xFFE4EAF2), onSurfaceVariant = Color(0xFF47566A),
    surfaceContainer = Color(0xFFEDF1F6), surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFE4EAF2), outline = Color(0xFF718096),
    outlineVariant = Color(0xFFC9D2DF)
)
internal val dark = darkColorScheme(
    primary = Color(0xFFA8CBFF), onPrimary = Color(0xFF10355E),
    primaryContainer = Color(0xFF213F62), onPrimaryContainer = Color(0xFFDCE9FC),
    secondary = Color(0xFFB6C7DE), onSecondary = Color(0xFF23374D),
    secondaryContainer = Color(0xFF304257), onSecondaryContainer = Color(0xFFE0EAF9),
    background = Color(0xFF111923), onBackground = Color(0xFFE2E9F2),
    surface = Color(0xFF111923), onSurface = Color(0xFFE2E9F2),
    surfaceVariant = Color(0xFF293747), onSurfaceVariant = Color(0xFFBAC7D7),
    surfaceContainer = Color(0xFF1C2835), surfaceContainerLow = Color(0xFF17212D),
    surfaceContainerHigh = Color(0xFF253342), outline = Color(0xFF8A9BB0),
    outlineVariant = Color(0xFF3C4B5D)
)
internal val appShapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(16.dp))
