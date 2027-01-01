package com.alka.vpn.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alka.vpn.engine.EngineState

private val GlowBlue = Color(151, 243, 255)
private val GlowOrange = Color(255, 170, 60)
private val GlowRed = Color(255, 59, 48)

@Composable
fun ConnectGlow(state: EngineState, modifier: Modifier = Modifier) {
    var errorFlash by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(state) {
        if (state is EngineState.Error) {
            errorFlash = 1f
            val start = System.nanoTime()
            while (true) {
                val t = (System.nanoTime() - start) / 900_000_000f
                if (t >= 1f) break
                errorFlash = 1f - t
                kotlinx.coroutines.delay(16)
            }
            errorFlash = 0f
        } else {
            errorFlash = 0f
        }
    }
    val infinite = rememberInfiniteTransition(label = "connectGlow")
    val pulse by infinite.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "glowPulse"
    )
    val glowColor by animateColorAsState(
        targetValue = when (state) {
            is EngineState.Connected -> GlowBlue
            EngineState.Connecting, EngineState.Disconnecting -> GlowOrange
            is EngineState.Error -> GlowRed
            EngineState.Disconnected -> Color.Transparent
        },
        animationSpec = tween(450),
        label = "glowColor"
    )
    val glowAlpha by animateFloatAsState(
        targetValue = when (state) {
            is EngineState.Connected -> 0.42f
            EngineState.Connecting -> 0.34f
            EngineState.Disconnecting -> 0.18f
            is EngineState.Error -> 0.30f * errorFlash
            EngineState.Disconnected -> 0f
        },
        animationSpec = tween(450),
        label = "glowAlpha"
    )
    val alpha = glowAlpha * if (state == EngineState.Connecting) pulse else 1f
    if (alpha > 0.005f) {
        Canvas(modifier) {
            val center = Offset(size.width / 2f, size.height * 0.46f)
            val radius = size.maxDimension * 0.62f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glowColor.copy(alpha = alpha),
                        glowColor.copy(alpha = alpha * 0.45f),
                        glowColor.copy(alpha = alpha * 0.14f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )
        }
    }
}

