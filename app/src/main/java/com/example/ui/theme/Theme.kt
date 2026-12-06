package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val BuyMateLightColorScheme = lightColorScheme(
    primary = BrandTealPrimary,
    onPrimary = BrandWhite,
    primaryContainer = BrandTealContainer,
    onPrimaryContainer = BrandTealDeep,
    secondary = BrandBlue,
    onSecondary = BrandWhite,
    secondaryContainer = BrandBlueContainer,
    onSecondaryContainer = BrandTextPrimary,
    tertiary = BrandYellow,
    onTertiary = BrandTextPrimary,
    tertiaryContainer = BrandYellowContainer,
    onTertiaryContainer = BrandTextPrimary,
    background = BrandBackground,
    onBackground = BrandTextPrimary,
    surface = BrandWhite,
    onSurface = BrandTextPrimary,
    surfaceVariant = BrandSurfaceVariant,
    onSurfaceVariant = BrandTextSecondary,
    outline = BrandOutline,
    error = BrandError,
    onError = BrandWhite,
    errorContainer = BrandErrorContainer,
    onErrorContainer = BrandError
)

private val BuyMateDarkColorScheme = darkColorScheme(
    primary = BrandTealPrimary,
    onPrimary = BrandWhite,
    primaryContainer = BrandTealDeep,
    onPrimaryContainer = BrandTealContainer,
    secondary = BrandBlue,
    onSecondary = BrandWhite,
    secondaryContainer = BrandDarkSurfaceVariant,
    onSecondaryContainer = BrandDarkTextPrimary,
    tertiary = BrandYellow,
    onTertiary = BrandTextPrimary,
    background = BrandDarkBackground,
    onBackground = BrandDarkTextPrimary,
    surface = BrandDarkSurface,
    onSurface = BrandDarkTextPrimary,
    surfaceVariant = BrandDarkSurfaceVariant,
    onSurfaceVariant = BrandDarkTextSecondary,
    outline = BrandDarkTextSecondary.copy(alpha = 0.3f),
    error = BrandError,
    onError = BrandWhite
)

val BuyMateShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun BuyMateTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) BuyMateDarkColorScheme else BuyMateLightColorScheme

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = BuyMateTypography,
            shapes = BuyMateShapes,
            content = content
        )
    }
}
