package com.alka.vpn.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.alka.vpn.R

/** Brand constants (state colors stay recognizable in both themes). */
object AlkaColors {
    val Primary = Color(0xFF00C878)
    val PrimaryBright = Color(0xFF39FF88)
    val Connected = Color(0xFF14D95F)
    val Error = Color(0xFFFF5252)
    val Warning = Color(0xFFFFC107)

    val emeraldGradient = Brush.linearGradient(
        listOf(Color(0xFF00C878), Color(0xFF39FF88), Color(0xFF00E5A0))
    )
}

private val darkScheme = darkColorScheme(
    primary = AlkaColors.PrimaryBright,
    onPrimary = Color(0xFF04240F),
    primaryContainer = Color(0xFF0B3D24),
    onPrimaryContainer = Color(0xFFB9FFD6),
    secondary = AlkaColors.Primary,
    onSecondary = Color(0xFF04240F),
    background = Color(0xFF080B0A),
    onBackground = Color(0xFFF4FFF8),
    surface = Color(0xFF111815),
    onSurface = Color(0xFFF4FFF8),
    surfaceVariant = Color(0xFF16211B),
    onSurfaceVariant = Color(0xFF9DB3A6),
    error = AlkaColors.Error,
    onError = Color(0xFF2B0000),
    outline = Color(0xFF2E4A3A),
    outlineVariant = Color(0xFF1E3328)
)

private val lightScheme = lightColorScheme(
    primary = Color(0xFF007A45),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC9F5DC),
    onPrimaryContainer = Color(0xFF00391F),
    secondary = Color(0xFF00A862),
    onSecondary = Color.White,
    background = Color(0xFFF2F7F3),
    onBackground = Color(0xFF0C1F14),
    surface = Color.White,
    onSurface = Color(0xFF0C1F14),
    surfaceVariant = Color(0xFFE3EFE6),
    onSurfaceVariant = Color(0xFF4A6353),
    error = Color(0xFFD32F2F),
    onError = Color.White,
    outline = Color(0xFF9DBFA9),
    outlineVariant = Color(0xFFCFE3D6)
)

/** Vazirmatn — Persian UI typeface (also covers Latin technical terms). */
val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_medium, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
    Font(R.font.vazirmatn_bold, FontWeight.ExtraBold),
    Font(R.font.vazirmatn_bold, FontWeight.Black)
)

// letterSpacing stays 0 for Persian styles: any tracking breaks the
// connected letterforms of Persian script. Only displayLarge (Latin
// ALKANG wordmark) keeps its tracking.
private val typography = Typography(
    displayLarge = TextStyle(fontFamily = Vazirmatn, fontWeight = FontWeight.Black, fontSize = 40.sp, letterSpacing = 2.sp),
    displayMedium = TextStyle(fontFamily = Vazirmatn, fontWeight = FontWeight.ExtraBold, fontSize = 32.sp, letterSpacing = 0.sp),
    displaySmall = TextStyle(fontFamily = Vazirmatn, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, letterSpacing = 0.sp),
    headlineLarge = TextStyle(fontFamily = Vazirmatn, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, letterSpacing = 0.sp),
    headlineMedium = TextStyle(fontFamily = Vazirmatn, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, letterSpacing = 0.sp),
    headlineSmall = TextStyle(fontFamily = Vazirmatn, fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = 0.sp),
    titleLarge = TextStyle(fontFamily = Vazirmatn, fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = 0.sp),
    titleMedium = TextStyle(fontFamily = Vazirmatn, fontWeight = FontWeight.Bold, fontSize = 16.sp, letterSpacing = 0.sp),
    titleSmall = TextStyle(fontFamily = Vazirmatn, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, letterSpacing = 0.sp),
    bodyLarge = TextStyle(fontFamily = Vazirmatn, fontSize = 16.sp, letterSpacing = 0.sp),
    bodyMedium = TextStyle(fontFamily = Vazirmatn, fontSize = 14.sp, letterSpacing = 0.sp),
    bodySmall = TextStyle(fontFamily = Vazirmatn, fontSize = 12.sp, letterSpacing = 0.sp),
    labelLarge = TextStyle(fontFamily = Vazirmatn, fontWeight = FontWeight.Bold, fontSize = 14.sp, letterSpacing = 0.sp),
    labelMedium = TextStyle(fontFamily = Vazirmatn, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 0.sp),
    labelSmall = TextStyle(fontFamily = Vazirmatn, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 0.sp)
)

@Composable
fun AlkaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) darkScheme else lightScheme,
        typography = typography
    ) {
        // Bare Text() calls (no explicit style) inherit Vazirmatn too.
        CompositionLocalProvider(
            LocalTextStyle provides TextStyle(fontFamily = Vazirmatn, letterSpacing = 0.sp),
            content = content
        )
    }
}