@Composable
fun PowerConnectButton(
    state: EngineState,
    hapticsEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current

    var errorFlash by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(state) {
        if (state is EngineState.Error) {
            errorFlash = 1f
            val start = System.nanoTime()
            while (true) {
                val t = (System.nanoTime() - start) / 900_000_000f
                if (t >= 1f) break
                errorFlash = 1f - t
                kotlinx.coroutines.delay(16)
            }
            errorFlash = 0f
        } else {
            errorFlash = 0f
        }
    }
    val errorActive = state is EngineState.Error && errorFlash > 0.01f

    val infinite = rememberInfiniteTransition(label = "powerButton")
    val pulse by infinite.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "buttonPulse"
    )
    val breathe by infinite.animateFloat(
        initialValue = 0.86f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Reverse),
        label = "buttonBreathe"
    )

    val fillTop by animateColorAsState(
        targetValue = when {
            state is EngineState.Connected -> Color(146, 180, 184)
            state == EngineState.Connecting || state == EngineState.Disconnecting -> Color(196, 140, 74)
            errorActive -> Color(150, 62, 58)
            else -> Color(99, 99, 99)
        },
        animationSpec = tween(400),
        label = "fillTop"
    )
    val fillBottom by animateColorAsState(
        targetValue = when {
            state is EngineState.Connected -> Color(96, 140, 150)
            state == EngineState.Connecting || state == EngineState.Disconnecting -> Color(140, 92, 44)
            errorActive -> Color(104, 38, 36)
            else -> Color(66, 66, 66)
        },
        animationSpec = tween(400),
        label = "fillBottom"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            state is EngineState.Connected -> Color.White
            state == EngineState.Connecting || state == EngineState.Disconnecting -> Color(255, 220, 180)
            errorActive -> Color(255, 190, 185)
            else -> Color(126, 126, 126)
        },
        animationSpec = tween(400),
        label = "borderColor"
    )
    val iconColor by animateColorAsState(
        targetValue = when {
            state is EngineState.Connected -> Color.White
            state == EngineState.Connecting || state == EngineState.Disconnecting -> Color.White
            errorActive -> Color.White
            else -> Color(48, 48, 48)
        },
        animationSpec = tween(400),
        label = "iconColor"
    )
    val haloColor = when {
        state is EngineState.Connected -> GlowBlue
        state == EngineState.Connecting || state == EngineState.Disconnecting -> GlowOrange
        errorActive -> GlowRed
        else -> Color.Transparent
    }
    val haloAlpha = when {
        state is EngineState.Connected -> 0.55f * breathe
        state == EngineState.Connecting -> 0.50f * pulse
        state == EngineState.Disconnecting -> 0.25f * pulse
        errorActive -> 0.45f * errorFlash
        else -> 0f
    }
    val scale by animateFloatAsState(
        targetValue = if (state is EngineState.Connected) 1.03f else 1f,
        animationSpec = tween(400),
        label = "buttonScale"
    )

    val label = when (state) {
        is EngineState.Connected -> "قطع کن"
        EngineState.Connecting -> "لغو"
        EngineState.Disconnecting -> "داره قطع می‌شه…"
        is EngineState.Error -> "دوباره بزن"
        EngineState.Disconnected -> "وصل شو"
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier.size(360.dp),
            contentAlignment = Alignment.Center
        ) {
            if (haloAlpha > 0.005f) {
                Box(
                    Modifier
                        .size(360.dp)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    haloColor.copy(alpha = haloAlpha),
                                    haloColor.copy(alpha = haloAlpha * 0.40f),
                                    haloColor.copy(alpha = haloAlpha * 0.12f),
                                    Color.Transparent
                                )
                            )
                        )
                )
            }
            Box(
                modifier = Modifier
                    .size(190.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .shadow(
                        elevation = 22.dp,
                        shape = CircleShape,
                        ambientColor = Color.Black,
                        spotColor = if (haloAlpha > 0.005f) haloColor else Color.Black
                    )
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(listOf(fillTop, fillBottom))
                    )
                    .border(2.dp, borderColor, CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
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
                Canvas(Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.20f),
                                Color.Transparent
                            ),
                            center = Offset(w * 0.36f, h * 0.28f),
                            radius = w * 0.55f
                        ),
                        radius = w * 0.55f,
                        center = Offset(w * 0.36f, h * 0.28f)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.28f)
                            ),
                            center = Offset(w * 0.5f, h * 0.5f),
                            radius = w * 0.52f
                        ),
                        radius = w * 0.52f,
                        center = Offset(w * 0.5f, h * 0.5f)
                    )
                    val cx = w / 2f
                    val cy = h / 2f + h * 0.03f
                    val r = w * 0.21f
                    val stroke = w * 0.055f
                    if (haloAlpha > 0.005f) {
                        drawArc(
                            color = haloColor.copy(alpha = 0.55f * haloAlpha),
                            startAngle = -55f,
                            sweepAngle = 290f,
                            useCenter = false,
                            topLeft = Offset(cx - r, cy - r),
                            size = Size(r * 2f, r * 2f),
                            style = Stroke(width = stroke * 2.6f, cap = StrokeCap.Round)
                        )
                        drawLine(
                            color = haloColor.copy(alpha = 0.55f * haloAlpha),
                            start = Offset(cx, cy - r * 1.45f),
                            end = Offset(cx, cy - r * 0.25f),
                            strokeWidth = stroke * 2.6f,
                            cap = StrokeCap.Round
                        )
                    }
                    drawArc(
                        color = iconColor,
                        startAngle = -55f,
                        sweepAngle = 290f,
                        useCenter = false,
                        topLeft = Offset(cx - r, cy - r),
                        size = Size(r * 2f, r * 2f),
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                    drawLine(
                        color = iconColor,
                        start = Offset(cx, cy - r * 1.45f),
                        end = Offset(cx, cy - r * 0.25f),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                }
            }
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
