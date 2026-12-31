package org.duckdns.dorandoran.callaiassistant.ui.theme

import android.app.Activity
import android.os.Build
import android.view.Window
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

// 휴대폰 배경화면에 따라 색이 달라지지 않도록, 412x915dp 기준 화면을 만들 때의 값으로 고정한다.
private val DarkColorScheme = darkColorScheme(
    background = Color(0xFF121318),
    error = Color(0xFFF2B8B5),
    errorContainer = Color(0xFF8C1D18),
    inverseOnSurface = Color(0xFF1A1B20),
    inversePrimary = Color(0xFF2A4174),
    inverseSurface = Color(0xFFFAF8FF),
    onBackground = Color(0xFFE2E2E9),
    onError = Color(0xFF601410),
    onErrorContainer = Color(0xFFF9DEDC),
    onPrimary = Color(0xFF00143B),
    onPrimaryContainer = Color(0xFF000000),
    onPrimaryFixed = Color(0xFFFFFFFF),
    onPrimaryFixedVariant = Color(0xFFFFFFFF),
    onSecondary = Color(0xFF0F1626),
    onSecondaryContainer = Color(0xFF000000),
    onSecondaryFixed = Color(0xFFFFFFFF),
    onSecondaryFixedVariant = Color(0xFFFFFFFF),
    onSurface = Color(0xFFFCFAFF),
    onSurfaceVariant = Color(0xFFC9CAD4),
    onTertiary = Color(0xFF240D26),
    onTertiaryContainer = Color(0xFF000000),
    onTertiaryFixed = Color(0xFFFFFFFF),
    onTertiaryFixedVariant = Color(0xFFFFFFFF),
    outline = Color(0xFFA1A2AC),
    outlineVariant = Color(0xFF81838C),
    primary = Color(0xFFB7CAFF),
    primaryContainer = Color(0xFF7A90C8),
    primaryFixed = Color(0xFF5E73A9),
    primaryFixedDim = Color(0xFF455B8F),
    scrim = Color(0xFF000000),
    secondary = Color(0xFFC4CAE1),
    secondaryContainer = Color(0xFF8A90A5),
    secondaryFixed = Color(0xFF6E7488),
    secondaryFixedDim = Color(0xFF555C6F),
    surface = Color(0xFF121318),
    surfaceBright = Color(0xFF38393F),
    surfaceContainer = Color(0xFF1E1F25),
    surfaceContainerHigh = Color(0xFF282A2F),
    surfaceContainerHighest = Color(0xFF33343A),
    surfaceContainerLow = Color(0xFF1A1B20),
    surfaceContainerLowest = Color(0xFF0C0E13),
    surfaceDim = Color(0xFF121318),
    surfaceTint = Color(0xFFB7CAFF),
    surfaceVariant = Color(0xFF44464F),
    tertiary = Color(0xFFE4BFE2),
    tertiaryContainer = Color(0xFFA886A6),
    tertiaryFixed = Color(0xFF8A6A89),
    tertiaryFixedDim = Color(0xFF705270),
).withAppNeutrals()

private val LightColorScheme = lightColorScheme(
    background = Color(0xFFFAF8FF),
    error = Color(0xFFB3261E),
    errorContainer = Color(0xFFF9DEDC),
    inverseOnSurface = Color(0xFFFCFAFF),
    inversePrimary = Color(0xFFB7CAFF),
    inverseSurface = Color(0xFF121318),
    onBackground = Color(0xFF1A1B20),
    onError = Color(0xFFFFFFFF),
    onErrorContainer = Color(0xFF410E0B),
    onPrimary = Color(0xFFFFFFFF),
    onPrimaryContainer = Color(0xFFFFFFFF),
    onPrimaryFixed = Color(0xFFFFFFFF),
    onPrimaryFixedVariant = Color(0xFFFFFFFF),
    onSecondary = Color(0xFFFFFFFF),
    onSecondaryContainer = Color(0xFFFFFFFF),
    onSecondaryFixed = Color(0xFFFFFFFF),
    onSecondaryFixedVariant = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1B20),
    onSurfaceVariant = Color(0xFF40434B),
    onTertiary = Color(0xFFFFFFFF),
    onTertiaryContainer = Color(0xFFFFFFFF),
    onTertiaryFixed = Color(0xFFFFFFFF),
    onTertiaryFixedVariant = Color(0xFFFFFFFF),
    outline = Color(0xFF5D5F67),
    outlineVariant = Color(0xFF797A83),
    primary = Color(0xFF2A4174),
    primaryContainer = Color(0xFF5E73A9),
    primaryFixed = Color(0xFF5E73A9),
    primaryFixedDim = Color(0xFF455B8F),
    scrim = Color(0xFF000000),
    secondary = Color(0xFF3C4255),
    secondaryContainer = Color(0xFF6E7488),
    secondaryFixed = Color(0xFF6E7488),
    secondaryFixedDim = Color(0xFF555C6F),
    surface = Color(0xFFFAF8FF),
    surfaceBright = Color(0xFFFAF8FF),
    surfaceContainer = Color(0xFFEEEDF4),
    surfaceContainerHigh = Color(0xFFE8E7EF),
    surfaceContainerHighest = Color(0xFFE2E2E9),
    surfaceContainerLow = Color(0xFFF4F3FA),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFDAD9E0),
    surfaceTint = Color(0xFF2A4174),
    surfaceVariant = Color(0xFFE1E2EC),
    tertiary = Color(0xFF553A55),
    tertiaryContainer = Color(0xFF8A6A89),
    tertiaryFixed = Color(0xFF8A6A89),
    tertiaryFixedDim = Color(0xFF705270),
)

/** 배경과 본문 색만 [DarkAppColors]에 맞춘다. */
private fun ColorScheme.withAppNeutrals() = copy(
    background = DarkAppColors.background,
    onBackground = DarkAppColors.textStrong,
    surface = DarkAppColors.background,
    onSurface = DarkAppColors.textStrong,
    onSurfaceVariant = DarkAppColors.textGuide
)

@Composable
fun CallaiassistantTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            window.setSystemBarColor(colorScheme.surface.toArgb())
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalAppColors provides if (darkTheme) DarkAppColors else LightAppColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = { ReferenceScale(content) }
        )
    }
}

@Suppress("DEPRECATION")
private fun Window.setSystemBarColor(color: Int) {
    // 안드로이드 15부터 상태 바 색은 시스템이 무시하고, 내비게이션 바 색은 3버튼일 때만 쓴다.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) statusBarColor = color
    navigationBarColor = color
}
