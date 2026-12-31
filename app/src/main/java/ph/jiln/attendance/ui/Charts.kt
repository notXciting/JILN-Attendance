package ph.jiln.attendance.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.data.GatheringPulse
import kotlin.math.max

/**
 * Small, dependency-free chart kit used by the Home command center and
 * Member 360. Everything is drawn with Canvas / layout primitives so it stays
 * offline, themeable and readable at large font scales.
 */

/** Circular attendance-rate ring with the percent in the middle. */
@Composable
fun RateRing(
    percent: Int?,
    modifier: Modifier = Modifier,
    size: Dp = 76.dp,
    stroke: Dp = 8.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    track: Color = MaterialTheme.colorScheme.surfaceVariant,
    caption: String? = null
) {
    val label = percent?.let { "$it percent" } ?: "No records yet"
    Box(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = caption?.let { "$it: $label" } ?: label },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(size)) {
            val strokePx = stroke.toPx()
            val diameter = this.size.minDimension - strokePx
            val topLeft = Offset((this.size.width - diameter) / 2f, (this.size.height - diameter) / 2f)
            val arcSize = Size(diameter, diameter)
            drawArc(
                color = track,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (percent != null && percent > 0) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * (percent.coerceIn(0, 100) / 100f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = percent?.let { "$it%" } ?: "—",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (caption != null) {
                Text(
                    text = caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * Month pulse: one bar per Sunday, height = attendance rate. An untouched
 * Sunday is a short ghost bar; tapping a bar opens that Sunday's attendance.
 */
@Composable
fun PulseBars(
    pulses: List<GatheringPulse>,
    modifier: Modifier = Modifier,
    onTap: ((GatheringPulse) -> Unit)? = null
) {
    val emptyBar = MaterialTheme.colorScheme.surfaceVariant
    val barColor = MaterialTheme.colorScheme.primary
    val maxBarHeight = 52.dp
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        for (pulse in pulses) {
            val rate = pulse.ratePercent
            val barHeight: Dp = when {
                !pulse.recorded || rate == null -> 6.dp
                else -> 8.dp + (maxBarHeight - 8.dp) * (rate.coerceIn(0, 100) / 100f)
            }
            val rateLabel = when {
                !pulse.recorded -> "—"
                rate == null -> "—"
                else -> "$rate%"
            }
            val semanticsText = "${pulse.title} on day ${pulse.dateEpochDay}: " +
                if (pulse.recorded) "${pulse.present} of ${pulse.total} present" else "no record"
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(JilnTokens.Radius.md))
                    .then(
                        if (onTap != null) Modifier
                            .clickable { onTap(pulse) }
                            .semantics { contentDescription = semanticsText }
                        else Modifier
                    )
                    .padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = rateLabel,
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = if (pulse.recorded) barColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(barHeight)
                        .clip(RoundedCornerShape(JilnTokens.Radius.sm))
                        .background(if (pulse.recorded) barColor else emptyBar)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "W${ph.jiln.attendance.data.DateUtils.weekColumn(
                        java.time.LocalDate.ofEpochDay(pulse.dateEpochDay)
                    )}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/** Tiny line chart over a numeric series; null points are skipped. */
@Composable
fun Sparkline(
    values: List<Float>,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary
) {
    if (values.size < 2) return
    val minValue = values.min()
    val maxValue = values.max()
    val span = max(1e-3f, maxValue - minValue)
    Canvas(
        modifier = modifier
            .height(40.dp)
            .fillMaxWidth()
            .semantics { contentDescription = "Trend of ${values.size} points" }
    ) {
        val w = size.width
        val h = size.height
        val stepX = w / (values.size - 1).toFloat()
        val path = Path()
        values.forEachIndexed { index, value ->
            val x = index * stepX
            val y = h - ((value - minValue) / span) * (h - 8.dp.toPx()) - 4.dp.toPx()
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
        )
        // End dot anchors the eye at the latest value.
        val lastX = (values.size - 1) * stepX
        val lastY = h - ((values.last() - minValue) / span) * (h - 8.dp.toPx()) - 4.dp.toPx()
        drawCircle(color = color, radius = 3.dp.toPx(), center = Offset(lastX, lastY))
    }
}

/** Small pill showing a change, e.g. "+3 vs last month". */
@Composable
fun DeltaPill(
    delta: Int,
    suffix: String = "vs last month",
    modifier: Modifier = Modifier
) {
    val extras = LocalJilnExtras.current
    val (container, content) = when {
        delta > 0 -> extras.successContainer to extras.onSuccessContainer
        delta < 0 -> extras.warningContainer to extras.onWarningContainer
        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val sign = if (delta > 0) "+" else ""
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(JilnTokens.PillPercent))
            .background(container)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = "$sign$delta $suffix",
            style = MaterialTheme.typography.labelSmall.tabular(),
            color = content,
            maxLines = 1
        )
    }
}
