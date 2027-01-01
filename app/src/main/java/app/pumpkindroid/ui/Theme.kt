package app.pumpkindroid.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import app.pumpkindroid.data.Appearance
import app.pumpkindroid.data.ThemeMode

val PumpkinOrange = Color(0xFFF97316)
val PumpkinDeep = Color(0xFFC2410C)
val RunningGreen = Color(0xFF6BE38B)
val WarnAmber = Color(0xFFF5C518)
val DangerRed = Color(0xFFF87171)
val EndfieldYellow = Color(0xFFF2C230)

private val DarkColors = darkColorScheme(
    primary = EndfieldYellow,
    onPrimary = Color(0xFF1A1608),
    primaryContainer = Color(0xFF3B3210),
    onPrimaryContainer = Color(0xFFF8E7B0),
    secondary = Color(0xFFB9C0C7),
    onSecondary = Color(0xFF1B1F23),
    secondaryContainer = Color(0xFF2B3137),
    onSecondaryContainer = Color(0xFFDDE3E8),
    background = Color(0xFF121416),
    onBackground = Color(0xFFE8E5DC),
    surface = Color(0xFF191C1F),
    onSurface = Color(0xFFE8E5DC),
    surfaceVariant = Color(0xFF23272B),
    onSurfaceVariant = Color(0xFFB4B6B2),
    outline = Color(0xFF4A5056),
    error = DangerRed,
    onError = Color(0xFF2A0A0A),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFFD9A400),
    onPrimary = Color(0xFF1A1608),
    primaryContainer = Color(0xFFF6E6AE),
    onPrimaryContainer = Color(0xFF2B2100),
    secondary = Color(0xFF4D545A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0E2E4),
    onSecondaryContainer = Color(0xFF1B1F23),
    background = Color(0xFFF1EFE8),
    onBackground = Color(0xFF1A1C1E),
    surface = Color(0xFFFAF9F4),
    onSurface = Color(0xFF1A1C1E),
    surfaceVariant = Color(0xFFE5E2D8),
    onSurfaceVariant = Color(0xFF4D5257),
    outline = Color(0xFFA8A599),
    error = Color(0xFFB3261E),
    onError = Color.White,
)

/** 终末地式切角：对角切两个角，硬朗但不扎手。 */
val EndfieldShapes = Shapes(
    extraSmall = CutCornerShape(topStart = 0.dp, topEnd = 5.dp, bottomEnd = 0.dp, bottomStart = 5.dp),
    small = CutCornerShape(topStart = 0.dp, topEnd = 8.dp, bottomEnd = 0.dp, bottomStart = 8.dp),
    medium = CutCornerShape(topStart = 0.dp, topEnd = 12.dp, bottomEnd = 0.dp, bottomStart = 12.dp),
    large = CutCornerShape(topStart = 0.dp, topEnd = 16.dp, bottomEnd = 0.dp, bottomStart = 16.dp),
    extraLarge = CutCornerShape(topStart = 0.dp, topEnd = 20.dp, bottomEnd = 0.dp, bottomStart = 20.dp),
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
    MaterialTheme(colorScheme = scheme, shapes = EndfieldShapes, content = content)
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
            outline = lerp(variant, Color(0xFF8A9198), 0.5f),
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
            outline = lerp(variant, Color(0xFF7B786E), 0.45f),
        )
    }
}

private fun readableOn(color: Color): Color =
    if (color.luminance() > 0.5f) Color(0xFF1A1A1A) else Color.White
