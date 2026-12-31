package ph.jiln.attendance.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ph.jiln.attendance.data.AccentPalette
import ph.jiln.attendance.data.AccentTheme
import ph.jiln.attendance.data.AppearanceMath
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.ThemeMode

/**
 * Fixed brand colors. Navy/Gold here are the church identity used on the
 * onboarding screen, printed sheets and the dark document preview chrome —
 * they do not change with the in-app accent selection.
 */
object JilnColors {
    val Navy = Color(0xFF001F5B)
    val NavyDark = Color(0xFF0B1A3A)
    val Gold = Color(0xFFC9A227)
    val GoldLight = Color(0xFFD9BF6A)
    val HeaderBlue = Color(0xFFD3DEEF)
    val SubHeaderBlue = Color(0xFFE4EBF6)
    val SoftBg = Color(0xFFF2F5FA)
    val BorderBlue = Color(0xFFB8C4D6)
    val FtGoldBg = Color(0xFFF4EBC4)
    val RowAlt = Color(0xFFF7F9FC)
    val MutedText = Color(0xFF5A6B8C)

    /** Dark surface behind full-screen document previews (export/report/QR cards). */
    val Chrome = Color(0xFF22304D)

    /** Secondary text on the preview chrome. */
    val ChromeMuted = Color(0xFFB8C4D6)

    /** Disabled icon tint on the preview chrome. */
    val ChromeDisabled = Color(0xFF8FA3C8)
}

/**
 * Shared radius, spacing and control-size tokens. Screens should take their
 * shapes and paddings from here (or from MaterialTheme.shapes) instead of
 * inventing one-off values so every surface lands on the same scale.
 */
object JilnTokens {
    object Spacing {
        val xs: Dp = 4.dp
        val sm: Dp = 8.dp
        val md: Dp = 12.dp
        val lg: Dp = 16.dp
        val xl: Dp = 20.dp
        val xxl: Dp = 24.dp
    }

    object Radius {
        val sm: Dp = 8.dp
        val md: Dp = 12.dp
        val lg: Dp = 16.dp
        val card: Dp = 20.dp
        val xl: Dp = 24.dp
    }

    object Size {
        val touchTarget: Dp = 48.dp
        val buttonMinHeight: Dp = 52.dp
        val iconTile: Dp = 46.dp
    }

    /** Inner padding for every card surface. */
    val CardPadding: Dp = 16.dp

    /** Corner radius for pill-shaped chips and bars. */
    const val PillPercent = 50
}

data class ProfileColors(val container: Color, val content: Color)

fun profileColors(profile: Profile, dark: Boolean = false): ProfileColors =
    if (!dark) {
        when (profile) {
            Profile.M -> ProfileColors(Color(0xFFD3DEEF), Color(0xFF001F5B))
            Profile.W -> ProfileColors(Color(0xFFF5E1EE), Color(0xFF7A1E4D))
            Profile.YA -> ProfileColors(Color(0xFFDFF0E4), Color(0xFF14532D))
            Profile.KKB -> ProfileColors(Color(0xFFFFF1D6), Color(0xFF7C4A03))
            Profile.KIDS -> ProfileColors(Color(0xFFFFE5D9), Color(0xFF8A3B12))
            Profile.FT -> ProfileColors(Color(0xFFF4EBC4), Color(0xFF6B5B00))
            Profile.VISIT -> ProfileColors(Color(0xFFE5E7EB), Color(0xFF374151))
        }
    } else {
        when (profile) {
            Profile.M -> ProfileColors(Color(0xFF22355C), Color(0xFFBCD2F5))
            Profile.W -> ProfileColors(Color(0xFF3D1F36), Color(0xFFF5C8E4))
            Profile.YA -> ProfileColors(Color(0xFF1E3A2A), Color(0xFFB7E4C7))
            Profile.KKB -> ProfileColors(Color(0xFF3D2F14), Color(0xFFFFE1A8))
            Profile.KIDS -> ProfileColors(Color(0xFF3D2417), Color(0xFFFFD2B8))
            Profile.FT -> ProfileColors(Color(0xFF3A3312), Color(0xFFEAD98B))
            Profile.VISIT -> ProfileColors(Color(0xFF2A3140), Color(0xFFD7DEE8))
        }
    }

