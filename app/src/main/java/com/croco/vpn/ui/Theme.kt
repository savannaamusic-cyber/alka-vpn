package com.croco.vpn.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object CrocoColors {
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
    primary = CrocoColors.Primary,
    onPrimary = Color(0xFF04240F),
    secondary = CrocoColors.Secondary,
    background = CrocoColors.Background,
    onBackground = CrocoColors.TextPrimary,
    surface = CrocoColors.Surface,
    onSurface = CrocoColors.TextPrimary,
    surfaceVariant = CrocoColors.SurfaceElevated,
    onSurfaceVariant = CrocoColors.Muted,
    error = CrocoColors.Error,
    outline = CrocoColors.Border
)

private val typography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.Black, fontSize = 40.sp, letterSpacing = 2.sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 26.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 16.sp),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 14.sp, letterSpacing = 1.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
)

@Composable
fun CrocoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
