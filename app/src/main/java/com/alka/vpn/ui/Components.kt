package com.alka.vpn.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alka.vpn.engine.EngineState

/** ALKANG glass card: translucent dark surface, thin emerald border. */
@Composable
fun GlassCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(AlkaColors.Surface.copy(alpha = 0.78f))
            .border(1.dp, AlkaColors.Border, RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) { content() }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = AlkaColors.Primary,
        modifier = modifier.padding(vertical = 8.dp)
    )
}

@Composable
fun StatusPill(state: EngineState) {
    val (label, color) = when (state) {
        is EngineState.Connected -> "متصل" to AlkaColors.Primary
        EngineState.Connecting -> "در حال اتصال" to Color(0xFFFFC107)
        EngineState.Disconnecting -> "در حال قطع" to Color(0xFFFFC107)
        is EngineState.Error -> "خطا" to AlkaColors.Error
        EngineState.Disconnected -> "قطع" to AlkaColors.Muted
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(AlkaColors.Surface.copy(alpha = 0.85f))
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.size(8.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.Bold)
    }
}

fun formatDuration(totalSec: Long): String {
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

fun formatSpeed(bytesPerSec: Long?): String {
    if (bytesPerSec == null || bytesPerSec < 0) return "—"
    return when {
        bytesPerSec < 1024 -> "$bytesPerSec B/s"
        bytesPerSec < 1024 * 1024 -> "%.1f KB/s".format(bytesPerSec / 1024.0)
        else -> "%.2f MB/s".format(bytesPerSec / (1024.0 * 1024.0))
    }
}

fun pingColor(ms: Long): Color = when {
    ms < 0 -> AlkaColors.Error
    ms < 250 -> AlkaColors.Primary
    ms < 700 -> Color(0xFFFFC107)
    else -> Color(0xFFFF8A50)
}
