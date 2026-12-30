package com.applemusicoffline.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val AppleRed = Color(0xFFFA233B)
val AppleRedSoft = Color(0xFFFF4D63)
val AppleRoseTint = Color(0xFFF3CDD3)
val AppleBg = Color(0xFF000000)
val AppleSurface = Color(0xFF141416)
val AppleCard = Color(0xFF1C1C1E)
val AppleCardElevated = Color(0xFF2C2C2E)
val AppleSeparator = Color(0xFF38383A)
val AppleTextPrimary = Color(0xFFFFFFFF)
val AppleTextSecondary = Color(0xFFA1A1A6)
val AppleTextTertiary = Color(0xFF6E6E73)
// Solid opaque Apple Music dark surfaces — zero underlying text bleed-through
val AppleMiniPlayerBg = Color(0xFF212125)
val AppleNavPillBg = Color(0xFF1A1A1E)
val AppleNavActivePill = Color(0xFF2E2E34)
val AppleNavActiveBlue = Color(0xFF4BA3FF)
val AppleGlassBorder = Color(0xFF35353C)

private val AppleDarkScheme = darkColorScheme(
    primary = AppleRed,
    onPrimary = Color.White,
    secondary = AppleRedSoft,
    background = AppleBg,
    onBackground = AppleTextPrimary,
    surface = AppleCard,
    onSurface = AppleTextPrimary,
    surfaceVariant = AppleCardElevated,
    onSurfaceVariant = AppleTextSecondary,
    outline = AppleSeparator
)

@Composable
fun AppleMusicOfflineTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AppleDarkScheme,
        content = content
    )
}
