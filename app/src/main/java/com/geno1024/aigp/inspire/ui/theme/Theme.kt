package com.geno1024.aigp.inspire.ui.theme

import android.app.Activity
import android.content.res.Configuration
import android.os.LocaleList
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat
import java.util.Locale

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7AA2F7),
    onPrimary = Color(0xFF0D1117),
    primaryContainer = Color(0xFF1F3A5F),
    onPrimaryContainer = Color(0xFFC9D1D9),
    secondary = Color(0xFF7EE787),
    onSecondary = Color(0xFF0D1117),
    secondaryContainer = Color(0xFF1B3A24),
    onSecondaryContainer = Color(0xFFC9D1D9),
    background = Color(0xFF0D1117),
    onBackground = Color(0xFFC9D1D9),
    surface = Color(0xFF161B22),
    onSurface = Color(0xFFC9D1D9),
    surfaceVariant = Color(0xFF21262D),
    onSurfaceVariant = Color(0xFF8B949E),
    error = Color(0xFFF85149),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFF3D1214),
    onErrorContainer = Color(0xFFFFB4AB),
    outline = Color(0xFF30363D),
    outlineVariant = Color(0xFF21262D),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF2F6FEB),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6E4FF),
    onPrimaryContainer = Color(0xFF10233F),
    secondary = Color(0xFF1A7F37),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDDF4E4),
    onSecondaryContainer = Color(0xFF0A2B14),
    background = Color(0xFFF6F8FA),
    onBackground = Color(0xFF1F2328),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1F2328),
    surfaceVariant = Color(0xFFEFF2F5),
    onSurfaceVariant = Color(0xFF59636E),
    error = Color(0xFFCF222E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFEBE9),
    onErrorContainer = Color(0xFF82071E),
    outline = Color(0xFFD0D7DE),
    outlineVariant = Color(0xFFE7EBEF),
)

private val InspireTypography = Typography().let { base ->
    base.copy(
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        bodyMedium = base.bodyMedium.copy(fontFamily = FontFamily.Default),
    )
}

/**
 * App theme and per-app language.
 *
 * The language is applied by overriding the Compose context/resources, so a
 * change takes effect immediately without recreating the activity.
 */
@Composable
fun InspireTheme(
    theme: String,
    language: String,
    content: @Composable () -> Unit,
) {
    val dark = when (theme) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val colors = if (dark) DarkColors else LightColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }

    val baseConfiguration = LocalConfiguration.current
    val baseContext = LocalContext.current
    val configuration = remember(language, baseConfiguration) {
        Configuration(baseConfiguration).apply {
            val locale = when (language) {
                "en" -> Locale.ENGLISH
                "zh" -> Locale.SIMPLIFIED_CHINESE
                else -> baseConfiguration.locales.takeIf { !it.isEmpty }?.get(0)
                    ?: Locale.getDefault()
            }
            setLocales(LocaleList(locale))
        }
    }
    val localizedContext = remember(configuration, baseContext) {
        baseContext.createConfigurationContext(configuration)
    }

    CompositionLocalProvider(
        LocalConfiguration provides configuration,
        LocalContext provides localizedContext,
        LocalResources provides localizedContext.resources,
    ) {
        MaterialTheme(
            colorScheme = colors,
            typography = InspireTypography,
            content = content,
        )
    }
}
