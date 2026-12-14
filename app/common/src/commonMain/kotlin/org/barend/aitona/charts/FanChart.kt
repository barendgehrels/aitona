package org.barend.aitona.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** Text is laid out once, at this many pixels per millimeter, and drawn scaled */
internal const val BASE = 10f

/** Room around the fan, for the +N of the outer ring (mm) */
private const val MARGIN = 6f

/** The text widths, measured by the screen's text measurer; the same text is measured once */
@Composable
fun rememberTextWidth(): TextWidth {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    return remember(measurer, density) {
        val cache = HashMap<Pair<String, Boolean>, Float>()
        val probe = 100f
        TextWidth { text, isBold ->
            cache.getOrPut(text to isBold) {
                val style = TextStyle(fontSize = with(density) { probe.toSp() }, fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal)
                measurer.measure(text, style, softWrap = false, maxLines = 1).size.width / probe
            }
        }
    }
}

/** A line laid out for drawing, at [BASE] pixels per millimeter */
internal class DrawnLine(val layout: TextLayoutResult, val lineHeight: Float)

/**
 * The fan, as large as the room allows, times [zoom], moved by [pan]. A tap on someone gives
 * their id; a tap on the middle gives null.
 */
@Composable
fun FanChart(
    layout: FanChartLayout,
    zoom: Float,
    pan: Offset,
    onTransform: (zoom: Float, pan: Offset) -> Unit,
    onTap: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val texts = remember(layout, measurer, density) {
        val center = layoutLines(layout.center, measurer, density, lineFactor = 1.2f)
        val segments = layout.segments.map { layoutLines(it.lines, measurer, density, lineFactor = 1.18f) }
        val more = layout.segments.map { segment ->
            if (segment.more > 0) layoutLines(listOf(SizedLine("+${segment.more}", FanStyle.Name, 4.6f)), measurer, density, 1f).single() else null
        }
        Triple(center, segments, more)
    }
    Canvas(
        modifier
            .clipToBounds()
            .pointerInput(layout) {
                detectTransformGestures { _, panChange, zoomChange, _ ->
                    onTransform(zoomChange, panChange)
                }
            }
            .pointerInput(layout, zoom, pan) {
                detectTapGestures { position ->
                    val scale = fanScale(size.width.toFloat(), size.height.toFloat(), zoom)
                    val x = (position.x - size.width / 2f - pan.x) / scale
                    val y = (position.y - size.height / 2f - pan.y) / scale
                    val radius = hypot(x, y)
                    val angle = (atan2(x, -y) * 180f / PI.toFloat() + 360f) % 360f
                    when {
                        radius < CENTER_R -> onTap(null)
                        else -> layout.segmentAt(radius, angle)?.let { onTap(it.id) }
                    }
                }
            },
    ) {
        val scale = fanScale(size.width, size.height, zoom)
        val c = Offset(size.width / 2f + pan.x, size.height / 2f + pan.y)
        val (centerLines, segmentLines, moreLines) = texts
        for ((index, segment) in layout.segments.withIndex()) {
            val path = sector(c, scale, segment)
            drawPath(path, Color(segment.fill))
            drawPath(path, Color.White, style = Stroke(width = 0.45f * scale))
            val mid = (segment.a0 + segment.a1) / 2
            val lines = segmentLines[index]
            if (lines.isNotEmpty()) {
                // From the middle outwards; on the left half turned over, so it reads from left to right
                var rotation = mid - 90f
                if (mid % 360f in 180f..360f) rotation += 180f
                drawLines(lines, point(c, segment.textRadius * scale, mid), rotation, scale)
            }
            moreLines[index]?.let { more ->
                var rotation = mid - 90f
                if (mid % 360f in 180f..360f) rotation += 180f
                drawLines(listOf(more), point(c, (FAN_RADIUS + 2.4f) * scale, mid), rotation, scale, color = Color(segment.accent))
            }
        }
        drawCircle(Color(mix(layout.centerAccent, 0xFFFFFFFF, 0.82f)), CENTER_R * scale, c)
        drawCircle(Color(layout.centerAccent), CENTER_R * scale, c, style = Stroke(width = 0.6f * scale))
        drawLines(centerLines, c, 0f, scale)
    }
}

/** Pixels per millimeter: the fan with its margin fits the room */
private fun fanScale(width: Float, height: Float, zoom: Float) = min(width, height) / (2 * (FAN_RADIUS + MARGIN)) * zoom

internal fun point(c: Offset, r: Float, angle: Float): Offset {
    val t = angle * PI.toFloat() / 180f
    return Offset(c.x + r * sin(t), c.y - r * cos(t))
}

private fun sector(c: Offset, scale: Float, segment: FanSegment): Path =
    sector(c, scale, segment.r0, segment.r1, segment.a0, segment.a1)

/** A ring segment from [r0] to [r1] (mm); angles clockwise from the top */
internal fun sector(c: Offset, scale: Float, r0mm: Float, r1mm: Float, a0: Float, a1: Float): Path {
    val r0 = r0mm * scale
    val r1 = r1mm * scale
    val sweep = (a1 - a0).coerceAtMost(359.99f)
    val start = a0 - 90f
    return Path().apply {
        arcTo(Rect(c, r1), start, sweep, forceMoveTo = true)
        arcTo(Rect(c, r0), start + sweep, -sweep, forceMoveTo = false)
        close()
    }
}

internal fun layoutLines(lines: List<SizedLine>, measurer: TextMeasurer, density: Density, lineFactor: Float): List<DrawnLine> =
    lines.map { line ->
        val px = line.size * PT * BASE
        val color = when (line.style) {
            FanStyle.Dates -> MUTED
            else -> INK
        }
        val style = TextStyle(
            fontSize = with(density) { px.toSp() },
            fontWeight = if (line.style.isBold) FontWeight.Bold else FontWeight.Normal,
            color = Color(color),
            textAlign = TextAlign.Center,
        )
        DrawnLine(measurer.measure(line.text, style, softWrap = false, maxLines = 1), px * lineFactor)
    }

/** Lines centered on [at], turned by [rotation] degrees */
internal fun DrawScope.drawLines(lines: List<DrawnLine>, at: Offset, rotation: Float, scale: Float, color: Color = Color.Unspecified) {
    val total = lines.sumOf { it.lineHeight.toDouble() }.toFloat()
    translate(at.x, at.y) {
        rotate(rotation, pivot = Offset.Zero) {
            scale(scale / BASE, pivot = Offset.Zero) {
                var top = -total / 2
                for (line in lines) {
                    val size = line.layout.size
                    drawText(line.layout, color = color, topLeft = Offset(-size.width / 2f, top + (line.lineHeight - size.height) / 2f))
                    top += line.lineHeight
                }
            }
        }
    }
}

