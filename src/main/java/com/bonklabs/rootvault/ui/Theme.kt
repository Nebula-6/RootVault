package com.bonklabs.rootvault.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val VaultOrange = Color(0xFFFF6B2C)
val VaultOrangeSoft = Color(0xFFFFB37A)
val VaultOrangeText = Color(0xFFFFD9C4)
val VaultGreen = Color(0xFF3DDC84)
val VaultOnAccent = Color(0xFF1A0C03)
val VaultOnGreen = Color(0xFF04210F)

private val VaultColors = darkColorScheme(
    primary = VaultOrange,
    onPrimary = VaultOnAccent,
    primaryContainer = Color(0xFF4A2410),
    onPrimaryContainer = VaultOrangeText,
    secondary = VaultGreen,
    onSecondary = VaultOnGreen,
    secondaryContainer = Color(0xFF14361F),
    onSecondaryContainer = Color(0xFFB9F5CE),
    background = Color(0xFF0F1115),
    onBackground = Color(0xFFE8EAED),
    surface = Color(0xFF171A21),
    onSurface = Color(0xFFE8EAED),
    surfaceVariant = Color(0xFF222732),
    onSurfaceVariant = Color(0xFFA9B0BC),
    outline = Color(0xFF3A414F),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2A0505),
    surfaceContainer = Color(0xFF1B1F27),
    surfaceContainerHigh = Color(0xFF202531)
)

@Composable
fun RootVaultTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = VaultColors, typography = Typography(), content = content)
}