/** Primary (accent) colors per accent choice, light and dark. */
private data class AccentColors(
    val primaryLight: Color,
    val containerLight: Color,
    val onContainerLight: Color,
    val primaryDark: Color,
    val containerDark: Color,
    val onContainerDark: Color
)

private fun accentColors(accent: AccentTheme): AccentColors = when (accent) {
    AccentTheme.NAVY_GOLD -> AccentColors(
        primaryLight = Color(0xFF001F5B), containerLight = Color(0xFFD3DEEF),
        onContainerLight = Color(0xFF0B1A3A),
        primaryDark = Color(0xFF8FB0E8), containerDark = Color(0xFF22355C),
        onContainerDark = Color(0xFFD3DEEF)
    )
    AccentTheme.ROYAL_BLUE -> AccentColors(
        primaryLight = Color(0xFF1E40AF), containerLight = Color(0xFFDCE6FA),
        onContainerLight = Color(0xFF172554),
        primaryDark = Color(0xFF93B4FF), containerDark = Color(0xFF24365E),
        onContainerDark = Color(0xFFDCE6FA)
    )
    AccentTheme.FOREST -> AccentColors(
        primaryLight = Color(0xFF166534), containerLight = Color(0xFFDCF0E2),
        onContainerLight = Color(0xFF14532D),
        primaryDark = Color(0xFF7FCB9B), containerDark = Color(0xFF1E3A2A),
        onContainerDark = Color(0xFFDCF0E2)
    )
    AccentTheme.BURGUNDY -> AccentColors(
        primaryLight = Color(0xFF991B1B), containerLight = Color(0xFFF7E0E0),
        onContainerLight = Color(0xFF4C0519),
        primaryDark = Color(0xFFF0A3A3), containerDark = Color(0xFF3D1A24),
        onContainerDark = Color(0xFFF7E0E0)
    )
    AccentTheme.BLACK_WHITE -> AccentColors(
        primaryLight = Color(0xFF111827), containerLight = Color(0xFFE5E7EB),
        onContainerLight = Color(0xFF111827),
        primaryDark = Color(0xFFE5E7EB), containerDark = Color(0xFF2A3140),
        onContainerDark = Color(0xFFE5E7EB)
    )
    AccentTheme.TEAL -> AccentColors(
        primaryLight = Color(0xFF0F766E), containerLight = Color(0xFFCCFBF1),
        onContainerLight = Color(0xFF134E4A),
        primaryDark = Color(0xFF5EEAD4), containerDark = Color(0xFF134E4A),
        onContainerDark = Color(0xFFCCFBF1)
    )
    AccentTheme.PURPLE -> AccentColors(
        primaryLight = Color(0xFF6B21A8), containerLight = Color(0xFFF3E8FF),
        onContainerLight = Color(0xFF3B0764),
        primaryDark = Color(0xFFD8B4FE), containerDark = Color(0xFF3B1E5E),
        onContainerDark = Color(0xFFF3E8FF)
    )
    AccentTheme.ROSE -> AccentColors(
        primaryLight = Color(0xFFBE185D), containerLight = Color(0xFFFCE7F3),
        onContainerLight = Color(0xFF831843),
        primaryDark = Color(0xFFF9A8D4), containerDark = Color(0xFF4A1D3A),
        onContainerDark = Color(0xFFFCE7F3)
    )
}

/**
 * The full Material 3 color scheme for the app. Every role is spelled out so
 * no component (dialogs, menus, sheets, default text fields, dividers) falls
 * back to the purple-neutral M3 baseline palette.
 *
 * Gold note: gold (#C9A227) is only ~2.4:1 against white, so `onSecondary`
 * is navy ink rather than white, and gold text on light surfaces must use
 * [JilnExtraColors.goldInk] instead of `secondary`.
 */
