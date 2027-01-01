package com.alka.vpn.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alka.vpn.R
import com.alka.vpn.engine.EngineState

/**
 * ALKANG connect button: round button with a gradient colored ring,
 * soft status glow and the ALKANG character centered in the middle.
 * Effects live on the button only; home stays quiet. Color = real
 * state: neutral ->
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
            Image(
                painter = painterResource(R.drawable.alkang_character),
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(size * 0.62f),
                contentScale = ContentScale.Fit
            )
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

