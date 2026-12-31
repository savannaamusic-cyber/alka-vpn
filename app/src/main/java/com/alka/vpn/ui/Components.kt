package com.alka.vpn.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alka.vpn.engine.EngineState

@Composable
fun GlassCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(AlkaColors.Surface.copy(alpha = 0.72f))
            .border(1.dp, AlkaColors.Border, RoundedCornerShape(24.dp))
            .padding(18.dp)
    ) { content() }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text, // Persian has no uppercase; never transform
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
            .background(AlkaColors.Surface.copy(alpha = 0.8f))
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.size(8.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.Bold)
    }
}

/**
 * The signature central connect button: rotating neon sweep ring, pulsing
 * glow, expanding energy waves when connected. Always reflects real state.
 */
@Composable
fun ConnectButton(
    state: EngineState,
    animationsEnabled: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "connectButton")
    val rotation by infinite.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(
            tween(if (state == EngineState.Connecting) 1400 else 6000, easing = LinearEasing)
        ),
        label = "ringRotation"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0.75f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    val wave by infinite.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing)),
        label = "wave"
    )

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val connected = state is EngineState.Connected
    val busy = state == EngineState.Connecting || state == EngineState.Disconnecting

    Box(modifier = modifier.size(210.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(210.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension / 2f - 14.dp.toPx()
            // Outer glow
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(
                        AlkaColors.Primary.copy(alpha = if (connected) 0.42f else 0.20f * pulse),
                        Color.Transparent
                    ),
                    center = center, radius = radius + 26.dp.toPx()
                ),
                radius = radius + 26.dp.toPx(), center = center
            )
            // Energy waves when connected
            if (connected && animationsEnabled) {
                for (i in 0..1) {
                    val progress = (wave + i * 0.5f) % 1f
                    drawCircle(
                        color = AlkaColors.Primary.copy(alpha = (1f - progress) * 0.35f),
                        radius = radius + progress * 30.dp.toPx(),
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }
            // Track ring
            drawCircle(
                color = AlkaColors.SurfaceElevated,
                radius = radius, center = center,
                style = Stroke(width = 10.dp.toPx())
            )
            // Rotating neon sweep arc
            val sweep = when {
                connected -> 360f
                busy -> 250f
                else -> 300f
            }
            drawArc(
                brush = Brush.sweepGradient(
                    listOf(
                        AlkaColors.Secondary, AlkaColors.Primary,
                        Color(0xFF00E5A0), AlkaColors.Secondary
                    ),
                    center = center
                ),
                startAngle = if (animationsEnabled) rotation else -90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2, radius * 2),
                style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .size(158.dp)
                .graphicsLayer {
                    val s = if (pressed) 0.94f else 1f
                    scaleX = s; scaleY = s
                }
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(AlkaColors.SurfaceElevated, Color(0xFF0A120E))
                    )
                )
                .border(1.dp, AlkaColors.Border, CircleShape)
                .clickable(interactionSource = interaction, indication = null) { onTap() }
                .padding(16.dp)
        ) {
            when {
                busy -> CircularProgressIndicator(
                    color = AlkaColors.Primary,
                    strokeWidth = 4.dp,
                    modifier = Modifier.size(44.dp)
                )
                connected -> Icon(
                    Icons.Filled.Check, contentDescription = null,
                    tint = AlkaColors.Primary, modifier = Modifier.size(48.dp)
                )
                else -> Icon(
                    Icons.Filled.PowerSettingsNew, contentDescription = null,
                    tint = AlkaColors.Primary, modifier = Modifier.size(48.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = when (state) {
                    is EngineState.Connected -> "متصل"
                    EngineState.Connecting -> "در حال اتصال…"
                    EngineState.Disconnecting -> "در حال قطع…"
                    else -> "اتصال"
                },
                color = AlkaColors.TextPrimary,
                fontWeight = FontWeight.Black,
                fontSize = 15.sp,
                letterSpacing = 0.sp // Persian script breaks with tracking
            )
            Text(
                text = if (connected) "برای قطع ضربه بزنید" else "برای اتصال ضربه بزنید",
                color = AlkaColors.Muted,
                fontSize = 11.sp
            )
        }
    }
}