internal fun jilnColorScheme(dark: Boolean, accent: AccentTheme): ColorScheme {
    val a = accentColors(accent)
    return if (!dark) {
        lightColorScheme(
            primary = a.primaryLight,
            onPrimary = Color.White,
            primaryContainer = a.containerLight,
            onPrimaryContainer = a.onContainerLight,
            secondary = Color(0xFFC9A227),
            onSecondary = Color(0xFF0B1A3A),
            secondaryContainer = Color(0xFFF4EBC4),
            onSecondaryContainer = Color(0xFF6B5B00),
            tertiary = Color(0xFFD9BF6A),
            onTertiary = Color(0xFF241B00),
            tertiaryContainer = Color(0xFFFFF6E0),
            onTertiaryContainer = Color(0xFF0B1A3A),
            background = Color(0xFFF2F5FA),
            onBackground = Color(0xFF0B1A3A),
            surface = Color.White,
            onSurface = Color(0xFF0B1A3A),
            surfaceVariant = Color(0xFFEEF2F8),
            onSurfaceVariant = Color(0xFF5A6B8C),
            surfaceTint = a.primaryLight,
            surfaceBright = Color(0xFFF9FBFD),
            surfaceDim = Color(0xFFDCE3EE),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFF7F9FC),
            surfaceContainer = Color(0xFFF2F5FA),
            surfaceContainerHigh = Color(0xFFE9EFF7),
            surfaceContainerHighest = Color(0xFFE0E8F3),
            inverseSurface = Color(0xFF22304D),
            inverseOnSurface = Color(0xFFF2F5FA),
            inversePrimary = Color(0xFF8FB0E8),
            outline = Color(0xFFB8C4D6),
            outlineVariant = Color(0xFFCBD5E3),
            error = Color(0xFFBA1A1A),
            onError = Color.White,
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
            scrim = Color(0xFF000000)
        )
    } else {
        darkColorScheme(
            primary = a.primaryDark,
            onPrimary = Color(0xFF0B1A3A),
            primaryContainer = a.containerDark,
            onPrimaryContainer = a.onContainerDark,
            secondary = Color(0xFFDDB84F),
            onSecondary = Color(0xFF241B00),
            secondaryContainer = Color(0xFF3A3312),
            onSecondaryContainer = Color(0xFFE8D48A),
            tertiary = Color(0xFFD9BF6A),
            onTertiary = Color(0xFF241B00),
            tertiaryContainer = Color(0xFF33270E),
            onTertiaryContainer = Color(0xFFF0E2B6),
            background = Color(0xFF0D1526),
            onBackground = Color(0xFFE6EDF9),
            surface = Color(0xFF1A2947),
            onSurface = Color(0xFFE6EDF9),
            surfaceVariant = Color(0xFF22355C),
            onSurfaceVariant = Color(0xFFA9BCDD),
            surfaceTint = a.primaryDark,
            surfaceBright = Color(0xFF2B4068),
            surfaceDim = Color(0xFF0A1120),
            surfaceContainerLowest = Color(0xFF0A1120),
            surfaceContainerLow = Color(0xFF131F37),
            surfaceContainer = Color(0xFF1E2F50),
            surfaceContainerHigh = Color(0xFF24375C),
            surfaceContainerHighest = Color(0xFF2B4068),
            inverseSurface = Color(0xFFE6EDF9),
            inverseOnSurface = Color(0xFF1A2947),
            inversePrimary = a.primaryLight,
            outline = Color(0xFF43577D),
            outlineVariant = Color(0xFF33486F),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
            scrim = Color(0xFF000000)
        )
    }
}

/**
 * Semantic colors that Material 3 does not model: gold ink for light
 * surfaces, the accent-aware hero card, and success/warning tones.
 */
@Immutable
data class JilnExtraColors(
    /** Gold-family text/icons on light surfaces (>= 4.5:1 on white and the app background). */
    val goldInk: Color,
    /** Top of the Home hero gradient; follows the selected accent. */
    val heroTop: Color,
    /** Bottom of the Home hero gradient (darkened). */
    val heroBottom: Color,
    /** Primary text/icon color on the hero card. */
    val onHero: Color,
    /** Accent graphic color on the hero card (progress bar). */
    val heroAccent: Color,
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color
)

