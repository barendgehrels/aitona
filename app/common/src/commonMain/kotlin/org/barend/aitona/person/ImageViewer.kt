package org.barend.aitona.person

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.media_image
import org.barend.aitona.resources.button_open_original
import org.barend.aitona.resources.button_close
import org.barend.aitona.resources.button_search
import org.barend.aitona.resources.node_name
import org.barend.aitona.resources.image_on_this_image
import org.barend.aitona.resources.image_place_hint
import org.barend.aitona.resources.image_remove_arrow
import org.barend.aitona.resources.image_not_on_image
import org.barend.aitona.resources.image_someone_else
import org.barend.aitona.resources.image_nobody_found
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.barend.aitona.tree.TreeAction
import kotlin.math.min
import kotlin.math.roundToInt

private val ARROW_COLOR = Color(0xFFD32F2F)
/** The arrow a click places, in the Studio */
private val PLACING_COLOR = Color(0xFFFFA000)
private val SIDE_WIDTH = 300.dp
private val WIDE = 720.dp

/**
 * An image as large as the window allows, with a red arrow to each person on it who has one,
 * numbered from left to right, and the list of the people on it (a click on a name selects them).
 * With [canEdit] (the Studio): choose a person, then click on the image where they are; and add
 * someone else to the image, or remove them.
 */
@Composable
fun ImageViewer(view: ImageView, item: PersonMedia, bitmap: ImageBitmap?, onAction: (TreeAction) -> Unit, canEdit: Boolean) {
    val close = { onAction(TreeAction.CloseImage) }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxSize(0.94f)) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item.title?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.media_image), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (view.isSaving) CircularProgressIndicator(Modifier.padding(end = 8.dp).size(18.dp), strokeWidth = 2.dp)
                    item.sha256?.let { sha256 ->
                        TextButton(onClick = { onAction(TreeAction.OpenMedia(sha256)) }) { Text(stringResource(Res.string.button_open_original)) }
                    }
                    TextButton(onClick = close) { Text(stringResource(Res.string.button_close)) }
                }
                val numbers = arrowNumbers(item.people)
                val onPlace: ((Double, Double) -> Unit)? = view.placing.takeIf { canEdit && !view.isSaving }?.let { person ->
                    { x, y -> onAction(TreeAction.SetArrow(person, x, y)) }
                }
                val image = @Composable { modifier: Modifier ->
                    Box(modifier, contentAlignment = Alignment.Center) {
                        if (bitmap == null) CircularProgressIndicator()
                        else ImageWithArrows(bitmap, item.people, numbers, view.placing.takeIf { canEdit }, onPlace)
                    }
                }
                val people = @Composable { modifier: Modifier ->
                    PeopleOnImage(view, item.people, numbers, onAction, canEdit, modifier)
                }
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val sideHeight = maxHeight * 0.4f
                    if (maxWidth >= WIDE) {
                        Row(Modifier.fillMaxSize()) {
                            image(Modifier.weight(1f).fillMaxHeight())
                            people(Modifier.width(SIDE_WIDTH).fillMaxHeight().padding(start = 12.dp))
                        }
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            image(Modifier.weight(1f).fillMaxWidth())
                            people(Modifier.fillMaxWidth().heightIn(max = sideHeight).padding(top = 8.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Where the image is drawn in a space of [width] by [height]: as large as fits, centered */
internal fun fittedRect(width: Float, height: Float, imageWidth: Int, imageHeight: Int): Rect {
    if (imageWidth <= 0 || imageHeight <= 0) return Rect.Zero
    val scale = min(width / imageWidth, height / imageHeight)
    val w = imageWidth * scale
    val h = imageHeight * scale
    val left = (width - w) / 2
    val top = (height - h) / 2
    return Rect(left, top, left + w, top + h)
}

/** The point of a click relative to the image (0..1); null outside it */
internal fun relativePoint(click: Offset, image: Rect): Pair<Double, Double>? {
    if (image.width <= 0f || image.height <= 0f) return null
    val x = (click.x - image.left) / image.width
    val y = (click.y - image.top) / image.height
    return if (x in 0f..1f && y in 0f..1f) x.toDouble() to y.toDouble() else null
}

@Composable
private fun ImageWithArrows(
    bitmap: ImageBitmap,
    people: List<MediaPerson>,
    numbers: Map<Int, Int>,
    placing: Int?,
    onPlace: ((Double, Double) -> Unit)?,
) {
    val measurer = rememberTextMeasurer()
    val tap = if (onPlace == null) Modifier else Modifier.pointerInput(bitmap, onPlace) {
        detectTapGestures { click ->
            val rect = fittedRect(size.width.toFloat(), size.height.toFloat(), bitmap.width, bitmap.height)
            relativePoint(click, rect)?.let { (x, y) -> onPlace(x, y) }
        }
    }
    Canvas(Modifier.fillMaxSize().then(tap)) {
        val rect = fittedRect(size.width, size.height, bitmap.width, bitmap.height)
        drawImage(
            bitmap,
            dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
            dstSize = IntSize(rect.width.roundToInt(), rect.height.roundToInt()),
            filterQuality = FilterQuality.Medium,
        )
        for (person in people) {
            val x = person.x ?: continue
            val y = person.y ?: continue
            val tip = Offset(rect.left + x.toFloat() * rect.width, rect.top + y.toFloat() * rect.height)
            val color = if (person.id == placing) PLACING_COLOR else ARROW_COLOR
            drawArrow(tip, color)
            numbers[person.id]?.let { drawNumber(measurer, it, tip, color) }
        }
    }
}

/** As in the Delphi version: a short line from the upper left to the point, with a head; white below it, to show on dark photos too */
private fun DrawScope.drawArrow(tip: Offset, color: Color) {
    val tail = 18.dp.toPx()
    val head = 7.dp.toPx()
    for ((paint, extra) in listOf(Color.White to 2.dp.toPx(), color to 0f)) {
        drawLine(paint, tip - Offset(tail, tail), tip, strokeWidth = 2.dp.toPx() + extra, cap = StrokeCap.Round)
        drawLine(paint, tip, tip - Offset(0f, head), strokeWidth = 3.dp.toPx() + extra, cap = StrokeCap.Round)
        drawLine(paint, tip, tip - Offset(head, 0f), strokeWidth = 3.dp.toPx() + extra, cap = StrokeCap.Round)
    }
}

/** The number of the arrow, in a circle at its tail */
private fun DrawScope.drawNumber(measurer: TextMeasurer, number: Int, tip: Offset, color: Color) {
    val radius = 9.dp.toPx()
    val center = tip - Offset(18.dp.toPx() + radius * 0.7f, 18.dp.toPx() + radius * 0.7f)
    drawCircle(Color.White, radius + 1.5.dp.toPx(), center)
    drawCircle(color, radius, center)
    val text = measurer.measure("$number", TextStyle(color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold))
    drawText(text, topLeft = center - Offset(text.size.width / 2f, text.size.height / 2f))
}

/** The people on the image: with an arrow (numbered) first, from left to right */
@Composable
private fun PeopleOnImage(
    view: ImageView,
    people: List<MediaPerson>,
    numbers: Map<Int, Int>,
    onAction: (TreeAction) -> Unit,
    canEdit: Boolean,
    modifier: Modifier,
) {
    val small = MaterialTheme.typography.bodySmall
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(Res.string.image_on_this_image), style = MaterialTheme.typography.titleSmall)
        if (canEdit) Text(stringResource(Res.string.image_place_hint), style = small)
        for (person in people) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (canEdit) {
                    RadioButton(
                        selected = view.placing == person.id, enabled = !view.isSaving,
                        onClick = { onAction(TreeAction.PlaceArrowOf(person.id)) },
                    )
                }
                Text(numbers[person.id]?.let { "$it." } ?: "–", style = small, modifier = Modifier.width(22.dp))
                Text(
                    view.names[person.id] ?: "#${person.id}",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f).clickable {
                        onAction(TreeAction.CloseImage)
                        onAction(TreeAction.Reveal(person.id))
                    },
                )
            }
            if (canEdit) {
                Row(Modifier.padding(start = 48.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (person.hasArrow) {
                        SmallAction(stringResource(Res.string.image_remove_arrow), !view.isSaving) { onAction(TreeAction.SetArrow(person.id, null, null)) }
                    }
                    // The individual themselves: with Edit, Remove, in the media of their details
                    if (person.id != view.individual) {
                        SmallAction(stringResource(Res.string.image_not_on_image), !view.isSaving) { onAction(TreeAction.RemoveImagePerson(person.id)) }
                    }
                }
            }
        }
        if (canEdit) {
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            AddPerson(view, onAction)
        }
    }
}

