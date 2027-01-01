package com.alka.vpn.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alka.vpn.engine.EngineState
import kotlin.math.cos
import kotlin.math.sin

/**
 * ALKANG connect button (3.2): round button with a gradient colored ring,
 * soft status glow and a glossy, natural-looking spider in the middle
 * (jointed legs, shiny abdomen, eyes, glass highlight). Effects live on
 * the button only; home stays quiet. Color = real state: neutral ->
 * amber (connecting) -> green (connected), red on failure, then back.
 * Tapping while connecting cancels.
 */
@Composable
fun SpiderConnectButton(
    state: EngineState,
    hapticsEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 200.dp
) {
    val haptics = LocalHapticFeedback.current
    val ringTarget = when (state) {
        is EngineState.Connected -> AlkaColors.Connected
        EngineState.Connecting, EngineState.Disconnecting -> AlkaColors.Warning
        is EngineState.Error -> AlkaColors.Error
        EngineState.Disconnected -> MaterialTheme.colorScheme.outline
    }
    val ring by animateColorAsState(ringTarget, tween(350), label = "ringColor")
    val fill by animateColorAsState(
        when (state) {
            is EngineState.Connected -> AlkaColors.Connected.copy(alpha = 0.16f)
            is EngineState.Error -> AlkaColors.Error.copy(alpha = 0.14f)
            EngineState.Connecting, EngineState.Disconnecting ->
                AlkaColors.Warning.copy(alpha = 0.10f)
            EngineState.Disconnected -> MaterialTheme.colorScheme.surface
        },
        tween(350), label = "fillColor"
    )
    val label = when (state) {
        is EngineState.Connected -> "قطع کن"
        EngineState.Connecting -> "لغو"
        EngineState.Disconnecting -> "در حال قطع…"
        is EngineState.Error -> "تلاش دوباره"
        EngineState.Disconnected -> "وصل شو"
    }
    val spiderBase = when (state) {
        is EngineState.Connected -> AlkaColors.Connected
        is EngineState.Error -> AlkaColors.Error
        EngineState.Connecting, EngineState.Disconnecting -> AlkaColors.Warning
        EngineState.Disconnected -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .shadow(
                    elevation = if (state is EngineState.Disconnected) 6.dp else 18.dp,
                    shape = CircleShape,
                    ambientColor = ring,
                    spotColor = ring
                )
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            fill.copy(alpha = (fill.alpha + 0.10f).coerceAtMost(1f)),
                            fill
                        )
                    )
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = true, color = ring),
                    enabled = state !is EngineState.Disconnecting
                ) {
                    if (hapticsEnabled) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    onClick()
                }
                .semantics {
                    role = Role.Button
                    contentDescription = label
                },
            contentAlignment = Alignment.Center
        ) {
            // Gradient ring + inner hairline, drawn over the fill.
            Canvas(Modifier.size(size)) {
                val stroke = this.size.minDimension * 0.028f
                drawCircle(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            ring, ring.copy(alpha = 0.45f), ring,
                            ring.copy(alpha = 0.75f), ring
                        )
                    ),
                    radius = this.size.minDimension / 2f - stroke / 2f,
                    style = Stroke(width = stroke)
                )
                drawCircle(
                    color = ring.copy(alpha = 0.28f),
                    radius = this.size.minDimension / 2f - stroke * 2.1f,
                    style = Stroke(width = stroke * 0.35f)
                )
            }
            SpiderIcon(color = spiderBase, modifier = Modifier.size(size * 0.46f))
        }
        Spacer(Modifier.height(16.dp))
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

/**
 * Glossy spider: eight jointed legs (hip-knee-ankle-foot curves), shiny
 * gradient abdomen with a marking, round head, eyes with highlights and a
 * glass shine over the body.
 */
