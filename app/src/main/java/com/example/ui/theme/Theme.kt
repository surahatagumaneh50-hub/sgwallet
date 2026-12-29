package com.example.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.compose.foundation.shape.RoundedCornerShape

private val LegacyCoinDarkColorScheme = darkColorScheme(
    primary = CyberCyan,
    onPrimary = VaultObsidian,
    primaryContainer = CyberCyanContainer,
    onPrimaryContainer = CyberCyanOnContainer,
    secondary = CoinGold,
    onSecondary = VaultObsidian,
    secondaryContainer = CoinGoldContainer,
    onSecondaryContainer = CoinGoldOnContainer,
    tertiary = VerifiedEmerald,
    onTertiary = VaultObsidian,
    tertiaryContainer = VerifiedEmeraldContainer,
    onTertiaryContainer = VerifiedEmeraldOnContainer,
    background = VaultObsidian,
    onBackground = TextPrimary,
    surface = VaultSurface,
    onSurface = TextPrimary,
    surfaceVariant = VaultSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLow = VaultSurface,
    surfaceContainer = VaultSurfaceElevated,
    surfaceContainerHigh = VaultSurfaceHighest,
    outline = VaultOutline,
    outlineVariant = VaultOutlineSubtle,
    error = AlertCrimson,
    onError = TextPrimary,
    errorContainer = AlertCrimsonContainer,
    onErrorContainer = AlertCrimsonOnContainer
)

val VaultShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun LegacyCoinTheme(
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = LegacyCoinDarkColorScheme,
        typography = Typography,
        shapes = VaultShapes,
        content = content
    )
}
