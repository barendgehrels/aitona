package org.barend.aitona.person

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.label_title
import org.barend.aitona.resources.label_date
import org.barend.aitona.foundation.text
import org.barend.aitona.resources.media_remove_image_confirm
import org.barend.aitona.resources.media_remove_image_shared_confirm
import org.barend.aitona.resources.problem_media_title_too_long
import androidx.compose.foundation.layout.Spacer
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
import org.barend.aitona.resources.image_portrait
import org.barend.aitona.resources.image_use_as_portrait
import org.barend.aitona.resources.image_is_portrait
import org.barend.aitona.resources.image_change_crop
import org.barend.aitona.resources.image_not_portrait
import org.barend.aitona.resources.image_crop_hint
import org.barend.aitona.resources.button_save
import org.barend.aitona.resources.button_cancel
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Size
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
import kotlin.math.roundToLong
import org.barend.aitona.foundation.displayedDate

private val ARROW_COLOR = Color(0xFFD32F2F)
/** The arrow a click places, in the Studio */
private val PLACING_COLOR = Color(0xFFFFA000)
private val SIDE_WIDTH = 300.dp
private val WIDE = 720.dp

/**
 * An image as large as the window allows, with a red arrow to each person on it who has one,
 * numbered from left to right, and the list of the people on it (a click on a name selects them).
 * With [canEdit] (the Studio): choose a person, then click on the image where they are; and add
 * someone else to the image, or remove them. Also its title, notes and removal: the one place
 * where an image is edited.
 */
@Composable
fun ImageViewer(view: ImageView, item: PersonMedia, bitmap: ImageBitmap?, onAction: (TreeAction) -> Unit, canEdit: Boolean, notes: NoteAccess? = null) {
    val close = { onAction(TreeAction.CloseImage) }
    item.sha256?.let { sha256 ->
        LaunchedEffect(sha256, bitmap == null) { if (bitmap == null) onAction(TreeAction.LoadImage(sha256)) }
    }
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
                imageInfo(item, bitmap)?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp)) }
                val numbers = arrowNumbers(item.people)
                val onPlace: ((Double, Double) -> Unit)? = view.placing.takeIf { canEdit && !view.isSaving }?.let { person ->
                    { x, y -> onAction(TreeAction.SetArrow(person, x, y)) }
                }
                val cropping = view.cropping.takeIf { canEdit }
                val image = @Composable { modifier: Modifier ->
                    Box(modifier, contentAlignment = Alignment.Center) {
                        when {
                            bitmap == null -> CircularProgressIndicator()
                            cropping != null -> ImageWithCrop(bitmap, cropping, enabled = !view.isSaving) { onAction(TreeAction.ChangeCrop(it)) }
                            else -> ImageWithArrows(bitmap, item.people, numbers, view.placing.takeIf { canEdit }, onPlace)
                        }
                    }
                }
                val people = @Composable { modifier: Modifier ->
                    Column(modifier.verticalScroll(rememberScrollState())) {
                        if (cropping == null) ImageDetails(view, item, onAction, canEdit, notes)
                        if (canEdit && bitmap != null) PortraitActions(view, item, onAction)
                        if (cropping == null) PeopleOnImage(view, item.people, numbers, onAction, canEdit)
                        if (canEdit && cropping == null) DeleteImage(view, item, onAction)
                    }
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

/** Under the title: "1024 x 768, 2.3 MB"; the size of the original, nothing for what is not known */
private fun imageInfo(item: PersonMedia, bitmap: ImageBitmap?): String? {
    val width = item.width ?: bitmap?.width
    val height = item.height ?: bitmap?.height
    val size = item.byteCount?.let { megabytes(it) }
    return listOfNotNull(
        if (width != null && height != null) "$width x $height" else null,
        size,
    ).takeIf { it.isNotEmpty() }?.joinToString(", ")
}

/** "2.3 MB": one decimal, rounded */
internal fun megabytes(count: Long): String = "${(count / 1048576.0 * 10).roundToLong() / 10.0} MB"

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
) {
    val small = MaterialTheme.typography.bodySmall
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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

/**
 * The Studio: the image as the individual's portrait. While the crop is chosen: save or cancel;
 * else use it as the portrait, or change the crop, or no longer.
 */
@Composable
private fun PortraitActions(view: ImageView, item: PersonMedia, onAction: (TreeAction) -> Unit) {
    val small = MaterialTheme.typography.bodySmall
    val enabled = !view.isSaving
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(bottom = 6.dp)) {
        Text(stringResource(Res.string.image_portrait), style = MaterialTheme.typography.titleSmall)
        if (view.cropping != null) {
            Text(stringResource(Res.string.image_crop_hint), style = small)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onAction(TreeAction.SavePortrait) }, enabled = enabled) { Text(stringResource(Res.string.button_save)) }
                TextButton(onClick = { onAction(TreeAction.CancelPortrait) }, enabled = enabled) { Text(stringResource(Res.string.button_cancel)) }
            }
        } else if (item.portrait) {
            Text(stringResource(Res.string.image_is_portrait, view.names[view.individual] ?: "#${view.individual}"), style = small)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SmallAction(stringResource(Res.string.image_change_crop), enabled) { onAction(TreeAction.StartPortrait) }
                SmallAction(stringResource(Res.string.image_not_portrait), enabled) { onAction(TreeAction.RemovePortrait) }
            }
        } else {
            SmallAction(stringResource(Res.string.image_use_as_portrait), enabled) { onAction(TreeAction.StartPortrait) }
        }
        HorizontalDivider(Modifier.padding(top = 6.dp))
    }
}

