package com.gymnote.app.training

import android.graphics.Bitmap
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import com.gymnote.app.ui.popupBackground
import androidx.compose.ui.unit.dp
import com.gymnote.app.R
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.ui.LocalOptions
import com.gymnote.app.ui.gymString
import kotlinx.coroutines.CancellationException

@Composable
internal fun ExerciseVideos(db: GymDatabase, exerciseId: String) = key(exerciseId) {
    val store = remember(db, exerciseId) { ExerciseVideoStore(db, exerciseId) }
    val stored = LocalOptions.current[store.key]
    val videos = remember(store, stored) { store.read(stored) }
    val write = rememberWrite()
    val d = WorkoutEntryDesign
    var adding by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<Int?>(null) }
    val youtube = gymString(R.string.exercise_youtube)
    val addLabel = gymString(R.string.add)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            YoutubeMark()
            Spacer(Modifier.width(d.cellGap))
            Text(youtube, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            TextButton(onClick = { link = ""; problem = null; adding = true }) {
                Text(addLabel, color = d.accent)
            }
        }
        if (videos.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(d.cellGap)) {
            items(videos, key = { it.id }) { video ->
                ExerciseVideoCard(video, store) { write { store.remove(video.id) } }
            }
        }
    }
    if (adding) AlertDialog(
        onDismissRequest = { if (!saving) adding = false },
        title = { Text(gymString(R.string.exercise_youtube_add)) },
        text = {
            OutlinedTextField(link, { link = it; problem = null }, singleLine = true, enabled = !saving,
                label = { Text(gymString(R.string.exercise_youtube_link)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                isError = problem != null,
                supportingText = { problem?.let { Text(gymString(it)) } })
        },
        dismissButton = { TextButton(enabled = !saving, onClick = { adding = false }) { Text(gymString(R.string.cancel)) } },
        confirmButton = {
            TextButton(enabled = !saving, onClick = {
                val id = youtubeVideoId(link)
                if (id == null) problem = R.string.exercise_youtube_invalid else {
                    saving = true
                    write {
                        try {
                            if (store.add(id)) adding = false else problem = R.string.exercise_youtube_duplicate
                        } finally { saving = false }
                    }
                }
            }) { Text(addLabel) }
        },
    )
}

@Composable
private fun YoutubeMark() {
    Box(Modifier.size(22.dp, 16.dp).background(Color(0xFFE62117), RoundedCornerShape(4.dp)),
        contentAlignment = Alignment.Center) {
        EntryMark("play", Color.White, Modifier.size(8.dp))
    }
}

@Composable
private fun ExerciseVideoCard(video: ExerciseVideo, store: ExerciseVideoStore, remove: () -> Unit) {
    val d = WorkoutEntryDesign
    val context = LocalContext.current
    val write = rememberWrite()
    var menu by remember { mutableStateOf(false) }
    var bitmap by remember(video.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(video.id) {
        bitmap = ExerciseVideoMetadata.thumbnail(video)
    }
    var fetchedTitle by remember(video.id) { mutableStateOf("") }
    LaunchedEffect(store, video.id, video.title) {
        if (video.title.isEmpty()) ExerciseVideoMetadata.title(video)?.let {
            fetchedTitle = it
            try {
                store.rememberTitle(video.id, it)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: android.database.sqlite.SQLiteException) {
                // The newly fetched title remains usable for the current screen.
            }
        }
    }
    val title = video.title.ifBlank { fetchedTitle.ifBlank { gymString(R.string.exercise_youtube_fallback, video.id) } }
    val more = gymString(R.string.more)
    Box(Modifier.width(208.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(d.cellCorner))
        .background(d.cell).clickable(role = Role.Button) {
            write {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(video.watchUrl))
                try {
                    context.startActivity(Intent(intent).setPackage("com.google.android.youtube"))
                } catch (_: ActivityNotFoundException) {
                    context.startActivity(intent)
                }
            }
        }) {
        val image = bitmap
        if (image != null) Image(image.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        else Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) { YoutubeMark() }
        Text(title, Modifier.align(Alignment.BottomStart).fillMaxWidth()
            .background(Color.Black.copy(alpha = .75f)).padding(horizontal = 8.dp, vertical = 5.dp),
            color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
        Box(Modifier.align(Alignment.TopEnd)) {
            IconButton(onClick = { menu = true }) {
                EntryMark("more", Color.White, Modifier.size(24.dp)
                    .background(Color.Black.copy(alpha = .65f), RoundedCornerShape(d.cellCorner))
                    .semantics { contentDescription = more })
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false },
                containerColor = popupBackground(MenuDefaults.containerColor)) {
                DropdownMenuItem(
                    text = { Text(gymString(R.string.delete), Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                    onClick = { menu = false; remove() },
                    modifier = Modifier.width(72.dp).heightIn(min = 44.dp, max = 44.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                )
            }
        }
    }
}
