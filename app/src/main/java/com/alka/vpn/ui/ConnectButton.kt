package com.alka.vpn.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * ALKANG connect button: the Uiverse "wheel-and-hamster" animation (by
 * Nawsome) recreated in Compose Canvas — orange/cream hamster running inside
 * a grey spoked wheel.
 *
 * Behavior: idle = slow run; connecting = running + wheel speed ramp up;
 * connected = inside of the wheel turns green; failed = inside turns red and
 * slowly fades back to the idle look. Big, tappable, haptic, Persian label.
 */
@Composable
fun HamsterConnectButton(
    state: EngineState,
    animationsEnabled: Boolean,
    hapticsEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 230.dp
) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = tween(120),
        label = "press"
    )

    // Running speed multiplier: ramps up while connecting, calm otherwise.
    val targetSpeed = when (state) {
        EngineState.Connecting -> 3.2f
        is EngineState.Connected -> 1.6f
        EngineState.Disconnecting -> 0.6f
        else -> 1f
    }
    val speed by animateFloatAsState(
        targetValue = if (animationsEnabled) targetSpeed else 0f,
        animationSpec = tween(1400),
        label = "runSpeed"
    )

    // Green fill when connected.
    val greenAlpha by animateFloatAsState(
        targetValue = if (state is EngineState.Connected) 1f else 0f,
        animationSpec = tween(700),
        label = "green"
    )
    // Red flash on failure, slowly returning to the first state.
    val redAlpha = remember { Animatable(0f) }
    LaunchedEffect(state) {
        if (state is EngineState.Error) {
            redAlpha.snapTo(1f)
            redAlpha.animateTo(0f, animationSpec = tween(2400))
        } else if (state is EngineState.Connected) {
            redAlpha.snapTo(0f)
        }
    }

    // Animation phase (radians of wheel rotation / leg cycle).
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animationsEnabled) {
        if (!animationsEnabled) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (true) {
            val now = withFrameMillis { it }
            val dt = (now - last).coerceIn(0, 50) / 1000f
            last = now
            phase += dt * 2.4f * speed
        }
    }

    val label = when (state) {
        is EngineState.Connected -> "متصل شد — برای قطع بزن"
        EngineState.Connecting -> "در حال اتصال…"
        EngineState.Disconnecting -> "در حال قطع…"
        is EngineState.Error -> "اتصال ناموفق — دوباره تلاش کن"
        EngineState.Disconnected -> "وصل شو"
    }
    val labelColor = when (state) {
        is EngineState.Connected -> AlkaColors.Connected
        is EngineState.Error -> AlkaColors.Error
        EngineState.Connecting, EngineState.Disconnecting -> Color(0xFFF2A900)
        EngineState.Disconnected -> MaterialTheme.colorScheme.onBackground
    }
    val surface = MaterialTheme.colorScheme.surfaceVariant

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            modifier = Modifier
                .size(size)
                .semantics {
                    role = Role.Button
                    contentDescription = label
                }
                .clickable(interactionSource = interaction, indication = null) {
                    if (hapticsEnabled) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    onClick()
                }
        ) {
            scale(pressScale, pressScale, pivot = center) {
                val r = this.size.minDimension / 2f
                val cx = center.x
                val cy = center.y

                // Inside of the wheel: surface -> green (connected) / red (failed).
                var inside = surface
                if (greenAlpha > 0f) {
                    inside = lerp(inside, Color(0xFF14D95F).copy(alpha = 0.85f), greenAlpha)
                }
                if (redAlpha.value > 0f) {
                    inside = lerp(inside, Color(0xFFFF5252).copy(alpha = 0.85f), redAlpha.value)
                }
                drawCircle(color = inside, radius = r * 0.97f, center = center)

                // Soft glow ring while connecting/connected.
                val glow = when (state) {
                    is EngineState.Connected -> AlkaColors.Connected
                    EngineState.Connecting -> Color(0xFFF2A900)
                    is EngineState.Error -> AlkaColors.Error
                    else -> Color.Transparent
                }
                if (glow != Color.Transparent) {
                    drawCircle(
                        color = glow.copy(alpha = 0.35f),
                        radius = r * 0.99f,
                        center = center,
                        style = Stroke(width = r * 0.05f)
                    )
                }

                // --- Wheel (grey hsl(0,0%,55-65%)) with rotating spokes ---
                val wheelGray = Color(0xFF8C8C8C)
                val wheelDark = Color(0xFF737373)
                rotate(degrees = (phase * 180f / PI).toFloat(), pivot = center) {
                    for (i in 0 until 8) {
                        val angle = i * PI / 4
                        drawLine(
                            color = wheelGray.copy(alpha = 0.75f),
                            start = Offset(
                                cx + (r * 0.16f * cos(angle)).toFloat(),
                                cy + (r * 0.16f * sin(angle)).toFloat()
                            ),
                            end = Offset(
                                cx + (r * 0.90f * cos(angle)).toFloat(),
                                cy + (r * 0.90f * sin(angle)).toFloat()
                            ),
                            strokeWidth = r * 0.035f,
                            cap = StrokeCap.Round
                        )
                    }
                }
                drawCircle(
                    color = wheelDark, radius = r * 0.93f, center = center,
                    style = Stroke(width = r * 0.07f)
                )
                drawCircle(
                    color = wheelGray, radius = r * 0.86f, center = center,
                    style = Stroke(width = r * 0.03f)
                )
                drawCircle(color = wheelDark, radius = r * 0.09f, center = center)

                // --- Hamster running at the bottom of the wheel ---
                val orange = Color(0xFFF68B1E)      // hsl(30,90%,55%)
                val orangeLight = Color(0xFFF9B26B) // hsl(30,90%,70%)
                val cream = Color(0xFFFDEBD7)       // hsl(30,90%,92%)
                val pink = Color(0xFFF79CA8)        // hsl(0,90%,80%)
                val dark = Color(0xFF3A2A1A)

                val bob = sin(phase * 2f) * r * 0.02f
                val hx = cx - r * 0.05f
                val hy = cy + r * 0.48f + bob
                val bodyW = r * 0.78f
                val bodyH = r * 0.52f

                // Tail (pink, wagging).
                val tailWag = sin(phase * 2f) * r * 0.05f
                drawLine(
                    color = pink,
                    start = Offset(hx - bodyW * 0.48f, hy + bodyH * 0.05f),
                    end = Offset(hx - bodyW * 0.66f, hy - bodyH * 0.18f + tailWag),
                    strokeWidth = r * 0.055f,
                    cap = StrokeCap.Round
                )

                // Legs: four, alternating swing (front pair / back pair).
                fun leg(hipX: Float, swingPhase: Float, color: Color) {
                    val swing = sin(swingPhase) * r * 0.16f
                    val lift = (cos(swingPhase) * 0.5f + 0.5f) * r * 0.07f
                    val hip = Offset(hipX, hy + bodyH * 0.32f)
                    val foot = Offset(hipX + swing, hy + bodyH * 0.62f - lift)
                    drawLine(color, hip, foot, strokeWidth = r * 0.085f, cap = StrokeCap.Round)
                    drawCircle(pink, radius = r * 0.05f, center = foot)
                }
                leg(hx - bodyW * 0.30f, phase * 2f + PI.toFloat(), orangeLight)
                leg(hx + bodyW * 0.28f, phase * 2f, orangeLight)
                leg(hx - bodyW * 0.18f, phase * 2f, orange)
                leg(hx + bodyW * 0.38f, phase * 2f + PI.toFloat(), orange)

                // Body.
                drawOval(
                    color = orange,
                    topLeft = Offset(hx - bodyW / 2f, hy - bodyH / 2f),
                    size = Size(bodyW, bodyH)
                )
                // Cream belly.
                drawOval(
                    color = cream,
                    topLeft = Offset(hx - bodyW * 0.34f, hy - bodyH * 0.05f),
                    size = Size(bodyW * 0.68f, bodyH * 0.52f)
                )
                // Back stripe highlight.
                drawArc(
                    color = orangeLight,
                    startAngle = 180f, sweepAngle = 140f, useCenter = false,
                    topLeft = Offset(hx - bodyW / 2f, hy - bodyH / 2f),
                    size = Size(bodyW, bodyH),
                    style = Stroke(width = r * 0.045f, cap = StrokeCap.Round)
                )

                // Head (front, facing right in LTR drawing space).
                val headR = r * 0.27f
                val headCx = hx + bodyW * 0.42f
                val headCy = hy - bodyH * 0.28f
                // Ear.
                drawCircle(orange, radius = headR * 0.42f, center = Offset(headCx - headR * 0.35f, headCy - headR * 0.82f))
                drawCircle(pink, radius = headR * 0.24f, center = Offset(headCx - headR * 0.35f, headCy - headR * 0.82f))
                drawCircle(orange, radius = headR, center = Offset(headCx, headCy))
                // Cream muzzle.
                drawOval(
                    color = cream,
                    topLeft = Offset(headCx + headR * 0.05f, headCy + headR * 0.05f),
                    size = Size(headR * 1.05f, headR * 0.85f)
                )
                // Cheek blush.
                drawCircle(
                    pink.copy(alpha = 0.65f), radius = headR * 0.22f,
                    center = Offset(headCx + headR * 0.28f, headCy + headR * 0.38f)
                )
                // Nose.
                drawCircle(pink, radius = headR * 0.13f, center = Offset(headCx + headR * 0.98f, headCy + headR * 0.32f))
                // Eye (blinks periodically).
                val blinkCycle = (phase % (PI.toFloat() * 4f))
                val blinking = blinkCycle > PI.toFloat() * 3.82f
                if (blinking) {
                    drawLine(
                        dark,
                        Offset(headCx + headR * 0.18f, headCy - headR * 0.18f),
                        Offset(headCx + headR * 0.52f, headCy - headR * 0.18f),
                        strokeWidth = r * 0.025f, cap = StrokeCap.Round
                    )
                } else {
                    drawCircle(dark, radius = headR * 0.14f, center = Offset(headCx + headR * 0.35f, headCy - headR * 0.20f))
                    drawCircle(
                        Color.White, radius = headR * 0.05f,
                        center = Offset(headCx + headR * 0.40f, headCy - headR * 0.26f)
                    )
                }
                // Front paw reaching forward.
                val pawSwing = sin(phase * 2f + PI.toFloat()) * r * 0.08f
                drawLine(
                    orange,
                    Offset(headCx - headR * 0.2f, hy + bodyH * 0.18f),
                    Offset(headCx + headR * 0.55f + pawSwing, hy + bodyH * 0.42f),
                    strokeWidth = r * 0.075f, cap = StrokeCap.Round
                )
                drawCircle(
                    pink, radius = r * 0.045f,
                    center = Offset(headCx + headR * 0.55f + pawSwing, hy + bodyH * 0.42f)
                )

                // Speed lines while connecting fast.
                if (state == EngineState.Connecting) {
                    val alpha = 0.25f + 0.2f * sin(phase * 3f)
                    for (i in 0 until 3) {
                        val y = cy + r * (0.25f + i * 0.22f)
                        val xOff = ((phase * r * 0.6f + i * r * 0.5f) % (r * 1.2f))
                        drawRoundRect(
                            color = Color.White.copy(alpha = alpha.coerceIn(0f, 0.6f)),
                            topLeft = Offset(cx + r * 0.55f - xOff, y),
                            size = Size(r * 0.28f, r * 0.035f),
                            cornerRadius = CornerRadius(r * 0.02f, r * 0.02f)
                        )
                    }
                }
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = labelColor,
            fontWeight = FontWeight.Bold
        )
    }
}
