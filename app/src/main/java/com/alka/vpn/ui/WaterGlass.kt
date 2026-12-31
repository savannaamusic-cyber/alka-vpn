package com.alka.vpn.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alka.vpn.R
import com.alka.vpn.engine.EngineState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private const val LEVEL_LOW = 0.12f
private const val LEVEL_CONNECTING = 0.88f
private const val LEVEL_FULL = 1.0f
private const val WALK_ONE_WAY_MS = 5600

private fun targetLevel(state: EngineState): Float = when (state) {
    EngineState.Connecting -> LEVEL_CONNECTING
    is EngineState.Connected -> LEVEL_FULL
    EngineState.Disconnected, EngineState.Disconnecting, is EngineState.Error -> LEVEL_LOW
}

private fun labelFor(state: EngineState): String = when (state) {
    EngineState.Disconnected -> "وصل شو"
    EngineState.Connecting -> "در حال اتصال…"
    is EngineState.Connected -> "متصل شد"
    EngineState.Disconnecting -> "در حال قطع…"
    is EngineState.Error -> "تلاش دوباره"
}

private fun mascotResFor(state: EngineState): Int = when (state) {
    is EngineState.Connected -> R.drawable.alka_connected
    EngineState.Connecting, EngineState.Disconnecting -> R.drawable.alka_connecting
    EngineState.Disconnected, is EngineState.Error -> R.drawable.alka_resting
}

private fun waterColorFor(state: EngineState): Color = when (state) {
    is EngineState.Connected -> Color(0xFF14D95F)
    EngineState.Connecting -> Color(0xFF0FA3B1)
    EngineState.Disconnecting -> Color(0xFF0E7E8C)
    is EngineState.Error -> Color(0xFF8C343C)
    EngineState.Disconnected -> Color(0xFF0E5F6B)
}

private fun surfaceColorFor(state: EngineState): Color = when (state) {
    is EngineState.Connected -> AlkaColors.Primary
    EngineState.Connecting -> Color(0xFF5EE7F0)
    EngineState.Disconnecting -> Color(0xFF3FC6D4)
    is EngineState.Error -> Color(0xFFFF7A7A)
    EngineState.Disconnected -> Color(0xFF35C4CE)
}

/** Deterministic pseudo-random in [0,1) from an index, so bubbles/sparkles need no stored state. */
private fun hash01(index: Int, salt: Int): Float {
    val x = sin(index * 127.1f + salt * 311.7f) * 43758.5453f
    return x - floor(x)
}

/**
 * The ALKA connect button: a drinking glass the crocodile paces around in.
 *
 * Water sits low while disconnected, rises toward the rim while connecting,
 * turns bright emerald and fills the glass when connected, and drains on
 * disconnect. Everything (water, bubbles, sparkles, mascot) is drawn in one
 * Canvas; the mascot PNGs are drawn with [BlendMode.Screen] over the dark
 * glass interior so their black background disappears.
 */
