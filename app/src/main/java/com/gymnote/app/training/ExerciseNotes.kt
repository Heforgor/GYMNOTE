package com.gymnote.app.training

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.webkit.MimeTypeMap
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import com.gymnote.app.ui.GymMotion
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.gymnote.app.ui.gymString
import com.gymnote.app.R
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Note
import com.gymnote.app.data.Setting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

private const val MAX_ATTACHMENT = 100L * 1024 * 1024
private val noteDate = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExerciseNotes(db: GymDatabase, exerciseId: String, exerciseName: String, notes: List<Note>, showHelp: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val write = rememberWrite()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var revealed by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var text by rememberSaveable { mutableStateOf("") }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingUri by rememberSaveable { mutableStateOf<String?>(null) }
    var media by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<Note?>(null) }
    var saving by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pendingUri = uri?.toString()
    }
    fun submit() {
        val previous = notes.find { it.id == editingId }
        if (saving || (text.isBlank() && pendingUri == null && previous?.attachment == null)) return
        val message = text.trim()
        val uri = pendingUri
        write {
            saving = true
            try {
                val attachment = uri?.let { copyAttachment(context, Uri.parse(it), "note", allowVideo = true) }
                try {
                    db.dao().save((previous ?: Note(exerciseId = exerciseId, text = message)).copy(
                        text = message, attachment = attachment ?: previous?.attachment
                    ))
                } catch (failure: Exception) {
                    if (attachment != null) withContext(Dispatchers.IO) { attachmentFile(context, attachment)?.delete() }
                    throw failure
                }
                if (attachment != null) previous?.attachment?.let { original ->
                    withContext(Dispatchers.IO) { attachmentFile(context, original)?.delete() }
                }
                text = ""
                editingId = null
                pendingUri = null
            } finally {
                saving = false
            }
        }
    }
    val d = WorkoutEntryDesign
    ModalBottomSheet(
        onDismissRequest = { if (!saving) close() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = d.background,
        contentColor = d.text,
        dragHandle = { BottomSheetDefaults.DragHandle(color = d.muted) },
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.9f).imePadding()) {
            Box(Modifier.fillMaxWidth().background(d.cell).padding(bottom = 16.dp)) {
                Column(Modifier.align(Alignment.Center).padding(horizontal = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(gymString(R.string.workout_note), style = MaterialTheme.typography.titleLarge)
                    Text(exerciseName, color = d.muted, style = MaterialTheme.typography.bodyMedium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                val addLabel = gymString(R.string.exercise_note_add)
                IconButton(onClick = { focus.requestFocus(); keyboard?.show() }, modifier = Modifier.align(Alignment.CenterEnd)) {
                    EntryMark("note", d.muted, Modifier.size(22.dp).semantics { contentDescription = addLabel })
                }
            }
            HorizontalDivider(color = d.cell)
            if (showHelp) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(gymString(R.string.exercise_note_swipe),
                    Modifier.weight(1f), color = d.muted, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { write { db.dao().save(Setting("noteHelpClosed", "true")) } }) { Text(gymString(R.string.close)) }
            }
            LazyColumn(Modifier.weight(1f)) {
                if (notes.isEmpty()) item {
                    Text(gymString(R.string.notes_empty_for_exercise), color = d.muted,
                        modifier = Modifier.padding(16.dp))
                }
                items(notes, key = { it.id }) { note ->
                    val side = revealed?.takeIf { it.first == note.id }?.second ?: 0
                    NoteSwipeRow(note, side, { next -> revealed = if (next == 0) null else note.id to next },
                        onPin = { revealed = null; write { db.dao().save(note.copy(pinned = !note.pinned)) } },
                        onDelete = { revealed = null; deleting = note },
                        onEdit = {
                            if (revealed != null) revealed = null else {
                                text = note.text
                                editingId = note.id
                                pendingUri = null
                                focus.requestFocus()
                                keyboard?.show()
                            }
                        }, onMedia = { revealed = null; media = it },
                        modifier = Modifier.animateItem(placementSpec = tween(GymMotion.sets)))
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                if (pendingUri != null) Text(gymString(R.string.attachment_selected), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus),
                    placeholder = { Text(gymString(if (editingId == null) R.string.exercise_note_add else R.string.edit), color = d.muted) },
                    shape = RoundedCornerShape(12.dp), maxLines = 4, enabled = !saving)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { picker.launch(arrayOf("image/*", "video/*")) }, enabled = !saving) { Text(gymString(R.string.photo_video)) }
                    if (editingId != null) TextButton(onClick = { editingId = null; pendingUri = null; text = "" }) { Text(gymString(R.string.cancel)) }
                    TextButton(onClick = ::submit, enabled = !saving && (text.isNotBlank() || pendingUri != null || editingId != null)) {
                        Text(gymString(if (editingId == null) R.string.home_add else R.string.save))
                    }
                }
            }
        }
    }
    deleting?.let { note ->
        Confirm(gymString(R.string.delete_note), "메모를 휴지통으로 이동하시겠습니까?", { deleting = null }, {
            write { db.dao().save(note.copy(deletedAt = System.currentTimeMillis())); deleting = null }
        }, "삭제")
    }
    media?.let { path ->
        AlertDialog(onDismissRequest = { media = null }, title = { Text(gymString(R.string.attachment)) },
            text = { NoteAttachment(path) },
            confirmButton = { TextButton(onClick = { media = null }) { Text(gymString(R.string.close)) } })
    }
}