/** Where a drag that starts this close to the lower right corner of the crop resizes it */
private val HANDLE = 24.dp

/**
 * The image with the crop of the portrait: darker outside it. Dragging inside the crop moves it;
 * dragging its lower right corner resizes it, keeping its shape.
 */
@Composable
private fun ImageWithCrop(bitmap: ImageBitmap, crop: Crop, enabled: Boolean, onCrop: (Crop) -> Unit) {
    val current by rememberUpdatedState(crop)
    val change by rememberUpdatedState(onCrop)
    val drag = if (!enabled) Modifier else Modifier.pointerInput(bitmap) {
        var resizing = false
        detectDragGestures(
            onDragStart = { start ->
                val rect = fittedRect(size.width.toFloat(), size.height.toFloat(), bitmap.width, bitmap.height)
                val corner = Offset(rect.left + ((current.x + current.w) * rect.width).toFloat(), rect.top + ((current.y + current.h) * rect.height).toFloat())
                resizing = (start - corner).getDistance() <= HANDLE.toPx()
            },
        ) { pointer, amount ->
            pointer.consume()
            val rect = fittedRect(size.width.toFloat(), size.height.toFloat(), bitmap.width, bitmap.height)
            if (rect.width <= 0f || rect.height <= 0f) return@detectDragGestures
            val dx = amount.x / rect.width.toDouble()
            val dy = amount.y / rect.height.toDouble()
            change(if (resizing) current.resized(dy, bitmap.width, bitmap.height) else current.moved(dx, dy))
        }
    }
    Canvas(Modifier.fillMaxSize().then(drag)) {
        val rect = fittedRect(size.width, size.height, bitmap.width, bitmap.height)
        drawImage(
            bitmap,
            dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
            dstSize = IntSize(rect.width.roundToInt(), rect.height.roundToInt()),
            filterQuality = FilterQuality.Medium,
        )
        val left = rect.left + (crop.x * rect.width).toFloat()
        val top = rect.top + (crop.y * rect.height).toFloat()
        val right = left + (crop.w * rect.width).toFloat()
        val bottom = top + (crop.h * rect.height).toFloat()
        val shade = Color.Black.copy(alpha = 0.5f)
        drawRect(shade, Offset(rect.left, rect.top), Size(rect.width, top - rect.top))
        drawRect(shade, Offset(rect.left, bottom), Size(rect.width, rect.bottom - bottom))
        drawRect(shade, Offset(rect.left, top), Size(left - rect.left, bottom - top))
        drawRect(shade, Offset(right, top), Size(rect.right - right, bottom - top))
        drawRect(Color.White, Offset(left, top), Size(right - left, bottom - top), style = Stroke(2.dp.toPx()))
        drawCircle(Color.White, 6.dp.toPx(), Offset(right, bottom))
        drawCircle(PLACING_COLOR, 4.dp.toPx(), Offset(right, bottom))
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

/**
 * Its notes (in the Studio a click edits one), and in the Studio also its title, a note icon and
 * Remove (twice, to confirm).
 */
@Composable
private fun ImageDetails(view: ImageView, item: PersonMedia, onAction: (TreeAction) -> Unit, canEdit: Boolean, notes: NoteAccess?) {
    val small = MaterialTheme.typography.bodySmall
    val enabled = !view.isSaving
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(bottom = 6.dp)) {
        if (canEdit) {
            var draft by remember(item.id, item.title, item.date) { mutableStateOf(MediaDraft.of(view.individual, item)) }
            OutlinedTextField(
                draft.title, { draft = draft.copy(title = it) }, label = { Text(stringResource(Res.string.label_title)) },
                singleLine = true, enabled = enabled, isError = draft.problem != null, modifier = Modifier.fillMaxWidth(),
            )
            draft.problem?.let { Text(it.text(), color = MaterialTheme.colorScheme.error, style = small) }
            DateField(stringResource(Res.string.label_date), draft.date, enabled) { draft = draft.copy(date = it) }
            if (draft.isChanged) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onAction(TreeAction.SaveImage(draft)) }, enabled = enabled && draft.problem == null && draft.isDateValid) {
                        Text(stringResource(Res.string.button_save))
                    }
                    TextButton(onClick = { draft = MediaDraft.of(view.individual, item) }, enabled = enabled) { Text(stringResource(Res.string.button_cancel)) }
                }
            }
            notes?.let { NoteButton(it, NoteTarget(media = item.id), enabled) }
        } else {
            item.date?.let { Text(displayedDate(it), style = small) }
        }
        for (note in item.notes) {
            val text = note.text?.takeIf { it.isNotBlank() } ?: continue
            val edit = if (canEdit && note.id != null) Modifier.clickable { onAction(TreeAction.EditNote(NoteItem(note, NoteTarget(media = item.id)))) } else Modifier
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = edit.fillMaxWidth().padding(vertical = 2.dp))
        }
        if (canEdit || item.notes.isNotEmpty()) HorizontalDivider(Modifier.padding(vertical = 4.dp))
    }
}

/** The Studio: Delete at the bottom of the panel, left; pressed twice, to confirm */
@Composable
private fun DeleteImage(view: ImageView, item: PersonMedia, onAction: (TreeAction) -> Unit) {
    var confirming by remember(item.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 8.dp)) {
        if (confirming) {
            val question = if (item.shared) Res.string.media_remove_image_shared_confirm else Res.string.media_remove_image_confirm
            Text(stringResource(question), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        DeleteButton({ if (confirming) onAction(TreeAction.RemoveImage) else confirming = true }, enabled = !view.isSaving)
    }
}