@Composable
fun WaterGlassButton(
    state: EngineState,
    animationsEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale = animateFloatAsState(
        targetValue = if (pressed) 0.955f else 1f,
        animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
        label = "pressScale"
    )

    // Fill level. Connecting creeps up over ~14s; the other transitions are snappy.
    val levelTarget = targetLevel(state)
    val fillState = animateFloatAsState(
        targetValue = levelTarget,
        animationSpec = when (state) {
            EngineState.Connecting -> tween(durationMillis = 14_000, easing = FastOutSlowInEasing)
            is EngineState.Connected -> tween(durationMillis = 1_000, easing = FastOutSlowInEasing)
            EngineState.Disconnecting -> tween(durationMillis = 1_400, easing = FastOutSlowInEasing)
            else -> tween(durationMillis = 800, easing = FastOutSlowInEasing)
        },
        label = "waterLevel"
    )
    val waterColorState = animateColorAsState(
        targetValue = waterColorFor(state),
        animationSpec = tween(durationMillis = 900),
        label = "waterColor"
    )
    val surfaceColorState = animateColorAsState(
        targetValue = surfaceColorFor(state),
        animationSpec = tween(durationMillis = 900),
        label = "surfaceColor"
    )
    val glowState = animateFloatAsState(
        targetValue = when (state) {
            is EngineState.Connected -> 1f
            EngineState.Connecting -> 0.45f
            else -> 0.12f
        },
        animationSpec = tween(durationMillis = 900),
        label = "glow"
    )
    val waveAmpState = animateFloatAsState(
        targetValue = when (state) {
            EngineState.Connecting -> 5f
            is EngineState.Connected -> 2.5f
            else -> 3.5f
        },
        animationSpec = tween(durationMillis = 700),
        label = "waveAmplitude"
    )
    val labelColor by animateColorAsState(
        targetValue = when (state) {
            is EngineState.Connected -> AlkaColors.Primary
            is EngineState.Error -> AlkaColors.Error
            else -> AlkaColors.TextPrimary
        },
        animationSpec = tween(durationMillis = 600),
        label = "labelColor"
    )

    // Looping motion. Only created when animations are on; otherwise the
    // constant defaults below give a static scene per state.
    var walkState: State<Float> = remember { mutableStateOf(0.5f) }
    var directionState: State<Float> = remember { mutableStateOf(0f) }
    var waveState: State<Float> = remember { mutableStateOf(0f) }
    var bubbleState: State<Float> = remember { mutableStateOf(0.3f) }
    if (animationsEnabled) {
        val infinite = rememberInfiniteTransition(label = "waterGlass")
        walkState = infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = WALK_ONE_WAY_MS, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "walk"
        )
        // Same period as a full there-and-back walk; first half = walking right.
        directionState = infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = WALK_ONE_WAY_MS * 2, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "walkDirection"
        )
        waveState = infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wavePhase"
        )
        bubbleState = infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "bubbles"
        )
    }

    // Mascot crossfade between poses.
    val targetRes = mascotResFor(state)
    var currentRes by remember { mutableStateOf(targetRes) }
    var previousRes by remember { mutableStateOf(targetRes) }
    val crossfade = remember { Animatable(1f) }
    LaunchedEffect(targetRes) {
        if (targetRes != currentRes) {
            previousRes = currentRes
            currentRes = targetRes
            if (animationsEnabled) {
                crossfade.snapTo(0f)
                crossfade.animateTo(1f, tween(durationMillis = 650))
            } else {
                crossfade.snapTo(1f)
            }
        }
    }
    val currentBitmap = ImageBitmap.imageResource(currentRes)
    val previousBitmap = ImageBitmap.imageResource(previousRes)

    // Reused draw objects: no per-frame allocation beyond these.
    val glassPath = remember { Path() }
    val interiorPath = remember { Path() }
    val waterPath = remember { Path() }
    val surfacePath = remember { Path() }
    val reflectionPath = remember { Path() }
    val glowBrush = remember {
        Brush.radialGradient(
            listOf(
                AlkaColors.Primary.copy(alpha = 0.38f),
                AlkaColors.Secondary.copy(alpha = 0.16f),
                Color.Transparent
            )
        )
    }
    val glassStrokeBrush = remember {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.75f),
                Color.White.copy(alpha = 0.35f),
                AlkaColors.Primary.copy(alpha = 0.45f)
            )
        )
    }

    val label = labelFor(state)
    val isConnected = state is EngineState.Connected
    val showBubbles = state is EngineState.Connecting || isConnected

    Column(
        modifier = modifier
            .graphicsLayer {
                // Read inside the layer block so animation frames don't recompose.
                val breathe = if (isConnected) 1f + sin(waveState.value) * 0.008f else 1f
                scaleX = pressScale.value * breathe
                scaleY = pressScale.value * breathe
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = label
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Canvas(modifier = Modifier.size(width = 190.dp, height = 230.dp)) {
            // All animated values are read here, in the draw phase.
            val rawLevel = if (animationsEnabled) fillState.value else levelTarget
            val wavePhase = waveState.value
            // If connecting drags on past the fill tween, bob gently near the top.
            val topBob = if (state is EngineState.Connecting && rawLevel > 0.80f) {
                sin(wavePhase * 1.4f) * 0.008f * ((rawLevel - 0.80f) / 0.08f).coerceIn(0f, 1f)
            } else if (isConnected) {
                sin(wavePhase) * 0.003f
            } else {
                0f
            }
            val level = (rawLevel + topBob).coerceIn(0f, 1f)
            val waterColor = waterColorState.value
            val surfaceColor = surfaceColorState.value
            val waveAmp = waveAmpState.value.dp.toPx()

            val w = size.width
            val h = size.height
            val cx = w / 2f
            val topY = h * 0.055f
            val bottomY = h * 0.955f
            val topHalf = w * 0.405f
            val bottomHalf = w * 0.305f
            val corner = 18.dp.toPx()
            val rimRy = 9.dp.toPx()

            val inset = 4.dp.toPx()
            val topHalfIn = topHalf - inset
            val bottomHalfIn = bottomHalf - inset
            val topYIn = topY + 2.dp.toPx()
            val bottomYIn = bottomY - inset
            val cornerIn = corner - inset

            fun halfWidthAt(y: Float): Float {
                val t = ((y - topYIn) / (bottomYIn - topYIn)).coerceIn(0f, 1f)
                return topHalfIn + (bottomHalfIn - topHalfIn) * t
            }

            // Emerald aura + floor shadow behind the glass.
            drawCircle(
                brush = glowBrush,
                radius = w * 0.62f,
                center = Offset(cx, h * 0.52f),
                alpha = glowState.value
            )
            drawOval(
                color = Color.Black.copy(alpha = 0.45f),
                topLeft = Offset(cx - bottomHalf * 1.05f, bottomY - 4.dp.toPx()),
                size = Size(bottomHalf * 2.1f, 14.dp.toPx())
            )

            // Glass outline and interior (tapered, rounded bottom corners).
            glassPath.reset()
            glassPath.moveTo(cx - topHalf, topY)
            glassPath.lineTo(cx - bottomHalf, bottomY - corner)
            glassPath.quadraticBezierTo(cx - bottomHalf, bottomY, cx - bottomHalf + corner, bottomY)
            glassPath.lineTo(cx + bottomHalf - corner, bottomY)
            glassPath.quadraticBezierTo(cx + bottomHalf, bottomY, cx + bottomHalf, bottomY - corner)
            glassPath.lineTo(cx + topHalf, topY)

            interiorPath.reset()
            interiorPath.moveTo(cx - topHalfIn, topYIn)
            interiorPath.lineTo(cx - bottomHalfIn, bottomYIn - cornerIn)
            interiorPath.quadraticBezierTo(
                cx - bottomHalfIn, bottomYIn, cx - bottomHalfIn + cornerIn, bottomYIn
            )
            interiorPath.lineTo(cx + bottomHalfIn - cornerIn, bottomYIn)
            interiorPath.quadraticBezierTo(
                cx + bottomHalfIn, bottomYIn, cx + bottomHalfIn, bottomYIn - cornerIn
            )
            interiorPath.lineTo(cx + topHalfIn, topYIn)
            interiorPath.close()

            // Water surface height for this level.
            val surfaceY = bottomYIn - level * (bottomYIn - topYIn - 3.dp.toPx())
            val surfaceHalf = halfWidthAt(surfaceY)
            val wavelength = 92.dp.toPx()

            fun waveYAt(x: Float): Float {
                val u = (x - cx) / wavelength * (2.0 * PI).toFloat()
                return surfaceY +
                    sin(u + wavePhase) * waveAmp +
                    sin(u * 1.9f - wavePhase * 1.7f) * waveAmp * 0.35f
            }

            // Water body path: sine surface, then down the glass walls.
            waterPath.reset()
            surfacePath.reset()
            val segments = 28
            for (i in 0..segments) {
                val x = cx - surfaceHalf + (2f * surfaceHalf) * i / segments
                val y = waveYAt(x)
                if (i == 0) {
                    waterPath.moveTo(x, y)
                    surfacePath.moveTo(x, y)
                } else {
                    waterPath.lineTo(x, y)
                    surfacePath.lineTo(x, y)
                }
            }
            waterPath.lineTo(cx + bottomHalfIn, bottomYIn - cornerIn)
            waterPath.quadraticBezierTo(
                cx + bottomHalfIn, bottomYIn, cx + bottomHalfIn - cornerIn, bottomYIn
            )
            waterPath.lineTo(cx - bottomHalfIn + cornerIn, bottomYIn)
            waterPath.quadraticBezierTo(
                cx - bottomHalfIn, bottomYIn, cx - bottomHalfIn, bottomYIn - cornerIn
            )
            waterPath.close()

            clipPath(interiorPath) {
                // Dark interior so the mascot's black background screens away.
                drawPath(interiorPath, color = AlkaColors.Background.copy(alpha = 0.72f))
                drawPath(interiorPath, color = AlkaColors.Surface.copy(alpha = 0.35f))
                // Back of the rim opening.
                drawOval(
                    color = Color.Black.copy(alpha = 0.35f),
                    topLeft = Offset(cx - topHalfIn, topY - rimRy),
                    size = Size(topHalfIn * 2f, rimRy * 2f)
                )

                // Water, with stepped depth shading clipped to the water body.
                drawPath(waterPath, color = waterColor.copy(alpha = 0.90f))
                clipPath(waterPath) {
                    val depth = bottomYIn - surfaceY
                    for (band in 0 until 4) {
                        val bandTop = surfaceY + depth * (0.35f + band * 0.16f)
                        drawRect(
                            color = Color.Black.copy(alpha = 0.05f),
                            topLeft = Offset(cx - topHalfIn, bandTop),
                            size = Size(topHalfIn * 2f, bottomYIn - bandTop)
                        )
                    }
                    // Bright sheen just under the surface.
                    drawRect(
                        color = Color.White.copy(alpha = 0.10f),
                        topLeft = Offset(cx - topHalfIn, surfaceY),
                        size = Size(topHalfIn * 2f, 16.dp.toPx())
                    )
                }
                drawPath(
                    surfacePath,
                    color = surfaceColor.copy(alpha = 0.95f),
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                )

                // --- Crocodile pacing inside the glass ---
                val walk = walkState.value
                val walkingRight = directionState.value < 0.5f
                val dirSign = if (walkingRight) 1f else -1f
                // Ease slightly at the turn-around ends.
                val easedWalk = walk - sin(walk * (2.0 * PI).toFloat()) * 0.06f

                val mascotSize = 104.dp.toPx()
                val standingCenterY = bottomYIn - mascotSize * 0.40f
                val floatingCenterY = surfaceY + mascotSize * 0.36f
                // Stands in the shallows, then floats up with the water.
                var crocCenterY = min(standingCenterY, floatingCenterY)
                crocCenterY = crocCenterY.coerceAtLeast(topYIn + mascotSize * 0.30f)
                val range = (halfWidthAt(crocCenterY) - mascotSize * 0.30f)
                    .coerceAtLeast(10.dp.toPx()) * (if (isConnected) 0.55f else 1f)
                val crocCenterX = cx + (easedWalk * 2f - 1f) * range

                val bobY = if (isConnected) {
                    sin(wavePhase) * 4.dp.toPx()
                } else {
                    -abs(sin(walk * PI.toFloat() * 5f)) * 3.dp.toPx()
                }
                val tilt = if (isConnected) {
                    sin(wavePhase * 0.7f) * 2f
                } else {
                    dirSign * (2.5f + sin(walk * PI.toFloat() * 10f) * 1.2f)
                }
                val drawCenterY = crocCenterY + bobY

                // Dark halo so the screened mascot pops against bright water.
                drawOval(
                    color = AlkaColors.Background.copy(alpha = 0.42f),
                    topLeft = Offset(
                        crocCenterX - mascotSize * 0.52f,
                        drawCenterY - mascotSize * 0.48f
                    ),
                    size = Size(mascotSize * 1.04f, mascotSize * 0.96f)
                )
                if (isConnected || state is EngineState.Connecting) {
                    drawOval(
                        color = AlkaColors.Primary.copy(
                            alpha = if (isConnected) 0.16f else 0.09f
                        ),
                        topLeft = Offset(
                            crocCenterX - mascotSize * 0.58f,
                            drawCenterY - mascotSize * 0.54f
                        ),
                        size = Size(mascotSize * 1.16f, mascotSize * 1.08f),
                        blendMode = BlendMode.Screen
                    )
                }

                val fade = crossfade.value
                withTransform({
                    scale(
                        scaleX = dirSign,
                        scaleY = 1f,
                        pivot = Offset(crocCenterX, drawCenterY)
                    )
                    rotate(degrees = tilt * dirSign, pivot = Offset(crocCenterX, drawCenterY))
                }) {
                    val dstOffset = IntOffset(
                        (crocCenterX - mascotSize / 2f).roundToInt(),
                        (drawCenterY - mascotSize / 2f).roundToInt()
                    )
                    val dstSize = IntSize(mascotSize.roundToInt(), mascotSize.roundToInt())
                    if (fade < 1f) {
                        drawImage(
                            image = previousBitmap,
                            dstOffset = dstOffset,
                            dstSize = dstSize,
                            alpha = 1f - fade,
                            blendMode = BlendMode.Screen
                        )
                    }
                    drawImage(
                        image = currentBitmap,
                        dstOffset = dstOffset,
                        dstSize = dstSize,
                        alpha = fade,
                        blendMode = BlendMode.Screen
                    )
                }

                // Bubbles rising through the water.
                if (showBubbles) {
                    val bubblePhase = bubbleState.value
                    val waterDepth = bottomYIn - surfaceY
                    for (i in 0 until 18) {
                        val speed = 0.6f + hash01(i, 3) * 0.9f
                        val p = (hash01(i, 1) + bubblePhase * speed) % 1f
                        val y = bottomYIn - p * waterDepth
                        if (y < surfaceY + 4.dp.toPx()) continue
                        val x = cx + (hash01(i, 2) * 2f - 1f) *
                            (halfWidthAt(y) - 10.dp.toPx()).coerceAtLeast(4.dp.toPx()) +
                            sin(wavePhase * 2f + i * 1.7f) * 2.dp.toPx()
                        val radius = (1.5f + hash01(i, 4) * 3f + p * 1.5f).dp.toPx()
                        val alpha = (sin(p * PI.toFloat()) * 0.55f).coerceIn(0f, 0.55f)
                        drawCircle(
                            color = Color.White.copy(alpha = alpha),
                            radius = radius,
                            center = Offset(x, y),
                            style = Stroke(width = 1.2.dp.toPx())
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = alpha * 0.9f),
                            radius = radius * 0.32f,
                            center = Offset(x - radius * 0.35f, y - radius * 0.35f)
                        )
                    }
                }

                // Sparkles around the happy crocodile when connected.
                if (isConnected) {
                    for (i in 0 until 10) {
                        val angle = hash01(i, 5) * (2.0 * PI).toFloat()
                        val dist = mascotSize * (0.42f + hash01(i, 6) * 0.30f)
                        val sx = crocCenterX + cos(angle) * dist
                        val sy = drawCenterY + sin(angle) * dist * 0.8f +
                            sin(wavePhase * 1.3f + i * 2.1f) * 3.dp.toPx()
                        val twinkle = 0.5f + 0.5f * sin(wavePhase * 2.4f + i * 2.7f)
                        val arm = (2.5f + twinkle * 4f).dp.toPx()
                        val sparkleColor = AlkaColors.Primary.copy(alpha = 0.25f + twinkle * 0.65f)
                        drawLine(
                            sparkleColor,
                            Offset(sx - arm, sy),
                            Offset(sx + arm, sy),
                            strokeWidth = 1.8.dp.toPx(),
                            cap = StrokeCap.Round,
                            blendMode = BlendMode.Screen
                        )
                        drawLine(
                            sparkleColor,
                            Offset(sx, sy - arm),
                            Offset(sx, sy + arm),
                            strokeWidth = 1.8.dp.toPx(),
                            cap = StrokeCap.Round,
                            blendMode = BlendMode.Screen
                        )
                    }
                }

                // Diagonal glass reflection.
                reflectionPath.reset()
                reflectionPath.moveTo(cx - topHalfIn * 0.55f, topYIn)
                reflectionPath.lineTo(cx - topHalfIn * 0.10f, topYIn)
                reflectionPath.lineTo(cx - bottomHalfIn * 0.75f, bottomYIn)
                reflectionPath.lineTo(cx - bottomHalfIn * 1.05f, bottomYIn)
                reflectionPath.close()
                drawPath(reflectionPath, color = Color.White.copy(alpha = 0.045f))
            }

            // Rim: full ellipse stroke, then the brighter front arc.
            drawOval(
                color = Color.White.copy(alpha = 0.40f),
                topLeft = Offset(cx - topHalf, topY - rimRy),
                size = Size(topHalf * 2f, rimRy * 2f),
                style = Stroke(width = 2.dp.toPx())
            )
            drawArc(
                color = Color.White.copy(alpha = 0.65f),
                startAngle = 0f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(cx - topHalf, topY - rimRy),
                size = Size(topHalf * 2f, rimRy * 2f),
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
            )

            // Glass walls.
            drawPath(
                glassPath,
                brush = glassStrokeBrush,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            )
            drawPath(
                interiorPath,
                color = Color.White.copy(alpha = 0.14f),
                style = Stroke(width = 1.dp.toPx())
            )

            // Vertical highlight streaks down the walls.
            drawLine(
                color = Color.White.copy(alpha = 0.30f),
                start = Offset(cx - topHalf + 13.dp.toPx(), topY + 30.dp.toPx()),
                end = Offset(cx - bottomHalf + 11.dp.toPx(), bottomY - 38.dp.toPx()),
                strokeWidth = 7.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color.White.copy(alpha = 0.45f),
                start = Offset(cx - topHalf + 13.dp.toPx(), topY + 34.dp.toPx()),
                end = Offset(cx - bottomHalf + 11.dp.toPx(), bottomY - 52.dp.toPx()),
                strokeWidth = 2.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color.White.copy(alpha = 0.16f),
                start = Offset(cx + topHalf - 12.dp.toPx(), topY + 36.dp.toPx()),
                end = Offset(cx + bottomHalf - 10.dp.toPx(), bottomY - 60.dp.toPx()),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = label,
            color = labelColor,
            fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}