internal fun jilnExtraColors(dark: Boolean, scheme: ColorScheme): JilnExtraColors =
    if (!dark) {
        JilnExtraColors(
            goldInk = Color(0xFF8A6B0F),
            heroTop = scheme.primary,
            heroBottom = lerp(scheme.primary, Color.Black, 0.28f),
            onHero = scheme.onPrimary,
            heroAccent = scheme.secondary,
            success = Color(0xFF15803D),
            successContainer = Color(0xFFDCFCE7),
            onSuccessContainer = Color(0xFF14532D),
            warning = Color(0xFFB45309),
            warningContainer = Color(0xFFFEF3C7),
            onWarningContainer = Color(0xFF78350F)
        )
    } else {
        JilnExtraColors(
            goldInk = scheme.secondary,
            heroTop = scheme.primaryContainer,
            heroBottom = lerp(scheme.primaryContainer, Color.Black, 0.35f),
            onHero = scheme.onPrimaryContainer,
            heroAccent = scheme.secondary,
            success = Color(0xFF86EFAC),
            successContainer = Color(0xFF1E3A2A),
            onSuccessContainer = Color(0xFFB7E4C7),
            warning = Color(0xFFFCD34D),
            warningContainer = Color(0xFF3A2C0A),
            onWarningContainer = Color(0xFFFDE68A)
        )
    }

/** All 15 Material 3 text roles, so screens never need ad-hoc weights or sizes. */
private val JilnTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 57.sp,
        lineHeight = 64.sp,
        letterSpacing = (-0.25).sp
    ),
    displayMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 45.sp,
        lineHeight = 52.sp,
        letterSpacing = 0.sp
    ),
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 44.sp,
        letterSpacing = 0.sp
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.1).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.1).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = 0.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp
    )
)

private val JilnShapes = Shapes(
    small = RoundedCornerShape(JilnTokens.Radius.sm),
    medium = RoundedCornerShape(JilnTokens.Radius.lg),
    large = RoundedCornerShape(JilnTokens.Radius.card),
    extraLarge = RoundedCornerShape(28.dp)
)

/** Tabular figures for counts, dates, percentages and phone numbers. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

/** True when the effective theme is dark (mode + system). Used for profile badge colors. */
val LocalIsDark = staticCompositionLocalOf { false }

/** Semantic colors beyond Material 3; provided by [JilnTheme]. */
val LocalJilnExtras = staticCompositionLocalOf {
    jilnExtraColors(false, jilnColorScheme(false, AccentTheme.NAVY_GOLD))
}

/** Whether the effective theme is dark for the given mode + system setting. */
fun isDarkTheme(mode: ThemeMode, systemDark: Boolean): Boolean = when (mode) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/**
 * Swaps the accent roles of [base] for a palette derived from a custom seed
 * (5.2). Text on the accent is chosen for contrast by [AccentPalette], so a
 * bright seed can never leave white-on-yellow buttons.
 */
internal fun customSeedScheme(base: ColorScheme, dark: Boolean, seedArgb: Int): ColorScheme {
    val p = AccentPalette.fromSeed(seedArgb)
    val primaryArgb = if (dark) p.primaryDark else p.primaryLight
    val primary = Color(primaryArgb)
    // White or black, whichever passes 4.5:1 on the generated primary.
    val onPrimary = Color(AccentPalette.textOn(primaryArgb))
    val container = Color(if (dark) p.containerDark else p.containerLight)
    val onContainer = Color(if (dark) p.onContainerDark else p.onContainerLight)
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = container,
        onPrimaryContainer = onContainer,
        surfaceTint = primary,
        inversePrimary = primary
    )
}

@Composable
fun JilnTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    accent: AccentTheme = AccentTheme.NAVY_GOLD,
    textScale: Float = 1f,
    uiScale: Float = 1f,
    materialYou: Boolean = false,
    customAccentSeed: Int = 0,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val dark = isDarkTheme(themeMode, systemDark)
    val context = LocalContext.current
    val baseDensity = LocalDensity.current
    val adjustedUiScale = AppearanceMath.uiScale(uiScale)
    val density = Density(
        density = baseDensity.density * adjustedUiScale,
        fontScale = AppearanceMath.densityFontScale(
            systemFontScale = baseDensity.fontScale,
            textScale = textScale,
            uiScale = adjustedUiScale
        )
    )
    // Material You (wallpaper colors) on Android 12+; a custom accent seed
    // next; otherwise the eight hand-tuned accents.
    val scheme = when {
        materialYou && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        customAccentSeed != 0 -> customSeedScheme(jilnColorScheme(dark, accent), dark, customAccentSeed)
        else -> jilnColorScheme(dark, accent)
    }
    val extras = jilnExtraColors(dark, scheme)
    CompositionLocalProvider(
        LocalDensity provides density,
        LocalIsDark provides dark,
        LocalJilnExtras provides extras
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = JilnTypography,
            shapes = JilnShapes,
            content = content
        )
    }
}
