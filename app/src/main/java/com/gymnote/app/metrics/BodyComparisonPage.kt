package com.gymnote.app.metrics

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gymnote.app.R
import com.gymnote.app.data.BodyRecord
import com.gymnote.app.training.EntryMark
import com.gymnote.app.ui.MenuIcon
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.popupBackground
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File

private val design = StatsDesign
private val poseSaver = listSaver<BodyPhotoPose, Float>(
    save = { listOf(it.zoom, it.x, it.y) }, restore = { BodyPhotoPose(it[0], it[1], it[2]) },
)
private data class LoadedPhoto(val image: Bitmap?)

@Composable
internal fun BodyComparisonPage(records: List<BodyRecord>, unit: String, back: () -> Unit) {
    val photos = remember(records) { bodyPhotos(records) }
    var beforeId by rememberSaveable { mutableStateOf<String?>(null) }
    var afterId by rememberSaveable { mutableStateOf<String?>(null) }
    var choosing by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var sliding by rememberSaveable { mutableStateOf(false) }
    var editingAfter by rememberSaveable { mutableStateOf(false) }
    var split by rememberSaveable { mutableFloatStateOf(.5f) }
    val pair = bodyPhotoPair(photos, beforeId, afterId)
    val before = pair?.first
    val after = pair?.second
    val beforeImage = rememberBodyPhoto(before?.file)
    val afterImage = rememberBodyPhoto(after?.file)
    var beforePose by rememberSaveable(before?.id, before?.file, stateSaver = poseSaver) { mutableStateOf(BodyPhotoPose()) }
    var afterPose by rememberSaveable(after?.id, after?.file, stateSaver = poseSaver) { mutableStateOf(BodyPhotoPose()) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var stagedName by rememberSaveable { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var result by rememberSaveable { mutableIntStateOf(0) }
    val busy = working || stagedName != null
    val saveDocument = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { response ->
        val file = stagedName?.let { File(context.cacheDir, it) }
        val uri = response.data?.data?.takeIf { response.resultCode == Activity.RESULT_OK }
        stagedName = null
        if (uri != null) {
            working = true
            scope.launch {
                try {
                    writeBodyComparisonImage(context, file, uri)
                    result = R.string.body_compare_saved
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    result = R.string.body_compare_failed
                } finally { working = false }
            }
        } else if (file != null) scope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { file.delete() }
        }
    }
    BackHandler {
        if (choosing != null) choosing = null else if (!busy) back()
    }

    Column(Modifier.fillMaxSize().background(design.background)) {
        DetailHeader(gymString(R.string.body_compare_title), { if (!busy) back() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(design.inset),
            verticalArrangement = Arrangement.spacedBy(design.detailPadding)) {
            if (before == null || after == null) {
                ComparisonHint(gymString(R.string.body_compare_need))
                return@Column
            }

            val beforeLabel = gymString(R.string.body_compare_before)
            val afterLabel = gymString(R.string.body_compare_after)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(design.detailGap)) {
                Column(Modifier.weight(1f)) {
                    ComparisonHint(beforeLabel)
                    DetailSelector(before.date) { if (!busy) choosing = false }
                }
                Column(Modifier.weight(1f)) {
                    ComparisonHint(afterLabel)
                    DetailSelector(after.date) { if (!busy) choosing = true }
                }
            }
            choosing?.let { pickAfter ->
                BodyPhotoDatePicker(
                    title = if (pickAfter) afterLabel else beforeLabel,
                    photos = photos,
                    selectedId = if (pickAfter) after.id else before.id,
                    excludedId = if (pickAfter) before.id else after.id,
                    close = { choosing = null },
                ) { item ->
                    beforeId = if (pickAfter) before.id else item.id
                    afterId = if (pickAfter) item.id else after.id
                    choosing = null
                }
            }

            val left = beforeImage?.image
            val right = afterImage?.image
            if (left != null && right != null) {
                val slideLabel = gymString(R.string.body_compare_slider)
                val sideLabel = gymString(R.string.body_compare_side)
                Choices(listOf(sideLabel, slideLabel), if (sliding) slideLabel else sideLabel) { sliding = it == slideLabel }
                if (sliding) {
                    ComparisonHint(gymString(R.string.body_compare_selected))
                    Choices(listOf(beforeLabel, afterLabel), if (editingAfter) afterLabel else beforeLabel) { editingAfter = it == afterLabel }
                    SlidePhotos(left, right, beforePose, afterPose, editingAfter, split,
                        { split = it }, { beforePose = it }, { afterPose = it })
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(design.detailGap)) {
                        SinglePhoto(left, beforePose, beforeLabel, Modifier.weight(1f)) { beforePose = it }
                        SinglePhoto(right, afterPose, afterLabel, Modifier.weight(1f)) { afterPose = it }
                    }
                }
                ComparisonHint(gymString(R.string.body_compare_gesture))
                TextButton(onClick = { beforePose = BodyPhotoPose(); afterPose = BodyPhotoPose(); split = .5f }) {
                    Text(gymString(R.string.body_compare_reset))
                }
            } else if (beforeImage?.image == null && beforeImage != null || afterImage?.image == null && afterImage != null) {
                ComparisonHint(gymString(R.string.body_compare_missing))
            } else {
                CircularProgressIndicator(Modifier.size(24.dp).align(Alignment.CenterHorizontally))
            }

            val measures = remember(before, after, unit) { bodyPhotoMeasures(before, after, unit) }
            val labels = listOf(gymString(R.string.weight), gymString(R.string.muscle_mass), gymString(R.string.body_fat))
            val table = listOf(listOf("", beforeLabel, afterLabel, gymString(R.string.body_compare_change))) +
                measures.mapIndexed { index, row ->
                    val suffix = if (index == 2) "%" else " $unit"
                    fun number(value: Double?, end: String, signed: Boolean = false) =
                        value?.let { (if (signed && it > 0) "+" else "") + detailNumber(it) + end } ?: "—"
                    listOf(labels[index], number(row.previous, suffix), number(row.current, suffix),
                        number(row.delta, if (index == 2) "%p" else suffix, signed = true))
                }
            DetailCard(Modifier.fillMaxWidth()) {
                table.forEachIndexed { index, columns ->
                    if (index > 0) HorizontalDivider(color = design.divider)
                    Row(Modifier.fillMaxWidth()) {
                        columns.forEachIndexed { column, value ->
                            Text(value, Modifier.weight(if (column == 0) 1.25f else 1f), color = if (index == 0 || column == 0)
                                design.muted else design.text, style = MaterialTheme.typography.bodySmall,
                                textAlign = if (column == 0) TextAlign.Start else TextAlign.Center)
                        }
                    }
                }
            }
            ComparisonHint(gymString(R.string.body_compare_export_hint))
            Button(enabled = !busy && left != null && right != null, onClick = {
                val leftPose = beforePose
                val rightPose = afterPose
                working = true
                result = 0
                scope.launch {
                    try {
                        val file = makeBodyComparisonImage(context, requireNotNull(left), requireNotNull(right), leftPose, rightPose,
                            "$beforeLabel · ${before.date}" to "$afterLabel · ${after.date}", table)
                        stagedName = file.name
                        try {
                            saveDocument.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                addCategory(Intent.CATEGORY_OPENABLE)
                                type = "image/jpeg"
                                putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                                putExtra(Intent.EXTRA_TITLE, "GYMNOTE-${before.date}-${after.date}.jpg")
                            })
                        } catch (failure: Exception) {
                            stagedName = null
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { file.delete() }
                            throw failure
                        }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        result = R.string.body_compare_failed
                    } finally { working = false }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text(gymString(R.string.body_compare_save)) }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (result != 0) {
                val message = gymString(result)
                Text(message, color = design.text, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
    }
}

@Composable
private fun BodyPhotoDatePicker(
    title: String, photos: List<BodyPhoto>, selectedId: String, excludedId: String,
    close: () -> Unit, select: (BodyPhoto) -> Unit,
) {
    val dates = remember(photos) { photos.groupBy { it.date } }
    val choices = remember(photos, excludedId) { photos.asReversed().filterNot { it.id == excludedId } }
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(design.detailCorner)
    AlertDialog(onDismissRequest = close,
        containerColor = popupBackground(colors.surfaceContainerHigh),
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(design.detailPadding)) {
                Text(gymString(R.string.body_compare_choose_date), color = colors.onSurfaceVariant)
                LazyColumn(Modifier.heightIn(max = 340.dp).selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(design.detailGap)) {
                    items(choices, key = { it.id }) { item ->
                        val sameDay = dates.getValue(item.date)
                        val label = if (sameDay.size == 1) item.date else
                            gymString(R.string.body_compare_photo_index, item.date, sameDay.indexOf(item) + 1)
                        val selected = item.id == selectedId
                        val ink = if (selected) colors.primary else colors.onSurface
                        val outline = if (selected) colors.primary else colors.outlineVariant
                        val background = if (selected) colors.primary.copy(alpha = .12f) else colors.onSurface.copy(alpha = .07f)
                        Row(Modifier.fillMaxWidth().heightIn(min = design.touch).clip(shape)
                            .background(background).border(1.dp, outline, shape)
                            .selectable(selected, role = Role.RadioButton) { select(item) }
                            .padding(design.detailPadding),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(design.detailGap)) {
                            MenuIcon("calendar", if (selected) ink else colors.onSurfaceVariant, Modifier.size(design.detailIcon))
                            Text(label, Modifier.weight(1f), color = ink, textAlign = TextAlign.Center)
                            if (selected) EntryMark("check", ink, Modifier.size(design.detailIcon))
                            else Box(Modifier.size(design.detailIcon).padding(3.dp).border(1.dp, outline, CircleShape))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(gymString(R.string.close), color = colors.primary) } })
}

@Composable
private fun rememberBodyPhoto(file: String?): LoadedPhoto? {
    val context = LocalContext.current
    var loaded by remember(file) { mutableStateOf<LoadedPhoto?>(null) }
    LaunchedEffect(file) {
        if (file != null) {
            val image = try { loadBodyPhoto(context, file) }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { null }
            loaded = LoadedPhoto(image)
        }
    }
    return loaded
}

@Composable
private fun ComparisonHint(label: String) {
    Text(label, color = design.muted, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun SinglePhoto(image: Bitmap, pose: BodyPhotoPose, label: String, modifier: Modifier, change: (BodyPhotoPose) -> Unit) {
    val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    Canvas(modifier.aspectRatio(BODY_PHOTO_ASPECT).clip(RoundedCornerShape(design.corner)).background(design.detailCard)
        .semantics { contentDescription = label }
        .photoGesture(image, pose, change)) {
        drawIntoCanvas { it.nativeCanvas.drawBodyPhoto(image, RectF(0f, 0f, size.width, size.height), pose, paint) }
    }
}

@Composable
private fun SlidePhotos(
    before: Bitmap, after: Bitmap, beforePose: BodyPhotoPose, afterPose: BodyPhotoPose,
    editingAfter: Boolean, split: Float, moveSplit: (Float) -> Unit,
    moveBefore: (BodyPhotoPose) -> Unit, moveAfter: (BodyPhotoPose) -> Unit,
) {
    val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    val dividerLabel = gymString(R.string.body_compare_divider)
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(BODY_PHOTO_ASPECT * 2f)
        .clip(RoundedCornerShape(design.corner)).background(design.detailCard)) {
        val width = this.maxWidth
        val pixels = with(LocalDensity.current) { width.toPx() }
        val currentSplit by rememberUpdatedState(split)
        Canvas(Modifier.matchParentSize().photoGesture(
            if (editingAfter) after else before, if (editingAfter) afterPose else beforePose,
            if (editingAfter) moveAfter else moveBefore)) {
            val edge = size.width * split
            drawIntoCanvas {
                val area = RectF(0f, 0f, size.width, size.height)
                it.nativeCanvas.drawBodyPhoto(after, area, afterPose, paint)
                it.nativeCanvas.drawBodyPhoto(before, area, beforePose, paint, RectF(0f, 0f, edge, size.height))
            }
            drawLine(design.lime, Offset(edge, 0f), Offset(edge, size.height), 2.dp.toPx())
            drawCircle(design.lime, 8.dp.toPx(), Offset(edge, center.y))
        }
        Box(Modifier.offset(x = (width * split - 24.dp).coerceIn(0.dp, (width - 48.dp).coerceAtLeast(0.dp)))
            .width(48.dp).fillMaxHeight().draggable(rememberDraggableState { delta ->
                if (pixels > 0f) moveSplit((currentSplit + delta / pixels).coerceIn(0f, 1f))
            }, Orientation.Horizontal).semantics {
                contentDescription = dividerLabel
                progressBarRangeInfo = ProgressBarRangeInfo(split, 0f..1f)
                setProgress { moveSplit(it.coerceIn(0f, 1f)); true }
            })
    }
}

@Composable
private fun Modifier.photoGesture(image: Bitmap, pose: BodyPhotoPose, onChange: (BodyPhotoPose) -> Unit): Modifier {
    val latestPose by rememberUpdatedState(pose)
    val latestChange by rememberUpdatedState(onChange)
    return pointerInput(image) {
        detectTransformGestures { _, pan, zoom, _ ->
            latestChange(moveBodyPhoto(latestPose, size.width.toFloat(), size.height.toFloat(),
                image.width.toFloat() / image.height, pan.x, pan.y, zoom))
        }
    }
}
