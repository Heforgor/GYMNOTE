package com.gymnote.app.preferences

import com.gymnote.app.ui.displayName
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.withTransaction
import com.gymnote.app.R
import com.gymnote.app.ui.gymString
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.training.*
import com.gymnote.app.ui.LocalOptions

@Composable
internal fun MenuScreen(open: (String) -> Unit) {
    val options = LocalOptions.current
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    Column(Modifier.fillMaxSize()) {
        TitleBar(gymString(R.string.menu)) { TextButton(onClick = { open("settings") }) { Text(gymString(R.string.settings)) } }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            OutlinedButton(onClick = { open("profile") }, modifier = Modifier.fillMaxWidth()) {
                Text(options["nickname"]?.takeIf(String::isNotBlank) ?: gymString(R.string.profile))
            }
            listOf(R.string.exercise_catalog to "catalog", R.string.all_notes to "notes", R.string.goals to "goals", R.string.gyms to "places")
                .forEach { (label, route) -> PrefAction(gymString(label), "") { open(route) } }
            Text(gymString(R.string.calculators), Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleSmall)
            PrefAction("1RM", "") { open("calc/1RM") }
            PrefAction(gymString(R.string.plates), "") { open("calc/원판") }
            PrefAction(gymString(R.string.calories), "") { open("calc/칼로리") }
            PrefAction(gymString(R.string.macros), "") { open("calc/매크로") }
            Text(gymString(R.string.data), Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleSmall)
            PrefAction(gymString(R.string.data_transfer), "") { open("transfer") }
            PrefAction(gymString(R.string.trash), "") { open("trash") }
            PrefAction(gymString(R.string.app_version), version) { open("info") }
            PrefAction(gymString(R.string.updates), "") { open("update") }
        }
    }
}

@Composable
internal fun ProfileScreen(db: GymDatabase, close: () -> Unit) {
    val options = LocalOptions.current
    val context = LocalContext.current
    val write = rememberWrite()
    var name by rememberSaveable { mutableStateOf(options["nickname"].orEmpty()) }
    var age by rememberSaveable { mutableStateOf(options["profileAge"].orEmpty()) }
    var height by rememberSaveable { mutableStateOf(options["profileHeight"].orEmpty()) }
    var sex by rememberSaveable { mutableStateOf(options["profileSex"].orEmpty()) }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { pending = it?.toString() }
    BackHandler(onBack = close)
    Column(Modifier.fillMaxSize()) {
        TitleBar(gymString(R.string.profile), close)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            options["profilePhoto"]?.takeIf { pending == null }?.let { NoteAttachment(it) }
            TextButton(onClick = { picker.launch(arrayOf("image/*")) }) { Text(gymString(if (pending == null) R.string.profile_photo else R.string.new_photo)) }
            OutlinedTextField(name, { name = it }, label = { Text(gymString(R.string.nickname)) }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(age, { age = it }, label = { Text(gymString(R.string.age_optional)) }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(height, { height = it }, label = { Text(gymString(R.string.height_optional)) }, modifier = Modifier.fillMaxWidth())
            Row {
                listOf("" to R.string.unspecified, "남성" to R.string.male, "여성" to R.string.female).forEach { (value, label) ->
                    FilterChip(selected = sex == value, onClick = { sex = value }, label = { Text(gymString(label)) })
                }
            }
            Solid(gymString(R.string.save), { write {
                require(age.isBlank() || age.toIntOrNull()?.let { it in 1..120 } == true) { "나이를 확인해 주세요." }
                require(height.isBlank() || height.toDoubleOrNull()?.let { it in 1.0..300.0 } == true) { "키를 확인해 주세요." }
                val file = pending?.let { copyAttachment(context, Uri.parse(it), "profile", allowVideo = false) }
                db.withTransaction {
                    val dao = db.dao()
                    mapOf("nickname" to name.trim(), "profileAge" to age, "profileHeight" to height, "profileSex" to sex)
                        .forEach { (key, value) -> dao.save(Setting(key, value)) }
                    if (file != null) dao.save(Setting("profilePhoto", file))
                }
                close()
            } }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun AllNotesScreen(db: GymDatabase, close: () -> Unit) {
    val notes by remember(db) { db.dao().notes() }.collectAsStateWithLifecycle(emptyList())
    val catalog by remember(db) { db.dao().exercises() }.collectAsStateWithLifecycle(emptyList())
    var query by rememberSaveable { mutableStateOf("") }
    var exerciseId by rememberSaveable { mutableStateOf<String?>(null) }
    val active = notes.filter { it.deletedAt == null }
    val grouped = active.groupBy { it.exerciseId }
    BackHandler { if (exerciseId != null) exerciseId = null else close() }
    Column(Modifier.fillMaxSize()) {
        TitleBar(gymString(R.string.all_notes), close)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            label = { Text(gymString(R.string.notes_search)) }, singleLine = true)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            val matches = grouped.filter { (id, rows) ->
                val exercise = catalog.find { it.id == id }
                exercise?.nameKo?.contains(query.trim(), true) == true ||
                    exercise?.nameEn?.contains(query.trim(), true) == true ||
                    rows.any { it.text.contains(query.trim(), true) }
            }
            if (matches.isEmpty()) Text(gymString(R.string.notes_empty), Modifier.padding(vertical = 14.dp))
            matches.forEach { (id, rows) ->
                val exercise = catalog.find { it.id == id }
                PrefAction(exercise?.displayName() ?: gymString(R.string.exercise), gymString(R.string.item_count, rows.size)) { exerciseId = id }
                rows.take(2).forEach { note -> Text(note.text.ifBlank { gymString(R.string.attachment_note) },
                    style = MaterialTheme.typography.bodySmall, maxLines = 1) }
            }
        }
    }
    exerciseId?.let { id ->
        ExerciseNotes(db, id, grouped[id].orEmpty(), LocalOptions.current["noteHelpClosed"] != "true") { exerciseId = null }
    }
}