@Composable
private fun SpiderIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h * 0.54f
        val abdomenRx = w * 0.185f
        val abdomenRy = h * 0.235f
        val headR = w * 0.115f
        val headCenter = Offset(cx, cy - abdomenRy * 0.98f)
        val dark = Color(
            red = color.red * 0.45f, green = color.green * 0.45f,
            blue = color.blue * 0.45f, alpha = 1f
        )
        val light = Color(
            red = color.red + (1f - color.red) * 0.55f,
            green = color.green + (1f - color.green) * 0.55f,
            blue = color.blue + (1f - color.blue) * 0.55f, alpha = 1f
        )
        val legWidth = w * 0.045f

        // Soft ground shadow.
        drawOval(
            color = Color.Black.copy(alpha = 0.18f),
            topLeft = Offset(cx - w * 0.34f, cy + abdomenRy * 0.95f),
            size = Size(w * 0.68f, h * 0.10f)
        )

        // Eight jointed legs, four per side, front pair raised.
        for (side in listOf(-1f, 1f)) {
            for (i in 0..3) {
                val t = i / 3f // 0 front, 1 back
                val hip = Offset(
                    cx + side * abdomenRx * 0.72f,
                    cy - abdomenRy * 0.72f + t * abdomenRy * 1.35f
                )
                val knee = Offset(
                    cx + side * w * (0.36f + 0.05f * sin(t * Math.PI).toFloat()),
                    cy - h * 0.40f + t * h * 0.62f
                )
                val ankle = Offset(
                    cx + side * w * 0.465f,
                    cy - h * 0.20f + t * h * 0.66f
                )
                val foot = Offset(
                    cx + side * w * 0.485f,
                    cy - h * 0.10f + t * h * 0.68f
                )
                val path = Path().apply {
                    moveTo(hip.x, hip.y)
                    quadraticBezierTo(knee.x, knee.y, ankle.x, ankle.y)
                    lineTo(foot.x, foot.y)
                }
                drawPath(
                    path,
                    brush = Brush.linearGradient(
                        colors = listOf(dark, color),
                        start = hip, end = foot
                    ),
                    style = Stroke(width = legWidth, cap = StrokeCap.Round)
                )
                // Knee joint dot.
                drawCircle(dark, legWidth * 0.62f, knee)
            }
        }

        // Abdomen: radial glossy gradient.
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(light, color, dark),
                center = Offset(cx - abdomenRx * 0.35f, cy - abdomenRy * 0.45f),
                radius = abdomenRy * 1.55f
            ),
            topLeft = Offset(cx - abdomenRx, cy - abdomenRy),
            size = Size(abdomenRx * 2f, abdomenRy * 2f)
        )
        // Abdomen marking (small diamond) + spinneret tip.
        val mark = Path().apply {
            moveTo(cx, cy - abdomenRy * 0.28f)
            lineTo(cx + abdomenRx * 0.34f, cy + abdomenRy * 0.18f)
            lineTo(cx, cy + abdomenRy * 0.62f)
            lineTo(cx - abdomenRx * 0.34f, cy + abdomenRy * 0.18f)
            close()
        }
        drawPath(mark, color = dark.copy(alpha = 0.55f))
        drawCircle(dark, w * 0.022f, Offset(cx, cy + abdomenRy * 1.02f))

        // Head with gradient.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(light, color, dark),
                center = Offset(headCenter.x - headR * 0.35f, headCenter.y - headR * 0.4f),
                radius = headR * 1.7f
            ),
            radius = headR,
            center = headCenter
        )
        // Fangs.
        for (side in listOf(-1f, 1f)) {
            val fang = Path().apply {
                moveTo(cx + side * headR * 0.38f, headCenter.y + headR * 0.72f)
                lineTo(cx + side * headR * 0.62f, headCenter.y + headR * 1.18f)
                lineTo(cx + side * headR * 0.12f, headCenter.y + headR * 0.92f)
                close()
            }
            drawPath(fang, color = dark)
        }
        // Eyes: two big + two small, white highlight in each.
        for (side in listOf(-1f, 1f)) {
            val eye = Offset(cx + side * headR * 0.42f, headCenter.y - headR * 0.18f)
            drawCircle(Color.Black.copy(alpha = 0.88f), headR * 0.30f, eye)
            drawCircle(
                Color.White, headR * 0.11f,
                Offset(eye.x - headR * 0.10f, eye.y - headR * 0.12f)
            )
            val small = Offset(cx + side * headR * 0.82f, headCenter.y + headR * 0.22f)
            drawCircle(Color.Black.copy(alpha = 0.8f), headR * 0.16f, small)
            drawCircle(
                Color.White, headR * 0.06f,
                Offset(small.x - headR * 0.05f, small.y - headR * 0.06f)
            )
        }
        // Glass shine over abdomen + head.
        drawOval(
            color = Color.White.copy(alpha = 0.34f),
            topLeft = Offset(cx - abdomenRx * 0.62f, cy - abdomenRy * 0.88f),
            size = Size(abdomenRx * 0.72f, abdomenRy * 0.52f)
        )
        drawOval(
            color = Color.White.copy(alpha = 0.38f),
            topLeft = Offset(headCenter.x - headR * 0.62f, headCenter.y - headR * 0.78f),
            size = Size(headR * 0.66f, headR * 0.42f)
        )
        // Tiny sparkle near the head.
        val sx = cx + w * 0.30f
        val sy = cy - h * 0.42f
        val r = w * 0.035f
        for (a in listOf(0f, 90f, 180f, 270f)) {
            val rad = Math.toRadians(a.toDouble())
            drawLine(
                color.copy(alpha = 0.75f),
                Offset(sx, sy),
                Offset(sx + r * cos(rad).toFloat(), sy + r * sin(rad).toFloat()),
                strokeWidth = w * 0.012f, cap = StrokeCap.Round
            )
        }
    }
}
