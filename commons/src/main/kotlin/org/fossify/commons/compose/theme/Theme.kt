package org.fossify.commons.compose.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Typeface
import androidx.compose.ui.res.colorResource
import org.fossify.commons.R
import org.fossify.commons.compose.extensions.config
import org.fossify.commons.compose.theme.model.Theme
import org.fossify.commons.compose.theme.model.Theme.Companion.systemDefaultMaterialYou
import org.fossify.commons.extensions.getContrastColor
import org.fossify.commons.helpers.FONT_TYPE_CUSTOM
import org.fossify.commons.helpers.FONT_TYPE_MONOSPACE
import org.fossify.commons.helpers.FontHelper

@Composable
internal fun Theme(
    theme: Theme = systemDefaultMaterialYou(),
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val baseConfig = remember { context.config }
    val isSystemInDarkTheme = isSystemInDarkTheme()

    val colorScheme = if (!view.isInEditMode) {
        when {
            theme is Theme.SystemDefaultMaterialYou -> schemaOrtix(isSystemInDarkTheme)

            theme is Theme.Custom && theme.backgroundColor.isLitWell() -> lightColorScheme(
                primary = theme.primaryColor,
                onPrimary = Color(theme.primaryColorInt.getContrastColor()),
                surface = theme.backgroundColor,
                onSurface = theme.textColor,
                surfaceVariant = theme.backgroundColor
            )

            theme is Theme.Custom -> darkColorScheme(
                primary = theme.primaryColor,
                onPrimary = Color(theme.primaryColorInt.getContrastColor()),
                surface = theme.backgroundColor,
                onSurface = theme.textColor,
                surfaceVariant = theme.backgroundColor
            )

            theme is Theme.Dark -> darkColorScheme(
                primary = theme.primaryColor,
                onPrimary = Color(theme.primaryColorInt.getContrastColor()),
                surface = theme.backgroundColor,
                onSurface = theme.textColor
            )

            theme is Theme.White -> lightColorScheme(
                primary = Color(theme.accentColor),
                onPrimary = Color(theme.accentColor.getContrastColor()),
                surface = theme.backgroundColor,
                tertiary = theme.primaryColor,
                onSurface = theme.textColor
            )

            theme is Theme.BlackAndWhite -> darkColorScheme(
                primary = Color(theme.accentColor),
                onPrimary = Color(theme.accentColor.getContrastColor()),
                surface = theme.backgroundColor,
                tertiary = theme.primaryColor,
                onSurface = theme.textColor
            )

            else -> darkColorScheme
        }
    } else {
        previewColorScheme()
    }

    SideEffect {
        updateRecentsAppIcon(baseConfig, context)
    }

    val dimensions = CommonDimensions
    
    val customTypography = if (!view.isInEditMode) {
        getCustomTypography(context)
    } else {
        Typography()
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = customTypography,
        shapes = Shapes,
        content = {
            CompositionLocalProvider(
                LocalRippleConfiguration provides dynamicRippleConfiguration(),
                LocalTheme provides theme,
                LocalDimensions provides dimensions
            ) {
                content()
            }
        },
    )
}

/** I colori comuni Ortix; i valori chiari e scuri arrivano dalle risorse. */
@Composable
private fun schemaOrtix(scuro: Boolean) = (if (scuro) darkColorScheme() else lightColorScheme()).copy(
    primary = colorResource(R.color.you_primary_color),
    onPrimary = colorResource(R.color.you_on_primary_color),
    primaryContainer = colorResource(R.color.you_primary_container_color),
    onPrimaryContainer = colorResource(R.color.you_on_primary_container_color),
    secondary = colorResource(R.color.you_secondary_color),
    onSecondary = colorResource(R.color.you_on_secondary_color),
    secondaryContainer = colorResource(R.color.you_secondary_container_color),
    onSecondaryContainer = colorResource(R.color.you_on_secondary_container_color),
    tertiary = colorResource(R.color.you_primary_color),
    onTertiary = colorResource(R.color.you_on_primary_color),
    background = colorResource(R.color.you_background_color),
    onBackground = colorResource(R.color.you_neutral_text_color),
    surface = colorResource(R.color.you_background_color),
    onSurface = colorResource(R.color.you_neutral_text_color),
    surfaceVariant = colorResource(R.color.you_surface_color),
    onSurfaceVariant = colorResource(R.color.you_on_surface_variant_color),
    surfaceContainerLowest = colorResource(R.color.you_background_color),
    surfaceContainerLow = colorResource(R.color.you_dialog_background_color),
    surfaceContainer = colorResource(R.color.you_dialog_background_color),
    surfaceContainerHigh = colorResource(R.color.you_dialog_background_color),
    surfaceContainerHighest = colorResource(R.color.you_surface_color),
    outline = colorResource(R.color.you_outline_color),
    error = colorResource(R.color.you_error_color),
    onError = colorResource(R.color.you_on_error_color),
)

@Composable
private fun getCustomTypography(context: Context): Typography {
    val baseConfig = context.config
    val fontType = baseConfig.fontType
    
    val fontFamily = when (fontType) {
        FONT_TYPE_MONOSPACE -> FontFamily.Monospace
        FONT_TYPE_CUSTOM -> {
            val typeface = FontHelper.getTypeface(context)
            FontFamily(Typeface(typeface))
        }
        else -> FontFamily.Default
    }
    
    val defaultTypography = Typography()
    return Typography(
        displayLarge = defaultTypography.displayLarge.copy(fontFamily = fontFamily),
        displayMedium = defaultTypography.displayMedium.copy(fontFamily = fontFamily),
        displaySmall = defaultTypography.displaySmall.copy(fontFamily = fontFamily),
        headlineLarge = defaultTypography.headlineLarge.copy(fontFamily = fontFamily),
        headlineMedium = defaultTypography.headlineMedium.copy(fontFamily = fontFamily),
        headlineSmall = defaultTypography.headlineSmall.copy(fontFamily = fontFamily),
        titleLarge = defaultTypography.titleLarge.copy(fontFamily = fontFamily),
        titleMedium = defaultTypography.titleMedium.copy(fontFamily = fontFamily),
        titleSmall = defaultTypography.titleSmall.copy(fontFamily = fontFamily),
        bodyLarge = defaultTypography.bodyLarge.copy(fontFamily = fontFamily),
        bodyMedium = defaultTypography.bodyMedium.copy(fontFamily = fontFamily),
        bodySmall = defaultTypography.bodySmall.copy(fontFamily = fontFamily),
        labelLarge = defaultTypography.labelLarge.copy(fontFamily = fontFamily),
        labelMedium = defaultTypography.labelMedium.copy(fontFamily = fontFamily),
        labelSmall = defaultTypography.labelSmall.copy(fontFamily = fontFamily),
    )
}

val LocalTheme: ProvidableCompositionLocal<Theme> =
    staticCompositionLocalOf { Theme.Custom(1, 1, 1, 1) }

@Composable
private fun previewColorScheme() = if (isSystemInDarkTheme()) {
    darkColorScheme
} else {
    lightColorScheme
}

