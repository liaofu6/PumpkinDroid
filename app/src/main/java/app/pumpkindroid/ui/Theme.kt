package app.pumpkindroid.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import app.pumpkindroid.data.Appearance
import app.pumpkindroid.data.ThemeMode

val PumpkinOrange = Color(0xFFF97316)
val PumpkinDeep = Color(0xFFC2410C)
val RunningGreen = Color(0xFF4ADE80)
val WarnAmber = Color(0xFFFBBF24)
val DangerRed = Color(0xFFF87171)

private val DarkColors = darkColorScheme(
    primary = PumpkinOrange,
    onPrimary = Color(0xFF1D1006),
    primaryContainer = Color(0xFF53280A),
    onPrimaryContainer = Color(0xFFFFDCC4),
    secondary = Color(0xFFBFC9B2),
    onSecondary = Color(0xFF1B2116),
    secondaryContainer = Color(0xFF343D2B),
    onSecondaryContainer = Color(0xFFDBE5CE),
    background = Color(0xFF12100E),
    onBackground = Color(0xFFEDE6DF),
    surface = Color(0xFF1A1714),
    onSurface = Color(0xFFEDE6DF),
    surfaceVariant = Color(0xFF27211B),
    onSurfaceVariant = Color(0xFFCBBFB3),
    outline = Color(0xFF4C433A),
    error = DangerRed,
    onError = Color(0xFF2A0A0A),
)

private val LightColors = lightColorScheme(
    primary = PumpkinDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDCC4),
    onPrimaryContainer = Color(0xFF331200),
    secondary = Color(0xFF55624B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9E6CB),
    onSecondaryContainer = Color(0xFF141E0C),
    background = Color(0xFFFFF8F2),
    onBackground = Color(0xFF1F1B17),
    surface = Color(0xFFFFFCF9),
    onSurface = Color(0xFF1F1B17),
    surfaceVariant = Color(0xFFF2E5D9),
    onSurfaceVariant = Color(0xFF514539),
    outline = Color(0xFFB6A697),
    error = Color(0xFFB3261E),
    onError = Color.White,
)

@Composable
fun PumpkinTheme(
    appearance: Appearance = Appearance(),
    content: @Composable () -> Unit,
) {
    val dark = when (appearance.themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val scheme = remember(appearance, dark) { buildScheme(appearance, dark) }
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Flat, per-preset background with the chosen accent folded into the Material 3 slots. */
private fun buildScheme(appearance: Appearance, dark: Boolean): ColorScheme {
    val accent = appearance.accent.color
    val preset = appearance.background
    val custom = appearance.customBackground?.let { Color(it) }

    val background = when {
        custom == null && dark -> preset.darkBackground
        custom == null -> preset.lightBackground
        dark -> lerp(custom, Color.Black, 0.87f)
        else -> custom
    }
    val surface = when {
        custom == null && dark -> preset.darkSurface
        custom == null -> preset.lightSurface
        dark -> lerp(custom, Color.Black, 0.80f)
        else -> lerp(custom, Color.White, 0.28f)
    }
    val variant = when {
        custom == null && dark -> preset.darkVariant
        custom == null -> preset.lightVariant
        dark -> lerp(custom, Color.Black, 0.70f)
        else -> lerp(custom, Color.Black, 0.07f)
    }
    val onBackground = readableOn(background)
    val onSurface = readableOn(surface)
    val onVariant = lerp(onSurface, background, 0.25f)

    return if (dark) {
        val primary = if (accent.luminance() < 0.35f) lerp(accent, Color.White, 0.35f) else accent
        DarkColors.copy(
            primary = primary,
            onPrimary = readableOn(primary),
            primaryContainer = lerp(primary, background, 0.62f),
            onPrimaryContainer = lerp(primary, Color.White, 0.72f),
            background = background,
            onBackground = onBackground,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = variant,
            onSurfaceVariant = onVariant,
            outline = lerp(variant, Color(0xFF6B6259), 0.55f),
        )
    } else {
        val primary = if (accent.luminance() > 0.58f) lerp(accent, Color(0xFF1B1512), 0.22f) else accent
        LightColors.copy(
            primary = primary,
            onPrimary = readableOn(primary),
            primaryContainer = lerp(primary, background, 0.76f),
            onPrimaryContainer = lerp(primary, Color.Black, 0.55f),
            background = background,
            onBackground = onBackground,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = variant,
            onSurfaceVariant = onVariant,
            outline = lerp(variant, Color(0xFF8A7A6A), 0.45f),
        )
    }
}

private fun readableOn(color: Color): Color =
    if (color.luminance() > 0.5f) Color(0xFF231A12) else Color.White
