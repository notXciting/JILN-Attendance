package ph.jiln.attendance.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ph.jiln.attendance.data.Profile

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

fun profileColors(profile: Profile): ProfileColors = when (profile) {
    Profile.M -> ProfileColors(Color(0xFFD3DEEF), Color(0xFF001F5B))
    Profile.W -> ProfileColors(Color(0xFFF5E1EE), Color(0xFF7A1E4D))
    Profile.YA -> ProfileColors(Color(0xFFDFF0E4), Color(0xFF14532D))
    Profile.KKB -> ProfileColors(Color(0xFFFFF1D6), Color(0xFF7C4A03))
    Profile.KIDS -> ProfileColors(Color(0xFFFFE5D9), Color(0xFF8A3B12))
    Profile.FT -> ProfileColors(Color(0xFFF4EBC4), Color(0xFF6B5B00))
    Profile.VISIT -> ProfileColors(Color(0xFFE5E7EB), Color(0xFF374151))
}

private val JilnLightColors = lightColorScheme(
    primary = JilnColors.Navy,
    onPrimary = Color.White,
    primaryContainer = JilnColors.HeaderBlue,
    onPrimaryContainer = JilnColors.NavyDark,
    secondary = JilnColors.Gold,
    onSecondary = Color.White,
    secondaryContainer = JilnColors.FtGoldBg,
    onSecondaryContainer = Color(0xFF6B5B00),
    background = JilnColors.SoftBg,
    onBackground = JilnColors.NavyDark,
    surface = Color.White,
    onSurface = JilnColors.NavyDark,
    surfaceVariant = Color(0xFFEEF2F8),
    onSurfaceVariant = JilnColors.MutedText,
    outline = JilnColors.BorderBlue,
    error = Color(0xFFBA1A1A)
)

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

@Composable
fun JilnTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = JilnLightColors,
        typography = JilnTypography,
        shapes = JilnShapes,
        content = content
    )
}
