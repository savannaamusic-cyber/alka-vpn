package com.croco.vpn.ui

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
import com.croco.vpn.engine.EngineState

@Composable
fun GlassCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(CrocoColors.Surface.copy(alpha = 0.72f))
            .border(1.dp, CrocoColors.Border, RoundedCornerShape(24.dp))
            .padding(18.dp)
    ) { content() }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelLarge,
        color = CrocoColors.Primary,
        modifier = modifier.padding(vertical = 8.dp)
    )
}

@Composable
fun StatusPill(state: EngineState) {
    val (label, color) = when (state) {
        is EngineState.Connected -> "CONNECTED" to CrocoColors.Primary
        EngineState.Connecting -> "CONNECTING" to Color(0xFFFFC107)
        EngineState.Disconnecting -> "DISCONNECTING" to Color(0xFFFFC107)
        is EngineState.Error -> "ERROR" to CrocoColors.Error
        EngineState.Disconnected -> "DISCONNECTED" to CrocoColors.Muted
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(CrocoColors.Surface.copy(alpha = 0.8f))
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
                        CrocoColors.Primary.copy(alpha = if (connected) 0.42f else 0.20f * pulse),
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
                        color = CrocoColors.Primary.copy(alpha = (1f - progress) * 0.35f),
                        radius = radius + progress * 30.dp.toPx(),
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }
            // Track ring
            drawCircle(
                color = CrocoColors.SurfaceElevated,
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
                        CrocoColors.Secondary, CrocoColors.Primary,
                        Color(0xFF00E5A0), CrocoColors.Secondary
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
                        listOf(CrocoColors.SurfaceElevated, Color(0xFF0A120E))
                    )
                )
                .border(1.dp, CrocoColors.Border, CircleShape)
                .clickable(interactionSource = interaction, indication = null) { onTap() }
                .padding(16.dp)
        ) {
            when {
                busy -> CircularProgressIndicator(
                    color = CrocoColors.Primary,
                    strokeWidth = 4.dp,
                    modifier = Modifier.size(44.dp)
                )
                connected -> Icon(
                    Icons.Filled.Check, contentDescription = null,
                    tint = CrocoColors.Primary, modifier = Modifier.size(48.dp)
                )
                else -> Icon(
                    Icons.Filled.PowerSettingsNew, contentDescription = null,
                    tint = CrocoColors.Primary, modifier = Modifier.size(48.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = when (state) {
                    is EngineState.Connected -> "CONNECTED"
                    EngineState.Connecting -> "CONNECTING"
                    EngineState.Disconnecting -> "DISCONNECTING"
                    else -> "CONNECT"
                },
                color = CrocoColors.TextPrimary,
                fontWeight = FontWeight.Black,
                fontSize = 15.sp,
                letterSpacing = 2.sp
            )
            Text(
                text = if (connected) "Tap to disconnect" else "Tap to connect",
                color = CrocoColors.Muted,
                fontSize = 11.sp
            )
        }
    }
}
