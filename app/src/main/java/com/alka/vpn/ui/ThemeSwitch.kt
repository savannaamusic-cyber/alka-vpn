package com.alka.vpn.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Dark/light switch recreated in Compose Canvas from the Uiverse CSS the
 * user sent (by Galahhad), with the exact colors and proportions:
 * container 5.625em x 2.5em, sun/moon 2.125em, halo container 3.375em,
 * light bg #3D7EAE, night bg #1D1F2C, sun #ECCA2F, moon #C4C9D1,
 * spots #959DB1, clouds #F3FDFF, back-clouds #AACADF, springy .5s motion.
 * Light: sky capsule, yellow sun, clouds at the bottom.
 * Dark: navy capsule, grey spotted moon, stars.
 */
@Composable
fun ThemeSwitch(
    darkTheme: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp
) {
    // 1em = height / 2.5 ; width = 5.625em.
    val width = height * (5.625f / 2.5f)
    val fraction by animateFloatAsState(
        targetValue = if (darkTheme) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 220f),
        label = "themeSwitch"
    )

    val lightBg = Color(0xFF3D7EAE)
    val nightBg = Color(0xFF1D1F2C)
    val sun = Color(0xFFECCA2F)
    val moon = Color(0xFFC4C9D1)
    val spot = Color(0xFF959DB1)
    val clouds = Color(0xFFF3FDFF)
    val backClouds = Color(0xFFAACADF)

    Canvas(
        modifier = modifier
            .size(width, height)
            .semantics {
                role = Role.Switch
                contentDescription = if (darkTheme) "حالت تاریک" else "حالت روشن"
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onToggle(!darkTheme) }
    ) {
        val em = size.height / 2.5f
        val radius = size.height / 2f
        val capsule = Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    left = 0f, top = 0f, right = size.width, bottom = size.height,
                    cornerRadius = CornerRadius(radius, radius)
                )
            )
        }

        clipPath(capsule) {
            // Container background (sky -> night).
            drawRect(color = lerp(lightBg, nightBg, fraction))

            // Stars (dark): slide in from the top like the CSS container.
            val starAlpha = fraction
            if (starAlpha > 0.01f) {
                val starY = -size.height * 0.55f + fraction * size.height * 0.55f
                val stars = listOf(
                    Offset(0.55f, 0.45f), Offset(1.05f, 0.95f), Offset(1.55f, 0.35f),
                    Offset(2.05f, 0.8f), Offset(0.8f, 1.55f), Offset(1.8f, 1.6f),
                    Offset(2.45f, 0.5f), Offset(0.35f, 1.1f)
                )
                stars.forEachIndexed { index, pos ->
                    val cx = pos.x * em
                    val cy = starY + pos.y * em
                    val r = (if (index % 3 == 0) 0.11f else 0.075f) * em
                    val star = Path().apply {
                        moveTo(cx, cy - r)
                        quadraticBezierTo(cx, cy, cx + r, cy)
                        quadraticBezierTo(cx, cy, cx, cy + r)
                        quadraticBezierTo(cx, cy, cx - r, cy)
                        quadraticBezierTo(cx, cy, cx, cy - r)
                        close()
                    }
                    drawPath(star, Color.White.copy(alpha = 0.92f * starAlpha))
                }
            }

            // Clouds (light): puffy row at the bottom, sinks away in dark.
            val cloudAlpha = 1f - fraction
            if (cloudAlpha > 0.01f) {
                val sink = fraction * size.height * 1.15f
                val baseY = size.height + 0.28f * em + sink
                // Back clouds first (bluish), then front clouds (white).
                val back = listOf(
                    Offset(0.2f, 0.55f), Offset(1.15f, 0.75f), Offset(2.1f, 0.5f),
                    Offset(3.1f, 0.8f), Offset(4.15f, 0.55f), Offset(5.1f, 0.75f)
                )
                back.forEach { pos ->
                    drawCircle(
                        color = backClouds.copy(alpha = cloudAlpha),
                        radius = 0.52f * em,
                        center = Offset(pos.x * em, baseY - pos.y * em)
                    )
                }
                val front = listOf(
                    Offset(0.55f, 0.35f), Offset(1.5f, 0.6f), Offset(2.5f, 0.32f),
                    Offset(3.5f, 0.62f), Offset(4.5f, 0.35f), Offset(5.45f, 0.6f)
                )
                front.forEach { pos ->
                    drawCircle(
                        color = clouds.copy(alpha = cloudAlpha),
                        radius = 0.58f * em,
                        center = Offset(pos.x * em, baseY - pos.y * em)
                    )
                }
            }

            // Sun/moon travel: circle-container offset = (3.375-2.5)/2 = .4375em.
            val offsetEm = 0.4375f
            val containerD = 3.375f * em
            val startCx = -offsetEm * em + containerD / 2f
            val endCx = size.width + offsetEm * em - containerD / 2f
            val cx = startCx + (endCx - startCx) * fraction
            val cy = size.height / 2f

            // Translucent halos around the circle (CSS box-shadow rings).
            listOf(1.25f, 0.625f, 0.0f).forEach { extra ->
                drawCircle(
                    color = Color.White.copy(alpha = 0.10f),
                    radius = containerD / 2f + extra * em,
                    center = Offset(cx, cy)
                )
            }

            // Sun disc, then moon disc sliding over it.
            val discR = 2.125f * em / 2f
            drawCircle(color = sun, radius = discR, center = Offset(cx, cy))
            drawCircle(
                color = Color(0xFFFEFFEF).copy(alpha = 0.35f),
                radius = discR,
                center = Offset(cx - discR * 0.12f, cy - discR * 0.12f),
                style = Stroke(width = 0.06f * em)
            )
            if (fraction > 0.01f) {
                // Moon enters from the right of the disc (CSS translateX 100% -> 0).
                val moonCx = cx + discR * 2f * (1f - fraction)
                val discClip = Path().apply {
                    addOval(
                        androidx.compose.ui.geometry.Rect(
                            left = cx - discR, top = cy - discR,
                            right = cx + discR, bottom = cy + discR
                        )
                    )
                }
                clipPath(discClip) {
                    drawCircle(color = moon, radius = discR, center = Offset(moonCx, cy))
                    // Craters (CSS spots), relative to the moon disc.
                    val spots = listOf(
                        Triple(0.42f, 0.78f, 0.34f),
                        Triple(1.45f, 1.05f, 0.19f),
                        Triple(0.95f, 0.42f, 0.13f)
                    )
                    spots.forEach { (sx, sy, sr) ->
                        drawCircle(
                            color = spot,
                            radius = sr * em,
                            center = Offset(
                                moonCx - discR + sx * em,
                                cy - discR + sy * em
                            )
                        )
                    }
                }
            }

            // Inner shadow hint (CSS inset box-shadow).
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.18f),
                topLeft = Offset(0f, 0f),
                size = Size(size.width, size.height),
                cornerRadius = CornerRadius(radius, radius),
                style = Stroke(width = 0.09f * em)
            )
        }
    }
}