/** Someone else on the image: found by name (or id, or year), then added */
@Composable
private fun AddPerson(view: ImageView, onAction: (TreeAction) -> Unit) {
    var query by remember { mutableStateOf("") }
    Text(stringResource(Res.string.image_someone_else), style = MaterialTheme.typography.titleSmall)
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            query, { query = it }, label = { Text(stringResource(Res.string.node_name)) }, singleLine = true, modifier = Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onAction(TreeAction.SearchImagePerson(query)) }),
        )
        Button(onClick = { onAction(TreeAction.SearchImagePerson(query)) }, modifier = Modifier.padding(start = 8.dp)) { Text(stringResource(Res.string.button_search)) }
    }
    val results = view.searchResults ?: return
    if (results.isEmpty()) Text(stringResource(Res.string.image_nobody_found), style = MaterialTheme.typography.bodySmall)
    for (result in results) {
        Text(
            result.text,
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.fillMaxWidth().clickable(enabled = !view.isSaving) {
                query = ""
                onAction(TreeAction.AddImagePerson(result.id))
            }.padding(vertical = 4.dp),
        )
    }
}

@Composable
private fun SmallAction(text: String, enabled: Boolean, onClick: () -> Unit) {
    Text(
        text,
        color = if (enabled) MaterialTheme.colorScheme.primary else Color.Gray,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick).padding(vertical = 2.dp),
    )
}
