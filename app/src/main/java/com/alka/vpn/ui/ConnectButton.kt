package com.alka.vpn.ui

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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

/**
 * ALKANG connect button (3.1): one plain round button with a colored ring
 * and a small spider in the middle. No motion animation — only the ring /
 * fill color changes with the real engine state:
 * neutral (disconnected) -> amber (connecting) -> green (connected),
 * red on failure, then back to neutral. Tapping while connecting cancels.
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
    val spiderColor = when (state) {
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
                .clip(CircleShape)
                .background(fill)
                .border(5.dp, ring, CircleShape)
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
            SpiderIcon(color = spiderColor, modifier = Modifier.size(size * 0.34f))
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

/** Small spider drawn in Canvas: body, head, eight bent legs. */
@Composable
private fun SpiderIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val bodyR = size.minDimension * 0.20f
        val headR = size.minDimension * 0.13f
        val legWidth = size.minDimension * 0.055f

        // Eight legs, four per side, bent at the knee.
        for (side in listOf(-1f, 1f)) {
            for (i in 0..3) {
                val t = i / 3f // 0 = front leg, 1 = back leg
                val hip = Offset(cx + side * bodyR * 0.75f, cy - bodyR * 0.55f + t * bodyR * 1.1f)
                val knee = Offset(
                    cx + side * size.width * 0.40f,
                    cy - size.height * 0.34f + t * size.height * 0.52f
                )
                val foot = Offset(
                    cx + side * size.width * 0.47f,
                    cy - size.height * 0.16f + t * size.height * 0.58f
                )
                drawLine(color, hip, knee, legWidth, StrokeCap.Round)
                drawLine(color, knee, foot, legWidth, StrokeCap.Round)
            }
        }
        // Abdomen + head.
        drawCircle(color, bodyR, Offset(cx, cy + bodyR * 0.35f))
        drawCircle(color, headR, Offset(cx, cy - bodyR * 0.95f))
    }
}
