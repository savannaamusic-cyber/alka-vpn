package com.alka.vpn.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alka.vpn.engine.EngineState
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun PowerConnectButton(
    state: EngineState,
    hapticsEnabled: Boolean,
    onClick: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val (main, second, label) = when (state) {
        is EngineState.Connected -> Triple(Color(0xFF14D95F), Color(0xFF00E5A0), "قطع کن")
        EngineState.Connecting -> Triple(Color(0xFFFF8A00), Color(0xFFFFC107), "لغو")
        EngineState.Disconnecting -> Triple(Color(0xFFFF8A00), Color(0xFFFFC107), "در حال قطع…")
        is EngineState.Error -> Triple(Color(0xFFFF5252), Color(0xFFFF8A80), "تلاش دوباره")
        EngineState.Disconnected -> Triple(Color(0xFF8A94A6), Color(0xFF5B6B82), "وصل شو")
    }
    val transition = rememberInfiniteTransition(label = "orbit")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (state is EngineState.Connecting) 2600 else 9000,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbitAngle"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(232.dp)
                .semantics {
                    role = Role.Button
                    contentDescription = label
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    if (hapticsEnabled) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    onClick()
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.size(232.dp)) {
                val center = Offset(size.width / 2, size.height / 2)
                val orbitR = size.minDimension / 2 - 14.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(main.copy(alpha = 0.28f * pulse), Color.Transparent),
                        center = center,
                        radius = orbitR
                    ),
                    radius = orbitR,
                    center = center
                )
                drawCircle(
                    color = main.copy(alpha = 0.16f),
                    radius = orbitR,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )
                drawCircle(
                    color = main.copy(alpha = 0.10f),
                    radius = orbitR - 16.dp.toPx(),
                    center = center,
                    style = Stroke(width = 1.dp.toPx())
                )
                for (i in 0 until 14) {
                    val a = Math.toRadians(angle + i * (360.0 / 14))
                    val r = orbitR - (i % 3) * 8.dp.toPx()
                    val p = Offset(
                        center.x + (r * cos(a)).toFloat(),
                        center.y + (r * sin(a)).toFloat()
                    )
                    drawCircle(
                        color = if (i % 3 == 0) second else main,
                        radius = (if (i % 4 == 0) 3.2f else 2f).dp.toPx(),
                        center = p,
                        alpha = 0.45f + 0.55f * pulse
                    )
                }
                val ringR = 74.dp.toPx()
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(main, second, main.copy(alpha = 0.25f), main),
                        center = center
                    ),
                    radius = ringR,
                    center = center,
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFF16233F), Color(0xFF0A1226)),
                        center = center,
                        radius = ringR
                    ),
                    radius = ringR - 8.dp.toPx(),
                    center = center
                )
                val iconR = 30.dp.toPx()
                drawArc(
                    color = main,
                    startAngle = -55f,
                    sweepAngle = 290f,
                    useCenter = false,
                    topLeft = Offset(center.x - iconR, center.y - iconR + 4.dp.toPx()),
                    size = Size(iconR * 2, iconR * 2),
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                )
                drawLine(
                    color = main,
                    start = Offset(center.x, center.y - iconR - 2.dp.toPx()),
                    end = Offset(center.x, center.y - 4.dp.toPx()),
                    strokeWidth = 7.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = main
        )
    }
}
