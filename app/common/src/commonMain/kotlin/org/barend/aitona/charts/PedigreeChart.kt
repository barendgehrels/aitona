package org.barend.aitona.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

/** Room around the ancestor fan (mm) */
private const val MARGIN = 3f

/**
 * The ancestor fan, as large as the room allows, times [zoom], moved by [pan]. A tap on someone
 * gives their id; a tap on the middle gives null.
 */
@Composable
fun PedigreeChart(
    layout: PedigreeChartLayout,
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
        val radial = layout.segments.map { layoutLines(it.lines, measurer, density, lineFactor = 1.18f) }
        // Every character once per style and size
        val glyphs = layout.segments.flatMap { it.glyphs }.map { SizedLine(it.text, it.style, it.size) }.distinct()
            .associateWith { layoutLines(listOf(it), measurer, density, lineFactor = 1f).single() }
        Triple(center, radial, glyphs)
    }
    Canvas(
        modifier
            .clipToBounds()
            .pointerInput(layout) {
                detectTransformGestures { _, panChange, zoomChange, _ -> onTransform(zoomChange, panChange) }
            }
            .pointerInput(layout, zoom, pan) {
                detectTapGestures { position ->
                    val scale = pedigreeScale(size.width.toFloat(), size.height.toFloat(), zoom)
                    val x = (position.x - size.width / 2f - pan.x) / scale
                    val y = (position.y - size.height / 2f - pan.y) / scale
                    val radius = hypot(x, y)
                    val angle = (atan2(x, -y) * 180f / PI.toFloat() + 360f) % 360f
                    when {
                        radius < PEDIGREE_CENTER_R -> onTap(null)
                        else -> layout.segmentAt(radius, angle)?.let { onTap(it.id) }
                    }
                }
            },
    ) {
        val scale = pedigreeScale(size.width, size.height, zoom)
        val c = Offset(size.width / 2f + pan.x, size.height / 2f + pan.y)
        val (centerLines, radialLines, glyphLines) = texts
        for ((index, segment) in layout.segments.withIndex()) {
            val path = sector(c, scale, segment.r0, segment.r1, segment.a0, segment.a1)
            drawPath(path, Color(segment.fill))
            drawPath(path, Color.White, style = Stroke(width = 0.4f * scale))
            val lines = radialLines[index]
            if (lines.isNotEmpty()) {
                // From the middle outwards; on the left half turned over, so it reads from left to right
                val mid = (segment.a0 + segment.a1) / 2
                var rotation = mid - 90f
                if (((mid % 360f) + 360f) % 360f in 180f..360f) rotation += 180f
                drawLines(lines, point(c, segment.textRadius * scale, mid), rotation, scale)
            }
            for (glyph in segment.glyphs) {
                val line = glyphLines.getValue(SizedLine(glyph.text, glyph.style, glyph.size))
                drawLines(listOf(line), point(c, glyph.radius * scale, glyph.angle), glyph.rotation, scale)
            }
        }
        drawCircle(Color(mix(layout.centerAccent, 0xFFFFFFFF, 0.82f)), PEDIGREE_CENTER_R * scale, c)
        drawCircle(Color(layout.centerAccent), PEDIGREE_CENTER_R * scale, c, style = Stroke(width = 0.6f * scale))
        drawLines(centerLines, c, 0f, scale)
    }
}

/** Pixels per millimeter: the fan with its margin fits the room */
private fun pedigreeScale(width: Float, height: Float, zoom: Float) = min(width, height) / (2 * (PEDIGREE_RADIUS + MARGIN)) * zoom
