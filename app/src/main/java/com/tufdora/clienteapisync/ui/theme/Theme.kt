package com.tufdora.clienteapisync.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = DarkSlateTealPrimary,
    onPrimary = DarkSlateTealOnPrimary,
    primaryContainer = DarkSlateTealPrimaryContainer,
    onPrimaryContainer = DarkSlateTealOnPrimaryContainer,
    secondary = DarkWarmSlateSecondary,
    onSecondary = DarkWarmSlateOnSecondary,
    secondaryContainer = DarkWarmSlateSecondaryContainer,
    onSecondaryContainer = DarkWarmSlateOnSecondaryContainer,
    tertiary = DarkAmberAccentTertiary,
    onTertiary = DarkAmberAccentOnTertiary,
    tertiaryContainer = DarkAmberAccentTertiaryContainer,
    onTertiaryContainer = DarkAmberAccentOnTertiaryContainer,
)

private val LightColorScheme = lightColorScheme(
    primary = SlateTealPrimary,
    onPrimary = SlateTealOnPrimary,
    primaryContainer = SlateTealPrimaryContainer,
    onPrimaryContainer = SlateTealOnPrimaryContainer,
    secondary = WarmSlateSecondary,
    onSecondary = WarmSlateOnSecondary,
    secondaryContainer = WarmSlateSecondaryContainer,
    onSecondaryContainer = WarmSlateOnSecondaryContainer,
    tertiary = AmberAccentTertiary,
    onTertiary = AmberAccentOnTertiary,
    tertiaryContainer = AmberAccentTertiaryContainer,
    onTertiaryContainer = AmberAccentOnTertiaryContainer,
)

@Composable
fun ClienteApiSyncTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content,
    )
}
