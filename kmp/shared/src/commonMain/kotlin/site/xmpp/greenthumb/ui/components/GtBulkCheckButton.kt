package site.xmpp.greenthumb.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import site.xmpp.greenthumb.ui.theme.Motion
import site.xmpp.greenthumb.ui.theme.Radii
import site.xmpp.greenthumb.ui.theme.Sizes
import site.xmpp.greenthumb.ui.theme.Spacing

/** Доля прогресса, за которую замыкается кольцо; галочка рисуется в оставшейся части. */
private const val RingShare: Float = 0.6f

/** Галочка начинает рисоваться чуть раньше, чем замкнётся кольцо. */
private const val TickStart: Float = 0.4f

/**
 * Кнопка полива строки во время «Полить все» (вариант C «Тихие галочки»): та же форма и тот же размер,
 * что у [GtWaterButton] (compact — круг, иначе кнопка на всю ширину с подписью), поэтому подмена кнопки
 * не сдвигает строку. Вокруг капли рисуется кольцо, затем галочка; [queued] — часы вместо галочки
 * (полив лежит в журнале телефона). Не нажимается: повторный полив здесь не нужен.
 *
 * [progress] и [queued] читаются только при рисовании — кадры хореографии не перекомпоновывают строку.
 */
@Composable
public fun GtBulkCheckButton(
    progress: () -> Float,
    queued: () -> Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    label: String? = null,
    contentDescription: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val a11yLabel = contentDescription
    if (compact) {
        Box(
            modifier = modifier
                .size(Spacing.xxl + Spacing.lg)
                .background(scheme.primary, CircleShape)
                .semantics { if (a11yLabel != null) this.contentDescription = a11yLabel },
            contentAlignment = Alignment.Center,
        ) {
            BulkCheckIcon(progress = progress, queued = queued, side = Spacing.lg + Spacing.xxs, tint = scheme.onPrimary)
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = Sizes.touch)
                .background(scheme.primary, RoundedCornerShape(Radii.md))
                .semantics { if (a11yLabel != null) this.contentDescription = a11yLabel }
                .padding(vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs, Alignment.CenterHorizontally),
        ) {
            BulkCheckIcon(progress = progress, queued = queued, side = Spacing.md + Spacing.xxs, tint = scheme.onPrimary)
            if (label != null) {
                Text(text = label, style = MaterialTheme.typography.labelLarge, color = scheme.onPrimary, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun BulkCheckIcon(progress: () -> Float, queued: () -> Boolean, side: Dp, tint: Color) {
    val tick = remember { Path() }
    val measure = remember { PathMeasure() }
    val partial = remember { Path() }
    Box(modifier = Modifier.size(side), contentAlignment = Alignment.Center) {
        // Капля гаснет, пока замыкается кольцо.
        GtWaterDropMark(
            tint = tint,
            filled = true,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = 1f - (progress() / TickStart).coerceIn(0f, 1f) },
        )
        Canvas(modifier = Modifier.fillMaxSize()) {
            val p = progress()
            if (p <= 0f) return@Canvas
            val stroke = Stroke(width = size.minDimension * 0.11f, cap = StrokeCap.Round)
            val ring = Motion.OutCubic.transform((p / RingShare).coerceIn(0f, 1f))
            val inset = stroke.width / 2f
            drawArc(
                color = tint,
                startAngle = -90f,
                sweepAngle = 360f * ring,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - stroke.width, size.height - stroke.width),
                style = stroke,
            )
            val inner = ((p - TickStart) / (1f - TickStart)).coerceIn(0f, 1f)
            if (inner <= 0f) return@Canvas
            if (queued()) {
                drawClockHands(tint.copy(alpha = inner), stroke)
            } else {
                tick.reset()
                tick.moveTo(size.width * 0.3f, size.height * 0.52f)
                tick.lineTo(size.width * 0.45f, size.height * 0.67f)
                tick.lineTo(size.width * 0.72f, size.height * 0.36f)
                measure.setPath(tick, false)
                partial.reset()
                measure.getSegment(0f, measure.length * Motion.OutCubic.transform(inner), partial, true)
                drawPath(partial, tint, style = stroke)
            }
        }
    }
}

private fun DrawScope.drawClockHands(color: Color, stroke: Stroke) {
    val center = Offset(size.width * 0.5f, size.height * 0.5f)
    drawLine(color, center, Offset(size.width * 0.5f, size.height * 0.28f), stroke.width, StrokeCap.Round)
    drawLine(color, center, Offset(size.width * 0.68f, size.height * 0.6f), stroke.width, StrokeCap.Round)
}
