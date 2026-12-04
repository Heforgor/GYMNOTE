package com.gymnote.app.training

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.webkit.MimeTypeMap
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
internal fun ExerciseNotes(db: GymDatabase, exerciseId: String, notes: List<Note>, showHelp: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val write = rememberWrite()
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
    ModalBottomSheet(onDismissRequest = { if (!saving) close() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().heightIn(max = 580.dp).padding(horizontal = 12.dp)) {
            Text(gymString(R.string.workout_note), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 8.dp))
            if (showHelp) Row(Modifier.fillMaxWidth()) {
                Text(gymString(R.string.note_gestures),
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { write { db.dao().save(Setting("noteHelpClosed", "true")) } }) { Text(gymString(R.string.close)) }
            }
            LazyColumn(Modifier.weight(1f, fill = false).heightIn(min = 56.dp)) {
                if (notes.isEmpty()) item {
                    Text(gymString(R.string.notes_empty_for_exercise), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
                }
                items(notes, key = { it.id }) { note ->
                    val state = rememberSwipeToDismissBoxState(confirmValueChange = {
                        when (it) {
                            SwipeToDismissBoxValue.StartToEnd -> write { db.dao().save(note.copy(pinned = !note.pinned)) }
                            SwipeToDismissBoxValue.EndToStart -> deleting = note
                            SwipeToDismissBoxValue.Settled -> Unit
                        }
                        false
                    })
                    SwipeToDismissBox(state, backgroundContent = {}) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                            Text((if (note.pinned) "고정  " else "") + Instant.ofEpochMilli(note.createdAt)
                                .atZone(ZoneId.systemDefault()).format(noteDate), style = MaterialTheme.typography.labelSmall)
                            if (note.text.isNotBlank()) Text(note.text)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                note.attachment?.let { path ->
                                    TextButton(onClick = { media = path }) { Text(gymString(R.string.attachment)) }
                                }
                                TextButton(onClick = { write { db.dao().save(note.copy(pinned = !note.pinned)) } }) {
                                    Text(if (note.pinned) "고정 해제" else "고정")
                                }
                                TextButton(onClick = { text = note.text; editingId = note.id; pendingUri = null }) { Text(gymString(R.string.edit)) }
                                TextButton(onClick = { deleting = note }) { Text(gymString(R.string.delete)) }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
            if (pendingUri != null) Text(gymString(R.string.attachment_selected), style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text(gymString(R.string.note)) }, maxLines = 3, enabled = !saving)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { picker.launch(arrayOf("image/*", "video/*")) }, enabled = !saving) { Text(gymString(R.string.photo_video)) }
                if (editingId != null) TextButton(onClick = { editingId = null; pendingUri = null; text = "" }) { Text(gymString(R.string.cancel)) }
                TextButton(onClick = ::submit, enabled = !saving && (text.isNotBlank() || pendingUri != null || editingId != null)) {
                    Text(if (editingId == null) "추가" else "저장")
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
