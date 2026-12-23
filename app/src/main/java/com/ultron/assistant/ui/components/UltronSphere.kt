package com.ultron.assistant.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.ultron.assistant.model.AssistantState
import com.ultron.assistant.ui.theme.UltronCrimson
import com.ultron.assistant.ui.theme.UltronDarkRed
import com.ultron.assistant.ui.theme.UltronHotCore
import com.ultron.assistant.ui.theme.UltronRed
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
fun UltronSphere(
    state: AssistantState,
    voiceRms: Float,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "ultron_sphere_transition")

    val primaryRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "primary_rotation"
    )

    val secondaryRotation by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "secondary_rotation"
    )

    val fastRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "fast_rotation"
    )

    val breathePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathe_phase"
    )

    val stateBoost by animateFloatAsState(
        targetValue = when (state) {
            AssistantState.IDLE -> 0f
            AssistantState.LISTENING -> 0.30f + (voiceRms.coerceIn(0f, 1f) * 0.45f)
            AssistantState.PROCESSING -> 0.45f
            AssistantState.SPEAKING -> 0.55f
        },
        animationSpec = tween(durationMillis = 220),
        label = "state_boost"
    )

    val auraAlpha by animateFloatAsState(
        targetValue = when (state) {
            AssistantState.IDLE -> 0.38f + breathePhase * 0.14f
            AssistantState.LISTENING -> 0.58f + voiceRms.coerceIn(0f, 1f) * 0.30f
            AssistantState.PROCESSING -> 0.65f + breathePhase * 0.20f
            AssistantState.SPEAKING -> 0.72f + breathePhase * 0.22f
        },
        animationSpec = tween(durationMillis = 180),
        label = "aura_alpha"
    )

    val coreColor by animateColorAsState(
        targetValue = when (state) {
            AssistantState.IDLE -> UltronRed
            AssistantState.LISTENING -> Color(0xFFFF3342)
            AssistantState.PROCESSING -> Color(0xFFFF5252)
            AssistantState.SPEAKING -> Color(0xFFFF6B73)
        },
        animationSpec = tween(durationMillis = 250),
        label = "core_color"
    )

    Canvas(modifier = modifier) {
        val minDim = min(size.width, size.height)
        val center = Offset(size.width / 2f, size.height / 2f)
        val pulseScale = 1f + (breathePhase * 0.06f) + (stateBoost * 0.10f)
        val coreRadius = minDim * 0.23f * pulseScale

        // 1. Deep layered outer crimson radial glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    coreColor.copy(alpha = auraAlpha * 0.85f),
                    UltronCrimson.copy(alpha = auraAlpha * 0.45f),
                    UltronDarkRed.copy(alpha = auraAlpha * 0.18f),
                    Color.Transparent
                ),
                center = center,
                radius = minDim * 0.50f
            ),
            radius = minDim * 0.50f,
            center = center
        )

        // 2. Outer segmented orbital ring
        val outerRingAngle = when (state) {
            AssistantState.PROCESSING -> fastRotation
            AssistantState.SPEAKING -> (primaryRotation * 1.5f) % 360f
            else -> primaryRotation
        }
        val outerRadius = minDim * 0.41f
        val outerTopLeft = Offset(center.x - outerRadius, center.y - outerRadius)
        val outerSize = Size(outerRadius * 2f, outerRadius * 2f)

        rotate(degrees = outerRingAngle, pivot = center) {
            for (segment in 0 until 3) {
                drawArc(
                    color = coreColor.copy(alpha = 0.72f),
                    startAngle = segment * 120f + 10f,
                    sweepAngle = 78f,
                    useCenter = false,
                    topLeft = outerTopLeft,
                    size = outerSize,
                    style = Stroke(width = minDim * 0.014f, cap = StrokeCap.Round)
                )
            }
        }

        // 3. Counter-rotating telemetry ring + orbiting energy nodes
        val midRadius = minDim * 0.34f
        val midTopLeft = Offset(center.x - midRadius, center.y - midRadius)
        val midSize = Size(midRadius * 2f, midRadius * 2f)
        val midAngle = when (state) {
            AssistantState.PROCESSING -> (secondaryRotation * 1.8f) % 360f
            AssistantState.LISTENING -> (secondaryRotation * 1.3f) % 360f
            else -> secondaryRotation
        }

        rotate(degrees = midAngle, pivot = center) {
            drawArc(
                color = UltronHotCore.copy(alpha = 0.55f),
                startAngle = 15f,
                sweepAngle = 130f,
                useCenter = false,
                topLeft = midTopLeft,
                size = midSize,
                style = Stroke(width = minDim * 0.010f, cap = StrokeCap.Round)
            )
            drawArc(
                color = UltronRed.copy(alpha = 0.85f),
                startAngle = 195f,
                sweepAngle = 130f,
                useCenter = false,
                topLeft = midTopLeft,
                size = midSize,
                style = Stroke(width = minDim * 0.010f, cap = StrokeCap.Round)
            )

            // Orbiting node dots
            val rad1 = 15.0 * PI / 180.0
            val rad2 = 195.0 * PI / 180.0
            drawCircle(
                color = UltronHotCore,
                radius = minDim * 0.014f,
                center = Offset(
                    center.x + (midRadius * cos(rad1)).toFloat(),
                    center.y + (midRadius * sin(rad1)).toFloat()
                )
            )
            drawCircle(
                color = UltronHotCore,
                radius = minDim * 0.014f,
                center = Offset(
                    center.x + (midRadius * cos(rad2)).toFloat(),
                    center.y + (midRadius * sin(rad2)).toFloat()
                )
            )
        }

        // 4. Inner containment ring
        val innerRingRadius = coreRadius * 1.18f
        drawCircle(
            color = coreColor.copy(alpha = 0.45f + breathePhase * 0.25f),
            radius = innerRingRadius,
            center = center,
            style = Stroke(width = minDim * 0.008f)
        )

        // 5. Shaded 3D core sphere with off-center hot specular highlight
        val highlightOffset = Offset(
            x = center.x - coreRadius * 0.26f,
            y = center.y - coreRadius * 0.28f
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    UltronHotCore.copy(alpha = 0.95f),
                    coreColor,
                    UltronCrimson,
                    Color(0xFF320006)
                ),
                center = highlightOffset,
                radius = coreRadius * 1.25f
            ),
            radius = coreRadius,
            center = center
        )

        // 6. Rotating internal core energy filaments
        val innerTopLeft = Offset(center.x - coreRadius * 0.72f, center.y - coreRadius * 0.72f)
        val innerSize = Size(coreRadius * 1.44f, coreRadius * 1.44f)
        rotate(degrees = (primaryRotation * 2f) % 360f, pivot = center) {
            drawArc(
                color = Color.White.copy(alpha = 0.42f + stateBoost * 0.35f),
                startAngle = 0f,
                sweepAngle = 72f,
                useCenter = false,
                topLeft = innerTopLeft,
                size = innerSize,
                style = Stroke(width = minDim * 0.007f, cap = StrokeCap.Round)
            )
            drawArc(
                color = UltronHotCore.copy(alpha = 0.38f + stateBoost * 0.30f),
                startAngle = 180f,
                sweepAngle = 64f,
                useCenter = false,
                topLeft = innerTopLeft,
                size = innerSize,
                style = Stroke(width = minDim * 0.007f, cap = StrokeCap.Round)
            )
        }
    }
}
