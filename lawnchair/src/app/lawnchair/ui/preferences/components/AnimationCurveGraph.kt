package app.lawnchair.ui.preferences.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.lawnchair.anim.PhysicsMode
import app.lawnchair.anim.math.CubicBezierEvaluator
import app.lawnchair.anim.math.SpringPhysics
import com.android.launcher3.R
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

private const val CURVE_SAMPLE_COUNT = 128

/**
 * Real-time 60fps custom Compose [Canvas] motion curve graph driven by the exact analytical
 * [SpringPhysics] oscillator and [CubicBezierEvaluator] math engine used by View transitions.
 */
@Composable
fun AnimationCurveGraph(
    mode: PhysicsMode,
    stiffness: Float,
    dampingRatio: Float,
    durationMs: Int,
    bezierX1: Float,
    bezierY1: Float,
    bezierX2: Float,
    bezierY2: Float,
    modifier: Modifier = Modifier,
) {
    val sampleT = remember { FloatArray(CURVE_SAMPLE_COUNT) }
    val sampleY = remember { FloatArray(CURVE_SAMPLE_COUNT) }
    val curvePath = remember { Path() }
    val fillPath = remember { Path() }
    val dashedEffect = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f) }

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val refLineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    val fillTop = primaryColor.copy(alpha = 0.24f)
    val fillBottom = primaryColor.copy(alpha = 0.02f)

    val settleMs = if (mode == PhysicsMode.SPRING) {
        SpringPhysics.sampleCurve(
            stiffness = stiffness,
            dampingRatio = dampingRatio,
            sampleCount = CURVE_SAMPLE_COUNT,
            outFractions = sampleT,
            outValues = sampleY,
        )
    } else {
        CubicBezierEvaluator.sampleCurve(
            x1 = bezierX1,
            y1 = bezierY1,
            x2 = bezierX2,
            y2 = bezierY2,
            sampleCount = CURVE_SAMPLE_COUNT,
            outT = sampleT,
            outY = sampleY,
        )
        durationMs.toLong()
    }

    var minVal = 0f
    var maxVal = 1.0f
    for (i in 0 until CURVE_SAMPLE_COUNT) {
        minVal = min(minVal, sampleY[i])
        maxVal = max(maxVal, sampleY[i])
    }
    if (mode == PhysicsMode.CUBIC_BEZIER) {
        minVal = min(minVal, min(bezierY1, bezierY2))
        maxVal = max(maxVal, max(bezierY1, bezierY2))
    }
    val yMin = min(-0.08f, minVal - 0.06f)
    val yMax = max(1.22f, maxVal + 0.08f)
    val ySpan = (yMax - yMin).coerceAtLeast(0.1f)

    val badgeText = if (mode == PhysicsMode.SPRING) {
        val regimeLabel = when {
            dampingRatio < 0.99f -> stringResource(R.string.animation_lab_regime_underdamped)
            dampingRatio <= 1.01f -> stringResource(R.string.animation_lab_regime_critical)
            else -> stringResource(R.string.animation_lab_regime_overdamped)
        }
        "$regimeLabel · ${stringResource(R.string.animation_lab_settle_ms, settleMs.toInt())}"
    } else {
        String.format(
            Locale.US,
            "(%.2f, %.2f) · (%.2f, %.2f) · %d ms",
            bezierX1,
            bezierY1,
            bezierX2,
            bezierY2,
            durationMs,
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.animation_lab_curve_graph_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(142.dp)
                .padding(top = 10.dp),
        ) {
            val padH = 8.dp.toPx()
            val padV = 8.dp.toPx()
            val w = (size.width - padH * 2f).coerceAtLeast(1f)
            val h = (size.height - padV * 2f).coerceAtLeast(1f)

            fun mapX(nx: Float): Float = padH + nx.coerceIn(0f, 1f) * w
            fun mapY(ny: Float): Float = padV + h * (1f - (ny - yMin) / ySpan)

            // 4x4 gridlines
            for (g in 0..4) {
                val frac = g / 4f
                val gx = padH + frac * w
                drawLine(
                    color = gridColor,
                    start = Offset(gx, padV),
                    end = Offset(gx, padV + h),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            val zeroY = mapY(0f)
            val oneY = mapY(1f)
            drawLine(
                color = gridColor,
                start = Offset(padH, zeroY),
                end = Offset(padH + w, zeroY),
                strokeWidth = 1.dp.toPx(),
            )
            drawLine(
                color = refLineColor,
                start = Offset(padH, oneY),
                end = Offset(padH + w, oneY),
                strokeWidth = 1.2.dp.toPx(),
                pathEffect = dashedEffect,
            )

            if (mode == PhysicsMode.CUBIC_BEZIER) {
                drawLine(
                    color = gridColor,
                    start = Offset(mapX(0f), mapY(0f)),
                    end = Offset(mapX(1f), mapY(1f)),
                    strokeWidth = 1.2.dp.toPx(),
                    pathEffect = dashedEffect,
                )
            }

            // Build curve path and fill area without per-frame object allocation.
            curvePath.reset()
            fillPath.reset()
            val startPxX = mapX(sampleT[0])
            val startPxY = mapY(sampleY[0])
            curvePath.moveTo(startPxX, startPxY)
            fillPath.moveTo(startPxX, zeroY)
            fillPath.lineTo(startPxX, startPxY)

            for (i in 1 until CURVE_SAMPLE_COUNT) {
                val pxX = mapX(sampleT[i])
                val pxY = mapY(sampleY[i])
                curvePath.lineTo(pxX, pxY)
                fillPath.lineTo(pxX, pxY)
            }
            val endPxX = mapX(sampleT[CURVE_SAMPLE_COUNT - 1])
            fillPath.lineTo(endPxX, zeroY)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(fillTop, fillBottom),
                    startY = padV,
                    endY = zeroY,
                ),
            )
            drawPath(
                path = curvePath,
                color = primaryColor,
                style = Stroke(
                    width = 2.6.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )

            if (mode == PhysicsMode.CUBIC_BEZIER) {
                val p0 = Offset(mapX(0f), mapY(0f))
                val p1 = Offset(mapX(bezierX1), mapY(bezierY1))
                val p2 = Offset(mapX(bezierX2), mapY(bezierY2))
                val p3 = Offset(mapX(1f), mapY(1f))
                val handleRadius = 5.dp.toPx()

                drawLine(color = secondaryColor.copy(alpha = 0.7f), start = p0, end = p1, strokeWidth = 1.6.dp.toPx())
                drawLine(color = secondaryColor.copy(alpha = 0.7f), start = p3, end = p2, strokeWidth = 1.6.dp.toPx())

                drawCircle(color = primaryColor, radius = 3.5.dp.toPx(), center = p0)
                drawCircle(color = primaryColor, radius = 3.5.dp.toPx(), center = p3)
                drawCircle(color = secondaryColor, radius = handleRadius, center = p1)
                drawCircle(color = secondaryColor, radius = handleRadius, center = p2)
            }
        }
    }
}
