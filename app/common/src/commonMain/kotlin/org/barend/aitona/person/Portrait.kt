package org.barend.aitona.person

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas as GraphicsCanvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import org.barend.aitona.tree.TreePortrait
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A portrait is 3 wide by 4 high */
const val PORTRAIT_ASPECT = 3.0 / 4.0

/** Around an arrow, the first crop is this part of the height of the image (or less, on a tall image) */
private const val AROUND_ARROW = 0.45

/** The arrow's point is this far down in the first crop: a face, with some room above it */
private const val ARROW_DOWN = 0.4

/** The smallest crop, as a part of the image's shorter side */
private const val SMALLEST = 0.05

/**
 * The first crop of a new portrait on an image of [width] by [height] pixels: a 3:4 rectangle
 * around the [arrow] of the individual (relative, 0..1), or without one the largest 3:4
 * rectangle, centered.
 */
fun firstPortraitCrop(width: Int, height: Int, arrow: Pair<Double, Double>?): Crop {
    val largest = largestHeight(width, height)
    if (arrow == null) return centered(width, height, largest, 0.5, 0.5, 0.5)
    return centered(width, height, min(largest, AROUND_ARROW), arrow.first, arrow.second, ARROW_DOWN)
}

/** The largest 3:4 height (relative to the image's height) that fits */
private fun largestHeight(width: Int, height: Int): Double = min(1.0, width / (height * PORTRAIT_ASPECT))

/** The relative width of a 3:4 crop of relative height [h] on an image of [width] by [height] */
private fun widthOf(h: Double, width: Int, height: Int): Double = h * PORTRAIT_ASPECT * height / width

/** A 3:4 crop of relative height [h] with ([x], [y]) at its horizontal middle and [down] of its height, within the image */
private fun centered(width: Int, height: Int, h: Double, x: Double, y: Double, down: Double): Crop {
    val w = min(1.0, widthOf(h, width, height))
    return Crop((x - w / 2).coerceIn(0.0, max(0.0, 1.0 - w)), (y - h * down).coerceIn(0.0, max(0.0, 1.0 - h)), w, h)
}

/** The crop moved by [dx], [dy] (relative), staying within the image */
fun Crop.moved(dx: Double, dy: Double): Crop =
    copy(x = (x + dx).coerceIn(0.0, max(0.0, 1.0 - w)), y = (y + dy).coerceIn(0.0, max(0.0, 1.0 - h)))

/**
 * The crop with its lower right corner moved by [dy] (relative to the image's height), keeping
 * its shape and its upper left corner, within the image and not smaller than a few percent.
 */
fun Crop.resized(dy: Double, width: Int, height: Int): Crop {
    val ratio = w / h // keeps the shape, also of a crop that isn't 3:4 (imported)
    val smallest = SMALLEST * min(width, height) / height
    val largest = min(1.0 - y, (1.0 - x) / ratio)
    val newH = (h + dy).coerceIn(min(smallest, largest), largest)
    return copy(w = newH * ratio, h = newH)
}

/**
 * The part of a [bitmapWidth] by [bitmapHeight] image that is drawn in a box of [aspect] (width
 * over height): the [crop] (the whole image without one), made narrower or lower around its
 * center to have that shape.
 */
fun portraitSource(bitmapWidth: Int, bitmapHeight: Int, crop: Crop?, aspect: Double): Rect {
    val c = crop ?: Crop(0.0, 0.0, 1.0, 1.0)
    var left = c.x * bitmapWidth
    var top = c.y * bitmapHeight
    var w = c.w * bitmapWidth
    var h = c.h * bitmapHeight
    if (w / h > aspect) {
        val narrower = h * aspect
        left += (w - narrower) / 2
        w = narrower
    } else {
        val lower = w / aspect
        top += (h - lower) / 2
        h = lower
    }
    return Rect(left.toFloat(), top.toFloat(), (left + w).toFloat(), (top + h).toFloat())
}

/** The portrait of an individual, as the tree knows it: the image with a display copy and its crop */
fun portraitOf(person: PersonResponse): TreePortrait? =
    person.media.firstOrNull { it.portrait && it.display && it.sha256 != null }?.let { TreePortrait(it.sha256!!, it.crop) }

/** The [crop] of [bitmap], filling the whole space of the modifier */
@Composable
fun PortraitImage(bitmap: ImageBitmap, crop: Crop?, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val source = portraitSource(bitmap.width, bitmap.height, crop, size.width.toDouble() / size.height)
        val left = source.left.roundToInt().coerceIn(0, bitmap.width - 1)
        val top = source.top.roundToInt().coerceIn(0, bitmap.height - 1)
        drawImage(
            bitmap,
            srcOffset = IntOffset(left, top),
            srcSize = IntSize(
                source.width.roundToInt().coerceIn(1, bitmap.width - left),
                source.height.roundToInt().coerceIn(1, bitmap.height - top),
            ),
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            filterQuality = FilterQuality.Medium,
        )
    }
}

/** The size of a portrait as the charts keep it: small, as many of them are in memory */
const val PORTRAIT_PIXELS_W = 120
const val PORTRAIT_PIXELS_H = 160

/** The [crop] of [bitmap] (the whole image without one, its middle), as a small 3:4 image */
fun cropPortrait(bitmap: ImageBitmap, crop: Crop?): ImageBitmap {
    val source = portraitSource(bitmap.width, bitmap.height, crop, PORTRAIT_ASPECT)
    val left = source.left.roundToInt().coerceIn(0, bitmap.width - 1)
    val top = source.top.roundToInt().coerceIn(0, bitmap.height - 1)
    val target = ImageBitmap(PORTRAIT_PIXELS_W, PORTRAIT_PIXELS_H)
    GraphicsCanvas(target).drawImageRect(
        bitmap,
        srcOffset = IntOffset(left, top),
        srcSize = IntSize(source.width.roundToInt().coerceIn(1, bitmap.width - left), source.height.roundToInt().coerceIn(1, bitmap.height - top)),
        dstOffset = IntOffset.Zero,
        dstSize = IntSize(PORTRAIT_PIXELS_W, PORTRAIT_PIXELS_H),
        paint = Paint().apply { filterQuality = FilterQuality.Medium },
    )
    return target
}

/** The longest side of a thumbnail of the media grid, in pixels: small, as there can be many */
const val THUMBNAIL_PIXELS = 360

/** [bitmap] with its longest side at most [maxSide] pixels: a thumbnail */
fun scaledDown(bitmap: ImageBitmap, maxSide: Int = THUMBNAIL_PIXELS): ImageBitmap {
    val scale = maxSide.toFloat() / max(bitmap.width, bitmap.height)
    if (scale >= 1f) return bitmap
    val size = IntSize((bitmap.width * scale).roundToInt().coerceAtLeast(1), (bitmap.height * scale).roundToInt().coerceAtLeast(1))
    val target = ImageBitmap(size.width, size.height)
    GraphicsCanvas(target).drawImageRect(
        bitmap,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(bitmap.width, bitmap.height),
        dstOffset = IntOffset.Zero,
        dstSize = size,
        paint = Paint().apply { filterQuality = FilterQuality.Medium },
    )
    return target
}
