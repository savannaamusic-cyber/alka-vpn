package com.alka.vpn.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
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

object AlkaColors {
    val Background = Color(0xFF080B0A)
    val Surface = Color(0xFF111815)
    val SurfaceElevated = Color(0xFF16211B)
    val Primary = Color(0xFF39FF88)
    val Secondary = Color(0xFF00C878)
    val TextPrimary = Color(0xFFF4FFF8)
    val Muted = Color(0xFF83958A)
    val Error = Color(0xFFFF5252)
    val Border = Color(0xFF39FF88).copy(alpha = 0.22f)

    val emeraldGradient = Brush.linearGradient(
        listOf(Color(0xFF00C878), Color(0xFF39FF88), Color(0xFF00E5A0))
    )
    val darkGradient = Brush.verticalGradient(
        listOf(Color(0xFF0B1712), Background, Color(0xFF06110C))
    )
}

private val scheme = darkColorScheme(
    primary = AlkaColors.Primary,
    onPrimary = Color(0xFF04240F),
    secondary = AlkaColors.Secondary,
    background = AlkaColors.Background,
    onBackground = AlkaColors.TextPrimary,
    surface = AlkaColors.Surface,
    onSurface = AlkaColors.TextPrimary,
    surfaceVariant = AlkaColors.SurfaceElevated,
    onSurfaceVariant = AlkaColors.Muted,
    error = AlkaColors.Error,
    outline = AlkaColors.Border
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
// ALKA wordmark) keeps its tracking.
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
fun AlkaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography) {
        // Bare Text() calls (no explicit style) inherit Vazirmatn too.
        CompositionLocalProvider(
            LocalTextStyle provides TextStyle(fontFamily = Vazirmatn, letterSpacing = 0.sp),
            content = content
        )
    }
}
