package com.croco.vpn.mascot

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.croco.vpn.R
import com.croco.vpn.engine.EngineState
import com.croco.vpn.ui.CrocoColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private enum class MascotPose { RESTING, CONNECTING, CONNECTED }

private fun poseFor(state: EngineState): MascotPose = when (state) {
    is EngineState.Connected -> MascotPose.CONNECTED
    EngineState.Connecting, EngineState.Disconnecting -> MascotPose.CONNECTING
    else -> MascotPose.RESTING
}

/**
 * Animated crocodile mascot. Native Compose animation over original PNG art:
 * breathing idle, wake-up rise + glow while connecting, victory bounce and
 * floating energy particles when connected.
 */
@Composable
fun CrocoMascot(state: EngineState, animationsEnabled: Boolean, modifier: Modifier = Modifier) {
    val pose = poseFor(state)
    val infinite = rememberInfiniteTransition(label = "mascot")

    val breathing by infinite.animateFloat(
        initialValue = 1f, targetValue = 1.025f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Reverse),
        label = "breathing"
    )
    val sway by infinite.animateFloat(
        initialValue = -1.2f, targetValue = 1.2f,
        animationSpec = infiniteRepeatable(tween(3400, easing = LinearEasing), RepeatMode.Reverse),
        label = "sway"
    )
    val glowPulse by infinite.animateFloat(
        initialValue = 0.55f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse),
        label = "glow"
    )

    // Victory bounce: spring overshoot once when entering Connected.
    var victory by remember { mutableStateOf(0f) }
    LaunchedEffect(pose) {
        if (pose == MascotPose.CONNECTED && animationsEnabled) {
            victory = 1f
        }
    }
    val victoryScale by animateFloatAsState(
        targetValue = if (victory > 0f) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessLow),
        label = "victory"
    )

    val glowAlpha = when (pose) {
        MascotPose.RESTING -> 0.18f
        MascotPose.CONNECTING -> 0.45f * glowPulse + 0.25f
        MascotPose.CONNECTED -> 0.75f
    }
    val rise = when (pose) {
        MascotPose.RESTING -> 10f
        MascotPose.CONNECTING -> -6f
        MascotPose.CONNECTED -> -12f
    }
    val animatedRise by animateFloatAsState(rise, tween(700), label = "rise")

    Box(modifier = modifier.size(280.dp), contentAlignment = Alignment.Center) {
        // Emerald aura behind the mascot
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        listOf(
                            CrocoColors.Primary.copy(alpha = glowAlpha * 0.55f),
                            CrocoColors.Secondary.copy(alpha = glowAlpha * 0.22f),
                            Color.Transparent
                        )
                    ),
                    CircleShape
                )
        )
        if (animationsEnabled && pose != MascotPose.RESTING) {
            EnergyParticles(
                intensity = if (pose == MascotPose.CONNECTED) 1f else 0.7f,
                modifier = Modifier.fillMaxSize()
            )
        }
        Crossfade(targetState = pose, animationSpec = tween(650), label = "pose") { current ->
            val res = when (current) {
                MascotPose.RESTING -> R.drawable.croco_resting
                MascotPose.CONNECTING -> R.drawable.croco_connecting
                MascotPose.CONNECTED -> R.drawable.croco_connected
            }
            Image(
                painter = painterResource(res),
                contentDescription = "CROCO mascot",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(248.dp)
                    .clip(CircleShape)
                    .graphicsLayer {
                        val baseScale = if (animationsEnabled) breathing else 1f
                        val bounce = if (current == MascotPose.CONNECTED) {
                            1f + (1f - victoryScale) * 0.10f
                        } else 1f
                        scaleX = baseScale * bounce
                        scaleY = baseScale * bounce
                        rotationZ = if (animationsEnabled) sway else 0f
                        translationY = animatedRise
                    }
            )
        }
        // Vignette ring to blend the artwork's black background into the scene
        Box(
            Modifier
                .size(248.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        0.72f to Color.Transparent,
                        1f to CrocoColors.Background.copy(alpha = 0.85f)
                    )
                )
        )
    }
}

private class Particle(val angle: Float, val radius: Float, val speed: Float, val size: Float, val phase: Float)

@Composable
fun EnergyParticles(intensity: Float, modifier: Modifier = Modifier) {
    val particles = remember {
        List(42) {
            Particle(
                angle = Random.nextFloat() * (2 * PI).toFloat(),
                radius = 0.32f + Random.nextFloat() * 0.62f,
                speed = 0.15f + Random.nextFloat() * 0.45f,
                size = 1.5f + Random.nextFloat() * 3.5f,
                phase = Random.nextFloat() * (2 * PI).toFloat()
            )
        }
    }
    var timeMs by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        while (true) {
            withFrameMillis { frame -> timeMs = frame - start }
        }
    }
    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val maxRadius = size.minDimension / 2f
        val t = timeMs / 1000f
        particles.forEach { p ->
            val angle = p.angle + t * p.speed
            val bob = sin(t * 1.6f + p.phase) * 0.03f
            val r = (p.radius + bob) * maxRadius
            val pos = Offset(
                center.x + cos(angle) * r,
                center.y + sin(angle) * r - (t * 6f + p.phase * 10f) % 24f
            )
            val alpha = (0.35f + 0.65f * (0.5f + 0.5f * sin(t * 2.2f + p.phase))) * intensity
            drawCircle(
                color = CrocoColors.Primary.copy(alpha = alpha.coerceIn(0f, 1f)),
                radius = p.size,
                center = pos,
                blendMode = BlendMode.Screen
            )
        }
    }
}
