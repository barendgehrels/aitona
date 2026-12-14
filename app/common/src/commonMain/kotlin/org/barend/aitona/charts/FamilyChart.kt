package org.barend.aitona.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import org.barend.aitona.tree.TreePortrait
import kotlin.math.min
import kotlin.math.roundToInt

/** Room around the chart (mm) */
private const val MARGIN = 4f

private val CARD_FILL = Color.White
private val BORDER = Color(0xFFB8BEC4)
private val CONNECTOR = Color(0xFF8A939B)
private val EMPTY_PHOTO = Color(0xFFD5D9DD)
private val PHOTO_BACK = Color(0xFFF3F4F5)

/** How far a wheel step pans (px), and how much a wheel step zooms with Ctrl or Cmd */
private const val WHEEL_PAN = 40f
private const val WHEEL_ZOOM = 1.1f

/**
 * The family chart, as a whole in the room at [zoom] 1, times [zoom], moved by [pan]. A tap on
 * someone gives their id. The wheel scrolls (with Shift sideways), with Ctrl or Cmd it zooms
 * around the pointer; pinching zooms too.
 */
@Composable
fun FamilyChart(
    layout: FamilyChartLayout,
    portraits: Map<TreePortrait, ImageBitmap>,
    onLoadPortrait: (TreePortrait) -> Unit,
    zoom: Float,
    pan: Offset,
    onTransform: (zoom: Float, pan: Offset) -> Unit,
    onTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(layout) { for (portrait in layout.portraits) onLoadPortrait(portrait) }
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val texts = remember(layout, measurer, density) {
        val captions = layout.cards.map { card -> card.slots.map { layoutLines(it.lines, measurer, density, lineFactor = LINE_FACTOR) } }
        val groups = layout.groups.map { group -> group.entries.map { layoutLines(it.lines, measurer, density, lineFactor = LINE_FACTOR) } }
        val more = layout.cards.associateWith { card ->
            card.more.takeIf { it > 0 }?.let { layoutLines(listOf(SizedLine("+$it", FanStyle.Dates, 5f)), measurer, density, LINE_FACTOR) }
        }
        Triple(captions, groups, more)
    }
    val currentZoom by rememberUpdatedState(zoom)
    val currentPan by rememberUpdatedState(pan)
    val transform by rememberUpdatedState(onTransform)
    Canvas(
        modifier
            .clipToBounds()
            .pointerInput(layout) {
                detectTransformGestures { centroid, panChange, zoomChange, _ ->
                    transform(zoomChange, panChange + aroundPoint(centroid, size.width / 2f, size.height / 2f, currentPan, zoomChange))
                }
            }
            .pointerInput(layout) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type != PointerEventType.Scroll) continue
                        val change = event.changes.firstOrNull() ?: continue
                        val delta = change.scrollDelta
                        if (event.keyboardModifiers.isCtrlPressed || event.keyboardModifiers.isMetaPressed) {
                            val factor = if (delta.y < 0) WHEEL_ZOOM else 1f / WHEEL_ZOOM
                            transform(factor, aroundPoint(change.position, size.width / 2f, size.height / 2f, currentPan, factor))
                        } else {
                            val sideways = event.keyboardModifiers.isShiftPressed
                            val dx = if (sideways) delta.y else delta.x
                            val dy = if (sideways) 0f else delta.y
                            transform(1f, Offset(-dx * WHEEL_PAN, -dy * WHEEL_PAN))
                        }
                        change.consume()
                    }
                }
            }
            .pointerInput(layout) {
                detectTapGestures { position ->
                    val scale = familyScale(layout, size.width.toFloat(), size.height.toFloat(), currentZoom)
                    val origin = familyOrigin(layout, size.width.toFloat(), size.height.toFloat(), scale, currentPan)
                    layout.idAt((position.x - origin.x) / scale, (position.y - origin.y) / scale)?.let(onTap)
                }
            },
    ) {
        val scale = familyScale(layout, size.width, size.height, zoom)
        val origin = familyOrigin(layout, size.width, size.height, scale, pan)
        fun at(x: Float, y: Float) = Offset(origin.x + x * scale, origin.y + y * scale)
        val (captions, groups, more) = texts

        for (line in layout.lines) {
            drawLine(CONNECTOR, at(line.x0, line.y0), at(line.x1, line.y1), strokeWidth = 0.3f * scale)
        }
        for ((c, card) in layout.cards.withIndex()) {
            box(at(card.x, card.y), Size(card.w * scale, card.h * scale), scale)
            for ((s, slot) in card.slots.withIndex()) {
                photo(at(slot.photoX, slot.photoY), scale, slot.portrait?.let { portraits[it] })
                val lines = captions[c][s]
                drawLines(lines, at(slot.centerX, slot.captionTop + height(slot.lines) / 2), 0f, scale)
            }
            more[card]?.let { drawLines(it, at(card.x + card.w / 2, card.y + card.h + 2.5f), 0f, scale) }
        }
        for ((g, group) in layout.groups.withIndex()) {
            box(at(group.x, group.y), Size(group.w * scale, group.h * scale), scale)
            for ((e, entry) in group.entries.withIndex()) {
                drawLines(groups[g][e], at(group.x + group.w / 2, entry.y + height(entry.lines) / 2), 0f, scale)
            }
        }
    }
}

/** The line height of the chart's texts, relative to their size */
private const val LINE_FACTOR = 1.18f

private fun height(lines: List<SizedLine>) = lines.sumOf { (it.size * PT * LINE_FACTOR).toDouble() }.toFloat()

/** A card: white, with a thin gray border */
private fun DrawScope.box(topLeft: Offset, size: Size, scale: Float) {
    val corner = CornerRadius(1.2f * scale)
    drawRoundRect(CARD_FILL, topLeft, size, corner)
    drawRoundRect(BORDER, topLeft, size, corner, style = Stroke(0.25f * scale))
}

/** The portrait, or a light gray oval where it would be */
private fun DrawScope.photo(topLeft: Offset, scale: Float, bitmap: ImageBitmap?) {
    val size = Size(PHOTO_W * scale, PHOTO_H * scale)
    if (bitmap != null) {
        drawImage(
            bitmap,
            dstOffset = IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()),
            dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
            filterQuality = FilterQuality.Medium,
        )
        return
    }
    drawRect(PHOTO_BACK, topLeft, size)
    val inset = 1.5f * scale
    drawOval(EMPTY_PHOTO, topLeft + Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset), style = Stroke(0.4f * scale))
}

/** Pixels per millimeter: at zoom 1 the whole chart with its margin fits the room */
internal fun familyScale(layout: FamilyChartLayout, width: Float, height: Float, zoom: Float): Float =
    min(width / (layout.width + 2 * MARGIN), height / (layout.height + 2 * MARGIN)) * zoom

/** Where the chart's (0, 0) is drawn: centered, moved by [pan] */
private fun familyOrigin(layout: FamilyChartLayout, width: Float, height: Float, scale: Float, pan: Offset) =
    Offset(width / 2f - layout.width * scale / 2f + pan.x, height / 2f - layout.height * scale / 2f + pan.y)

/** The extra pan that keeps [point] in place when zooming by [factor] around the middle of the room */
private fun aroundPoint(point: Offset, centerX: Float, centerY: Float, pan: Offset, factor: Float): Offset {
    val fromCenter = point - Offset(centerX, centerY) - pan
    return fromCenter * (1f - factor)
}
