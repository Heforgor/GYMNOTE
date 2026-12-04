package com.gymnote.app.preferences

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.R
import com.gymnote.app.data.ExerciseMediaError
import com.gymnote.app.data.ExerciseMediaImport
import com.gymnote.app.data.ExerciseMediaStore
import com.gymnote.app.data.InvalidExerciseMedia
import com.gymnote.app.ui.gymString
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.zip.ZipException

@Composable
internal fun ExerciseMediaSettings() {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { ExerciseMediaStore.get(context) }
    val media by store.assets.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ExerciseMediaImport?>(null) }
    var error by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(store) { store.load() }

    val selectZip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || importing) return@rememberLauncherForActivityResult
        importing = true
        result = null
        error = null
        scope.launch {
            try {
                result = store.importZip {
                    context.contentResolver.openInputStream(uri) ?: throw IOException("Unable to open selected ZIP")
                }
            } catch (e: InvalidExerciseMedia) {
                error = when (e.reason) {
                    ExerciseMediaError.EMPTY -> R.string.exercise_media_empty
                    ExerciseMediaError.INVALID -> R.string.exercise_media_invalid
                    ExerciseMediaError.TOO_LARGE -> R.string.exercise_media_too_large
                }
            } catch (_: ZipException) {
                error = R.string.exercise_media_invalid
            } catch (_: IOException) {
                error = R.string.exercise_media_io
            } catch (_: SecurityException) {
                error = R.string.exercise_media_io
            } finally {
                importing = false
            }
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(gymString(R.string.exercise_media_instructions), style = MaterialTheme.typography.bodyMedium)
        Text(gymString(R.string.exercise_media_local_count, media.values.count { it.image != null },
            media.values.count { it.gif != null }), style = MaterialTheme.typography.bodySmall)
        TextButton(enabled = !importing, onClick = { selectZip.launch(arrayOf("application/zip", "application/octet-stream")) }) {
            Text(gymString(R.string.exercise_media_open_zip))
        }
        if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
        result?.let {
            Text(gymString(R.string.exercise_media_result, it.exercises, it.images, it.gifs),
                color = MaterialTheme.colorScheme.primary)
        }
        error?.let { Text(gymString(it), color = MaterialTheme.colorScheme.error) }
    }
}
