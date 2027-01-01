package com.alka.vpn.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun SpiderWebEffect(
    modifier: Modifier = Modifier,
    color: Color = Color.White.copy(alpha = 0.22f)
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            resumed = event == Lifecycle.Event.ON_RESUME ||
                (resumed && event != Lifecycle.Event.ON_PAUSE)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val transition = rememberInfiniteTransition(label = "web")
    val movement by transition.animateFloat(
        initialValue = -0.015f,
        targetValue = 0.015f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "movement"
    )
    val wave = if (resumed) movement else 0f
    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension * 0.48f
        val strands = 12
        for (i in 0 until strands) {
            val angle = (2.0 * PI * i / strands).toFloat()
            val end = Offset(
                center.x + cos(angle) * radius,
                center.y + sin(angle) * radius
            )
            drawLine(
                color = color,
                start = center,
                end = end,
                strokeWidth = 1.1.dp.toPx()
            )
        }
        for (ring in 1..7) {
            val r = radius * ring / 7f
            val path = Path()
            val steps = strands * 8
            for (i in 0..steps) {
                val angle = i * 2f * PI.toFloat() / steps
                val sag = (0.5f - 0.5f * cos(angle * strands)) * r * 0.06f
                val rr = r - sag + wave * r
                val x = center.x + rr * cos(angle)
                val y = center.y + rr * sin(angle)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = color,
                style = Stroke(width = 0.8.dp.toPx())
            )
        }
    }
}
