package ph.jiln.attendance.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ph.jiln.attendance.data.AccentTheme
import ph.jiln.attendance.data.AppearanceMath
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.ThemeMode

/**
 * Fixed brand colors. Navy/Gold here are the church identity used on the
 * onboarding screen, the home hero card and printed sheets — they do not
 * change with the in-app accent selection.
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
}

internal fun jilnColorScheme(dark: Boolean, accent: AccentTheme): ColorScheme {
    val a = accentColors(accent)
    val secondary = Color(0xFFC9A227)
    val secondaryLight = Color(0xFFD9BF6A)
    return if (!dark) {
        lightColorScheme(
            primary = a.primaryLight,
            onPrimary = Color.White,
            primaryContainer = a.containerLight,
            onPrimaryContainer = a.onContainerLight,
            secondary = secondary,
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFF4EBC4),
            onSecondaryContainer = Color(0xFF6B5B00),
            tertiary = secondaryLight,
            onTertiary = Color(0xFF241B00),
            tertiaryContainer = Color(0xFFFFF6E0),
            onTertiaryContainer = Color(0xFF0B1A3A),
            background = Color(0xFFF2F5FA),
            onBackground = Color(0xFF0B1A3A),
            surface = Color.White,
            onSurface = Color(0xFF0B1A3A),
            surfaceVariant = Color(0xFFEEF2F8),
            onSurfaceVariant = Color(0xFF5A6B8C),
            outline = Color(0xFFB8C4D6),
            error = Color(0xFFBA1A1A),
            onError = Color.White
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
            tertiary = secondaryLight,
            onTertiary = Color(0xFF241B00),
            tertiaryContainer = Color(0xFF33270E),
            onTertiaryContainer = Color(0xFFF0E2B6),
            background = Color(0xFF0D1526),
            onBackground = Color(0xFFE6EDF9),
            surface = Color(0xFF1A2947),
            onSurface = Color(0xFFE6EDF9),
            surfaceVariant = Color(0xFF22355C),
            onSurfaceVariant = Color(0xFFA9BCDD),
            outline = Color(0xFF43577D),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005)
        )
    }
}

private val JilnTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp
    )
)

private val JilnShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/** True when the effective theme is dark (mode + system). Used for profile badge colors. */
val LocalIsDark = staticCompositionLocalOf { false }

/** Whether the effective theme is dark for the given mode + system setting. */
fun isDarkTheme(mode: ThemeMode, systemDark: Boolean): Boolean = when (mode) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun JilnTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    accent: AccentTheme = AccentTheme.NAVY_GOLD,
    textScale: Float = 1f,
    uiScale: Float = 1f,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val dark = isDarkTheme(themeMode, systemDark)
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
    CompositionLocalProvider(LocalDensity provides density, LocalIsDark provides dark) {
        MaterialTheme(
            colorScheme = jilnColorScheme(dark, accent),
            typography = JilnTypography,
            shapes = JilnShapes,
            content = content
        )
    }
}
