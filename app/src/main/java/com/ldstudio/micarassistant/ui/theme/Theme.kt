package com.ldstudio.micarassistant.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

val LocalMicarColors = staticCompositionLocalOf { DarkMicarColors }

@Composable
fun MicarTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkMicarColors else LightMicarColors
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = colors.accentInk,
            primaryContainer = colors.accentSoft,
            onPrimaryContainer = colors.text,
            secondary = colors.data,
            onSecondary = colors.accentInk,
            background = colors.bg,
            onBackground = colors.text,
            surface = colors.surface,
            onSurface = colors.text,
            surfaceVariant = colors.surface2,
            onSurfaceVariant = colors.text2,
            outline = colors.border,
            outlineVariant = colors.borderSoft,
            error = colors.danger,
            onError = colors.accentInk,
            surfaceContainer = colors.surface,
            surfaceContainerHigh = colors.surface2,
            surfaceContainerHighest = colors.surface3,
            surfaceContainerLow = colors.surface,
            surfaceContainerLowest = colors.bg
        )
    } else {
        lightColorScheme(
            primary = colors.accent,
            onPrimary = colors.accentInk,
            primaryContainer = colors.accentSoft,
            onPrimaryContainer = colors.text,
            secondary = colors.data,
            onSecondary = colors.accentInk,
            background = colors.bg,
            onBackground = colors.text,
            surface = colors.surface,
            onSurface = colors.text,
            surfaceVariant = colors.surface2,
            onSurfaceVariant = colors.text2,
            outline = colors.border,
            outlineVariant = colors.borderSoft,
            error = colors.danger,
            onError = colors.accentInk,
            surfaceContainer = colors.surface,
            surfaceContainerHigh = colors.surface2,
            surfaceContainerHighest = colors.surface3,
            surfaceContainerLow = colors.surface,
            surfaceContainerLowest = colors.bg
        )
    }

    // 紧凑型字阶：卡片标签小而灰、数值稍小但保持半粗、行距收紧，降低"字大而重"的粗糙感
    val typography = Typography(
        displaySmall = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 29.sp, letterSpacing = (-0.5).sp),
        headlineSmall = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp, letterSpacing = (-0.2).sp),
        titleLarge = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 23.sp, letterSpacing = (-0.2).sp),
        titleMedium = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp, letterSpacing = 0.1.sp),
        bodyLarge = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
        bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 19.5.sp),
        bodySmall = TextStyle(fontSize = 11.5.sp, lineHeight = 16.sp),
        labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp),
        labelSmall = TextStyle(fontSize = 10.5.sp, lineHeight = 14.5.sp, letterSpacing = 0.1.sp)
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalMicarColors provides colors) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}

object MicarThemeExtras