@Composable
private fun NoteSwipeRow(
    note: Note, side: Int, reveal: (Int) -> Unit, onPin: () -> Unit, onDelete: () -> Unit,
    onEdit: () -> Unit, onMedia: (String) -> Unit, modifier: Modifier = Modifier,
) {
    val d = WorkoutEntryDesign
    val yellow = Color(0xFFF4CD45)
    val width = with(LocalDensity.current) { 72.dp.toPx() }
    var dragged by remember(note.id) { mutableStateOf<Float?>(null) }
    var dragging by remember(note.id) { mutableStateOf(false) }
    val offset = remember(note.id) { Animatable(side * width) }
    LaunchedEffect(side, dragging, width) {
        if (!dragging) {
            dragged?.let { offset.snapTo(it) }
            dragged = null
            offset.animateTo(side * width, tween(GymMotion.expand))
        }
    }
    val x = dragged ?: offset.value
    val pinLabel = gymString(if (note.pinned) R.string.exercise_note_unpin else R.string.exercise_note_pin)
    val deleteLabel = gymString(R.string.delete)
    val updateReveal by rememberUpdatedState(reveal)
    Box(modifier.fillMaxWidth().clipToBounds()) {
        if (x != 0f) {
            val pin = x > 0f
            val background = if (!pin) Color(0xFFE42939) else if (note.pinned) Color(0xFF555555) else yellow
            val label = if (pin) pinLabel else deleteLabel
            Box(Modifier.matchParentSize(), contentAlignment = if (pin) Alignment.CenterStart else Alignment.CenterEnd) {
                Box(Modifier.width(72.dp).fillMaxHeight().background(background)
                    .clickable(enabled = side != 0, onClick = if (pin) onPin else onDelete),
                    contentAlignment = Alignment.Center) {
                    WorkoutActionIcon(if (!pin) "delete" else if (note.pinned) "unpin" else "pin",
                        if (pin && !note.pinned) Color.Black else Color.White,
                        Modifier.size(23.dp).semantics { contentDescription = label }, background)
                }
            }
        }
        Column(Modifier.offset { IntOffset(x.roundToInt(), 0) }.fillMaxWidth().background(d.background)
            .pointerInput(note.id, side, width) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f; dragging = true; dragged = offset.value },
                    onDragCancel = { dragging = false },
                    onDragEnd = {
                        if (abs(total) >= width * .33f) {
                            val direction = if (total > 0f) 1 else -1
                            updateReveal(if (side == -direction) 0 else direction)
                        }
                        dragging = false
                    },
                ) { change, delta ->
                    change.consume()
                    total += delta
                    dragged = (side * width + total).coerceIn(-width, width)
                }
            }.clickable(onClick = onEdit).semantics {
                customActions = listOf(
                    CustomAccessibilityAction(pinLabel) { updateReveal(1); true },
                    CustomAccessibilityAction(deleteLabel) { updateReveal(-1); true },
                )
            }.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(Instant.ofEpochMilli(note.createdAt).atZone(ZoneId.systemDefault()).format(noteDate),
                    color = d.muted, style = MaterialTheme.typography.labelMedium)
                if (note.pinned) WorkoutActionIcon("pin", yellow, Modifier.size(14.dp))
            }
            if (note.text.isNotBlank()) Text(note.text, Modifier.padding(top = 5.dp), color = d.text, fontSize = 16.sp)
            note.attachment?.let { path -> TextButton(onClick = { onMedia(path) }) { Text(gymString(R.string.attachment)) } }
        }
        HorizontalDivider(Modifier.align(Alignment.BottomCenter), color = d.cell)
    }
}

@Composable
internal fun NoteAttachment(path: String) {
    val file = attachmentFile(LocalContext.current, path)
    if (file == null || !file.isFile) {
        Text(gymString(R.string.attachment_missing))
        return
    }
    val mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension)
    if (mimeType?.startsWith("video/") == true) {
        AndroidView(modifier = Modifier.fillMaxWidth().height(210.dp), factory = { context ->
            VideoView(context).apply {
                setMediaController(MediaController(context).also { it.setAnchorView(this) })
                setVideoPath(file.absolutePath)
                setOnPreparedListener { seekTo(1) }
            }
        }, onRelease = { it.stopPlayback() })
    } else {
        var bitmap by remember(file) { mutableStateOf<android.graphics.Bitmap?>(null) }
        LaunchedEffect(file) {
            bitmap = withContext(Dispatchers.IO) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                val sample = generateSequence(1) { it * 2 }.first { maxOf(bounds.outWidth, bounds.outHeight) / it <= 1200 }
                BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }
        bitmap?.let { Image(it.asImageBitmap(), "첨부 사진", Modifier.heightIn(max = 300.dp)) }
    }
}

internal fun attachmentFile(context: Context, name: String): File? {
    if (!name.matches(Regex("[a-zA-Z0-9_.-]{1,120}")) || name in listOf(".", "..")) return null
    return File(File(context.filesDir, "attachments"), name)
}

internal suspend fun copyAttachment(context: Context, uri: Uri, prefix: String, allowVideo: Boolean): String = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val mime = requireNotNull(resolver.getType(uri)) { "파일 형식을 확인할 수 없습니다." }
    require(mime.startsWith("image/") || (allowVideo && mime.startsWith("video/"))) { "사진 또는 영상을 선택해 주세요." }
    val suffix = requireNotNull(MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)) { "지원하는 파일 형식이 아닙니다." }
    val name = "$prefix-${UUID.randomUUID()}.$suffix"
    val target = requireNotNull(attachmentFile(context, name))
    target.parentFile?.mkdirs()
    try {
        requireNotNull(resolver.openInputStream(uri)).use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var size = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n == -1) break
                    size += n
                    require(size <= MAX_ATTACHMENT) { "첨부 파일은 100MB까지 저장할 수 있습니다." }
                    output.write(buffer, 0, n)
                }
                require(size > 0) { "빈 파일은 첨부할 수 없습니다." }
            }
        }
    } catch (failure: Exception) {
        target.delete()
        throw failure
    }
    name
}
