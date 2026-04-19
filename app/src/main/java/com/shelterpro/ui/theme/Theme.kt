package com.shelterpro.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

// GitHub-dark inspired dark scheme
private val DarkColorScheme = darkColorScheme(
    primary            = ShelterBlue,
    onPrimary          = OnSurface,
    primaryContainer   = Surface700,
    onPrimaryContainer = FrozenBlue,
    secondary          = FrozenBlue,
    onSecondary        = Surface900,
    tertiary           = LiveGreen,
    onTertiary         = Surface900,
    background         = Surface900,
    onBackground       = OnSurface,
    surface            = Surface800,
    onSurface          = OnSurface,
    surfaceVariant     = Surface700,
    onSurfaceVariant   = OnSurfaceVariant,
    outline            = Surface600,
    error              = DangerRed
)

private val LightColorScheme = lightColorScheme(
    primary            = ShelterDarkBlue,
    secondary          = FrozenBlueDark,
    tertiary           = LiveGreenDark,
    background         = Color(0xFFF6F8FA),
    surface            = Color(0xFFFFFFFF),
    error              = DangerRed
)

private val Color get() = androidx.compose.ui.graphics.Color

@Suppress("DEPRECATION")
@Composable
fun ShelterProTheme(
    darkTheme: Boolean = true,          // default dark — privacy app should look serious
    dynamicColor: Boolean = false,      // off by default so our custom palette wins
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val ctx = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colorScheme.background.toArgb()
            window.navigationBarColor = colorScheme.background.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
