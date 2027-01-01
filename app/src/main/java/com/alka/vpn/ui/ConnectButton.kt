package com.alka.vpn.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alka.vpn.engine.EngineState
import kotlin.math.sin

@Composable
fun PowerConnectButton(
    state: EngineState,
    hapticsEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current.density

    val pressed = state is EngineState.Connected || state is EngineState.Connecting
    val rotationX by animateFloatAsState(
        targetValue = if (pressed) 25f else -25f,
        animationSpec = tween(280),
        label = "rockerRotation"
    )
    val lift by animateFloatAsState(
        targetValue = if (pressed) 1.02f else 1f,
        animationSpec = tween(280),
        label = "rockerLift"
    )

    val infinite = rememberInfiniteTransition(label = "lamp")
    val flicker by infinite.animateFloat(
        initialValue = 0.82f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(200), RepeatMode.Reverse),
        label = "flicker"
    )
    val blink by infinite.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(550), RepeatMode.Reverse),
        label = "blink"
    )
    val lampBase by animateFloatAsState(
        targetValue = when (state) {
            is EngineState.Connected, EngineState.Connecting -> 1f
            else -> 0f
        },
        animationSpec = tween(300),
        label = "lampBase"
    )
    val lampAlpha = lampBase * when (state) {
        is EngineState.Connected -> flicker
        EngineState.Connecting -> blink
        else -> 1f
    }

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
        Box(contentAlignment = Alignment.Center) {
            if (lampAlpha > 0.01f || errorFlash > 0.01f) {
                Box(
                    Modifier
                        .size(272.dp)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFFF1818).copy(
                                        alpha = 0.30f * maxOf(lampAlpha, errorFlash)
                                    ),
                                    Color.Transparent
                                )
                            )
                        )
                )
            }

            Box(
                modifier = Modifier
                    .size(width = 190.dp, height = 235.dp)
                    .shadow(
                        elevation = 26.dp,
                        shape = RoundedCornerShape(14.dp),
                        ambientColor = Color.Black,
                        spotColor = if (pressed) Color(0xFFFF1818) else Color.Black
                    )
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF4A4A52), Color(0xFF1B1B1F), Color(0xFF050506), Color(0xFF2A2A30))
                        )
                    )
                    .border(
                        1.5.dp,
                        Brush.linearGradient(
                            listOf(Color(0xFF8A8A94), Color(0xFF232328), Color(0xFF55555E))
                        ),
                        RoundedCornerShape(14.dp)
                    )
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
                    }
                    .padding(18.dp)
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val inset = (-11).dp.toPx()
                    val r = 4.5.dp.toPx()
                    val corners = listOf(
                        Offset(inset, inset),
                        Offset(size.width - inset, inset),
                        Offset(inset, size.height - inset),
                        Offset(size.width - inset, size.height - inset)
                    )
                    corners.forEach { c ->
                        drawCircle(
                            Brush.radialGradient(
                                listOf(Color(0xFFB8B8C2), Color(0xFF3A3A42), Color(0xFF101014)),
                                center = c, radius = r
                            ), radius = r, center = c
                        )
                        drawLine(
                            Color(0xFF0A0A0C),
                            Offset(c.x - r * 0.6f, c.y),
                            Offset(c.x + r * 0.6f, c.y),
                            strokeWidth = 1.6f, cap = StrokeCap.Round
                        )
                    }
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            this.rotationX = rotationX
                            cameraDistance = 11f * density
                            scaleX = lift
                            scaleY = lift
                        }
                        .shadow(
                            elevation = if (pressed) 16.dp else 8.dp,
                            shape = RoundedCornerShape(9.dp),
                            ambientColor = Color.Black,
                            spotColor = if (pressed) Color(0xFFFF1818) else Color.Black
                        )
                        .clip(RoundedCornerShape(9.dp))
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height

                        drawRect(
                            Brush.verticalGradient(
                                0f to Color(0xFFE82626),
                                0.30f to Color(0xFFB40000),
                                0.65f to Color(0xFF7A0000),
                                1f to Color(0xFF960000)
                            )
                        )
                        drawRect(
                            Brush.horizontalGradient(
                                0f to Color.Black.copy(alpha = 0.55f),
                                0.14f to Color.Black.copy(alpha = 0.08f),
                                0.38f to Color.White.copy(alpha = 0.20f),
                                0.55f to Color.White.copy(alpha = 0.05f),
                                0.82f to Color.Black.copy(alpha = 0.18f),
                                1f to Color.Black.copy(alpha = 0.60f)
                            )
                        )

                        drawRect(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.85f),
                                    Color.White.copy(alpha = 0.30f),
                                    Color(0xFF650000),
                                    Color(0xFF2B0000)
                                ),
                                startY = 0f,
                                endY = h * 0.16f
                            ),
                            size = Size(w, h * 0.16f)
                        )
                        drawRect(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xFF650000), Color(0xFF2B0000)),
                                startY = h * 0.86f,
                                endY = h
                            ),
                            topLeft = Offset(0f, h * 0.86f),
                            size = Size(w, h * 0.14f)
                        )

                        if (lampAlpha > 0.01f) {
                            drawRect(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFFFFF3C4).copy(alpha = lampAlpha),
                                        Color(0xFFFFC97E).copy(alpha = lampAlpha),
                                        Color(0xFFFF1818).copy(alpha = 0.9f * lampAlpha),
                                        Color.Transparent
                                    ),
                                    center = Offset(w * 0.5f, h * 0.40f),
                                    radius = w * 0.95f
                                )
                            )
                            drawOval(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFFFFF0BE).copy(alpha = 0.95f * lampAlpha),
                                        Color(0xFFFFAA3C).copy(alpha = 0.55f * lampAlpha),
                                        Color.Transparent
                                    ),
                                    center = Offset(w * 0.5f, h * 0.34f),
                                    radius = w * 0.30f
                                ),
                                topLeft = Offset(w * 0.5f - w * 0.17f, h * 0.34f - h * 0.17f),
                                size = Size(w * 0.34f, h * 0.34f)
                            )
                        }

                        if (errorFlash > 0.01f) {
                            drawRect(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFFFF3B30).copy(alpha = 0.65f * errorFlash),
                                        Color.Transparent
                                    ),
                                    center = Offset(w * 0.5f, h * 0.5f),
                                    radius = w * 0.9f
                                )
                            )
                        }

                        val dotStep = 15.dp.toPx()
                        var dy = dotStep / 2f
                        while (dy < h) {
                            var dx = dotStep / 2f
                            while (dx < w) {
                                drawCircle(
                                    color = Color(0xFF370000).copy(alpha = 0.16f),
                                    radius = dotStep * 0.26f,
                                    center = Offset(dx, dy)
                                )
                                dx += dotStep
                            }
                            dy += dotStep
                        }

                        val grainStep = 9.dp.toPx()
                        var gy = grainStep / 2f
                        var row = 0
                        while (gy < h) {
                            var gx = grainStep / 2f
                            var col = 0
                            while (gx < w) {
                                val n = sin((row * 127 + col * 311).toDouble()).toFloat()
                                if (n > 0.25f) {
                                    drawCircle(
                                        color = Color.White.copy(alpha = 0.05f),
                                        radius = 1.1f,
                                        center = Offset(gx, gy)
                                    )
                                } else if (n < -0.25f) {
                                    drawCircle(
                                        color = Color.Black.copy(alpha = 0.12f),
                                        radius = 1.2f,
                                        center = Offset(gx + 2f, gy + 2f)
                                    )
                                }
                                gx += grainStep
                                col++
                            }
                            gy += grainStep
                            row++
                        }

                        val ribStep = 11.dp.toPx()
                        var ry = ribStep
                        while (ry < h) {
                            drawLine(
                                color = Color.Black.copy(alpha = 0.10f),
                                start = Offset(0f, ry),
                                end = Offset(w, ry),
                                strokeWidth = 1.4f
                            )
                            drawLine(
                                color = Color.White.copy(alpha = 0.05f),
                                start = Offset(0f, ry + 1.6f),
                                end = Offset(w, ry + 1.6f),
                                strokeWidth = 1.2f
                            )
                            ry += ribStep
                        }

                        val markShadow = Color.Black.copy(alpha = 0.55f)
                        drawLine(
                            color = markShadow,
                            start = Offset(w * 0.5f + 1.5f, h * 0.105f + 1.5f),
                            end = Offset(w * 0.5f + 1.5f, h * 0.285f + 1.5f),
                            strokeWidth = w * 0.05f,
                            cap = StrokeCap.Butt
                        )
                        drawLine(
                            color = Color.White,
                            start = Offset(w * 0.5f, h * 0.105f),
                            end = Offset(w * 0.5f, h * 0.285f),
                            strokeWidth = w * 0.05f,
                            cap = StrokeCap.Butt
                        )
                        drawOval(
                            color = markShadow,
                            topLeft = Offset(w * 0.5f - w * 0.165f + 1.5f, h * 0.81f - h * 0.125f + 1.5f),
                            size = Size(w * 0.33f, h * 0.25f),
                            style = Stroke(width = w * 0.045f)
                        )
                        drawOval(
                            color = Color.White,
                            topLeft = Offset(w * 0.5f - w * 0.165f, h * 0.81f - h * 0.125f),
                            size = Size(w * 0.33f, h * 0.25f),
                            style = Stroke(width = w * 0.045f)
                        )

                        val shineAlpha = 0.4f + 0.6f * lampBase
                        drawRect(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.34f * shineAlpha),
                                    Color.White.copy(alpha = 0.06f * shineAlpha),
                                    Color.Transparent
                                ),
                                start = Offset(0f, h),
                                end = Offset(w, 0f)
                            )
                        )
                        drawRect(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.45f * shineAlpha),
                                    Color.Transparent,
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.40f * shineAlpha)
                                )
                            )
                        )

                        val shadowAlpha = 1f - lampBase
                        if (shadowAlpha > 0.01f) {
                            drawRect(
                                Brush.verticalGradient(
                                    0.58f to Color.Transparent,
                                    1f to Color.Black.copy(alpha = 0.90f * shadowAlpha)
                                )
                            )
                        }

                        drawRect(
                            color = Color.White.copy(alpha = 0.28f),
                            style = Stroke(width = 1.5f)
                        )
                    }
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
